package de.gymos

import org.junit.Assert.*
import org.junit.Test

class TrainingConclusionTest {
    private val q=Question("Trainingsfazit meiner letzten Einheit")
    private fun noSupplement(answer:Answer,data:Snapshot) {
        assertNull(answer.deviceCoachPrompt(data,q));assertNull(answer.coachRequest(data));assertNull(answer.cloudCoachBetaRequest("Mentor"))
    }
    @Test fun explicitConclusionUsesOnlyLatestCompletedReviewAndPreservesOrdinaryBalance() {
        val f=V42Test();val session=f.sessions.first();val move=f.moves.first()
        val data=f.snap.copy(sets=f.snap.sets+listOf(
            WorkoutSet(move.id,9,500.0,30,rir=2,kind=WARM,confirmed=true),
            WorkoutSet(move.id,10,500.0,30,rir=2,confirmed=false)))
        val before=data.backup();val stats=f.analysis(data);val review=checkNotNull(stats.reviewCompleted(session))
        val answer=LocalCoach.ask(stats,q)
        assertEquals("Trainingsfazit",answer.kind);assertEquals("Fazit",answer.context.intent);assertEquals("Zuletzt",answer.context.period)
        assertTrue(answer.text.contains("1.875 kg Arbeitsvolumen · 3 Arbeitssätze · 30 Wiederholungen."))
        assertTrue(answer.text.contains("Was gut lief:"));review.positives.forEach{assertTrue(answer.text.contains(it))}
        assertTrue(answer.text.contains("Darauf achten:"));review.limitations.forEach{assertTrue(answer.text.contains(it))}
        assertTrue(answer.text.contains(review.recommendation));assertTrue(answer.text.contains(review.projection ?: checkNotNull(review.projectionReason)))
        assertEquals(listOf(session.id),answer.evidence.map{it.session.id}.distinct())
        assertEquals("Verlauf",answer.destination);assertEquals(before,data.backup());noSupplement(answer,data)
        assertEquals("Trainingsfazit",LocalCoach.ask(stats,Question("Was lief gut?")).kind)
        assertEquals("Belegt",LocalCoach.ask(stats,Question("Wie lief mein Training?")).kind)
    }
    @Test fun historicalPeriodAndLiveOnlySessionDoNotMisreportAnIncompleteWorkout() {
        val f=V42Test();val live=WorkoutSession("Synthetic live",f.time, id="conclusion-live")
        val data=f.snap.copy(sessions=f.snap.sessions+live);val stats=f.analysis(data)
        val previous=LocalCoach.ask(stats,Question("Trainingsfazit gestern"))
        assertEquals("Trainingsfazit",previous.kind);assertEquals(listOf(f.sessions.first().id),previous.evidence.map{it.session.id}.distinct())
        val historic=LocalCoach.ask(stats,Question("Trainingsfazit",period="Vorwoche",intent="Fazit"))
        assertEquals("Unbekannt",historic.kind)
        val today=LocalCoach.ask(stats,Question("Trainingsfazit heute"));assertEquals("Unbekannt",today.kind)
        assertTrue(today.text.contains("keine abgeschlossene Einheit"));assertTrue(today.text.contains("laufende Einheit"));assertTrue(today.evidence.isEmpty())
        val empty=LocalCoach.ask(Analysis(Snapshot(),f.day),q);assertEquals("Unbekannt",empty.kind);assertTrue(empty.evidence.isEmpty())
        noSupplement(today,data)
    }
    @Test fun sameDayVolumeAndSessionConclusionRemainSeparate() {
        val f=V42Test();val original=f.sessions.first();val latest=original.copy(start=original.start+3_600_000L,end=original.end!!+3_600_000L)
        val other=original.copy(id="conclusion-other",name="Synthetic extra",end=original.start+60_000L)
        val move=WorkoutSessionExercise(other.id,f.ex.id,0,Target(count=1),id="conclusion-other-move")
        val set=WorkoutSet(move.id,0,50.0,8,rir=2,confirmed=true,id="conclusion-other-set")
        val data=f.snap.copy(sessions=listOf(latest,other)+f.sessions.drop(1),moves=f.moves+move,sets=f.sets+set)
        val answer=LocalCoach.ask(f.analysis(data),q)
        assertTrue(answer.text.contains("1.875 kg Arbeitsvolumen"));assertTrue(answer.text.contains("Kumuliertes Tagesvolumen: 2.275 kg"))
        assertEquals(listOf(latest.id),answer.evidence.map{it.session.id}.distinct());noSupplement(answer,data)
    }
    @Test fun complaintGatesProjectionAndKeepsRawNoteLocal() {
        val f=V42Test();val latest=f.sessions.first().copy(note="Knie schmerzt")
        val data=f.snap.copy(sessions=listOf(latest)+f.sessions.drop(1))
        val answer=LocalCoach.ask(f.analysis(data),q)
        assertTrue(answer.painStop);assertTrue(answer.text.contains("Bei möglichen Beschwerden wird keine Prognose angezeigt."))
        assertFalse(answer.text.contains("Knie schmerzt"));noSupplement(answer,data)
    }
}
