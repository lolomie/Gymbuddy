package de.gymos

import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class ConsolidatedUpgradeDeviceTest {
    private val now = Instant.parse("2025-01-06T12:00:00Z")
    private val day = LocalDate.of(2025, 1, 6)
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val prefix = "upgrade25-"
    private fun app(version:Int):GymApp {
        assertEquals("synthetic-v23-v25",InstrumentationRegistry.getArguments().getString("upgrade"))
        assertTrue(BuildConfig.DEBUG)
        assertEquals(version,BuildConfig.VERSION_CODE)
        val a=ApplicationProvider.getApplicationContext<GymApp>()
        assertEquals("de.gymos",a.packageName)
        assertEquals("gym.db",a.database.openHelper.databaseName)
        assertEquals(6,a.database.openHelper.readableDatabase.version)
        assertTrue(a.getDatabasePath("gym.db").isFile)
        return a
    }
    private fun marker(a:GymApp)=File(a.filesDir,"synthetic-v23-upgrade.json")
    private fun proof(phase:String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(0,Bundle().apply{putString("gymosUpgradePhase",phase);putString("stream","\nGYMOS_UPGRADE_PHASE=$phase\n")})
    }
    // DAO queries without ORDER BY may differ after restoring rowids. Compare every field deterministically.
    private fun canonical(s:Snapshot)=s.copy(
        exercises=s.exercises.sortedBy{it.id},plans=s.plans.sortedBy{it.id},days=s.days.sortedBy{it.id},targets=s.targets.sortedBy{it.id},
        sessions=s.sessions.sortedBy{it.id},moves=s.moves.sortedBy{it.id},sets=s.sets.sortedBy{it.id},goals=s.goals.sortedBy{it.id},
        settings=s.settings.sortedBy{it.id},logs=s.logs.sortedBy{it.id},profiles=s.profiles.sortedBy{it.id},phases=s.phases.sortedBy{it.id},
        weeks=s.weeks.sortedBy{it.fromDay},weights=s.weights.sortedBy{it.day},schedule=s.schedule.sortedBy{it.id},decisions=s.decisions.sortedBy{it.key},
        cardio=s.cardio.sortedBy{it.id},
    )
    private fun same(expected:Snapshot,actual:Snapshot)=assertEquals(canonical(expected),canonical(actual))
    private fun saveProof(s:Snapshot,file:File):Snapshot {
        assertFalse(file.exists())
        val bytes=s.writeBackup({file.outputStream()},{file.inputStream()})
        assertEquals(bytes,file.length())
        return decodeBackup(file.readText()).also{same(s,it)}
    }
    @Test fun priorSeed()=runBlocking {
        val a=app(23);val dao=a.database.dao();val store=Store(a.database,a,clock);val file=marker(a)
        assertFalse(file.exists())
        val before=dao.read()
        assertEquals(Snapshot(exercises=before.exercises),before)
        assertTrue(before.exercises.all{it in catalog})
        val ex=catalog.first();val target=Target(count=2,seconds=0)
        val plan=WorkoutPlan("Synthetic plan",id=prefix+"plan",enabled=true)
        val planDay=WorkoutPlanDay(plan.id,"Synthetic Monday",1,id=prefix+"day")
        val past=WorkoutSession("Synthetic history",start=now.minusSeconds(86400).toEpochMilli(),end=now.minusSeconds(86040).toEpochMilli(),day=planDay.id,active=null,id=prefix+"past")
        val live=WorkoutSession("Synthetic live",start=now.minusSeconds(1800).toEpochMilli(),day=planDay.id,id=prefix+"live")
        val pm=WorkoutSessionExercise(past.id,ex.id,0,target,id=prefix+"past-move")
        val lm=WorkoutSessionExercise(live.id,ex.id,0,target,id=prefix+"live-move")
        val known=before.exercises.map{it.id}.toSet()
        dao.insertExercise(catalog.filterNot{it.id in known})
        dao.save(Profile(firstDay=day.minusDays(7).toEpochDay(),setup="done",showWeight=false))
        dao.save(UserGoal(3));dao.save(WeekGoal(day.minusDays(7).toEpochDay(),3))
        dao.save(NotificationSettings(enabled=false,extra=backupFormat.encodeToString(Options(quotes=false,memory=false))))
        dao.save(plan);dao.save(planDay);dao.save(WorkoutPlanExercise(planDay.id,ex.id,0,target,id=prefix+"target"))
        dao.save(Schedule(id=prefix+"schedule",dayId=planDay.id,name=planDay.name,weekday=1,since=day.minusDays(7).toEpochDay()))
        dao.save(past);dao.save(live);dao.save(pm);dao.save(lm)
        dao.save(WorkoutSet(pm.id,0,50.0,8,rir=2,kind=WORK,confirmed=true,id=prefix+"past-row"))
        dao.save(WorkoutSet(lm.id,0,62.5,8,rir=2,kind=WORK,confirmed=true,id=prefix+"live-row"))
        dao.save(WorkoutSet(lm.id,1,65.0,8,rir=1,kind=WORK,id=prefix+"open-row"))
        dao.save(Weighing(day.toEpochDay(),72345))
        store.saveCardio(CardioSession(day.minusDays(1).toEpochDay(),"cycle",40,20000,id=prefix+"cycle"))
        store.saveCardio(CardioSession(day.toEpochDay(),"row",5,null,id=prefix+"row"))
        val prior=store.backupSnapshot();prior.validate(day)
        assertEquals(live,prior.live);assertEquals(3,prior.sets.size);assertEquals(2,prior.cardio.size)
        saveProof(prior,file);proof("seed-v23")
    }
    @Test fun candidateVerify()=runBlocking {
        val a=app(25);val store=Store(a.database,a,clock)
        val priorFile=marker(a);assertTrue(priorFile.isFile)
        val old=decodeBackup(priorFile.readText());val current=store.backupSnapshot()
        // Persistence proof MUST happen before any restore or new write.
        same(old,current)
        assertEquals(prefix+"live",current.live?.id);assertEquals(0L,current.live?.pause ?: -1L)
        assertEquals(prefix+"plan",current.plans.single().id);assertEquals(prefix+"day",current.days.single().id)
        assertEquals(prefix+"target",current.targets.single().id);assertEquals(prefix+"schedule",current.schedule.single().id)
        assertEquals(72345,current.weights.single().grams)
        val cycle=current.cardio.single{it.id==prefix+"cycle"};val row=current.cardio.single{it.id==prefix+"row"}
        assertEquals("cycle",cycle.modality);assertEquals(40,cycle.minutes);assertEquals(20000,cycle.distanceMeters ?: -1)
        assertEquals("row",row.modality);assertEquals(5,row.minutes);assertNull(row.distanceMeters)
        assertTrue(current.cardioCsv().contains(";\"cycle\";\"40\";\"20000\";"));assertTrue(current.cardioCsv().contains(";\"row\";\"5\";\"\";"))
        assertEquals(400.0,Analysis(current,day,ZoneOffset.UTC).efforts.single{it.session.id==prefix+"past"}.volume,0.0)
        val first=current.sets.single{it.id==prefix+"live-row"};val open=current.sets.single{it.id==prefix+"open-row"}
        assertTrue(first.confirmed);assertEquals(WORK,first.kind);assertEquals(2,first.rir ?: -1);assertFalse(open.confirmed)
        store.saveCardio(row.copy(minutes=6));store.deleteCardio(cycle.id)
        val edited=store.backupSnapshot();same(current.copy(cardio=listOf(row.copy(minutes=6))),edited)
        store.confirm(open);store.finish()
        val finished=store.backupSnapshot();assertNull(finished.live)
        assertEquals(first,finished.sets.single{it.id==first.id});assertEquals(open.copy(confirmed=true),finished.sets.single{it.id==open.id})
        assertEquals(1020.0,Analysis(finished,day,ZoneOffset.UTC).efforts.single{it.session.id==prefix+"live"}.volume,0.0)
        val historic=finished.sets.single{it.id==prefix+"past-row"};val historicSession=finished.sessions.single{it.id==prefix+"past"}
        store.confirm(historic.copy(kg=55.0));val changed=store.backupSnapshot()
        assertEquals(historicSession,changed.sessions.single{it.id==historicSession.id})
        assertEquals(440.0,Analysis(changed,day,ZoneOffset.UTC).efforts.single{it.session.id==prefix+"past"}.volume,0.0)
        assertEquals(edited.cardio,changed.cardio)
        val updated=saveProof(changed,File(a.filesDir,"synthetic-v25-upgrade.json"))
        store.restore(old);same(old,store.backupSnapshot())
        store.restore(updated);same(updated,store.backupSnapshot())
        store.restore(old);same(old,store.backupSnapshot())
        proof("verify-v25")
    }
}
