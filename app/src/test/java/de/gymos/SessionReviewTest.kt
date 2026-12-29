package de.gymos
import java.time.*
import org.junit.Assert.*
import org.junit.Test
class SessionReviewTest {
    private val zone=ZoneOffset.UTC
    private val start=LocalDate.of(2026,1,1).atStartOfDay(zone).toInstant().toEpochMilli()
    private fun attempts()=(0..3).map { i ->
        val session=WorkoutSession("Training",start+i*2*86400000L,start+i*2*86400000L+60000,day="same",active=null)
        Attempt(session,Target(),(0..2).map{j->WorkoutSet("m$i",j,50.0,if(j==0) 8+i else 8,rir=2,confirmed=true)})
    }
    @Test fun projectionUsesFourComparableDaysAndBoundedObservedTrend() {
        val series=attempts(); val p=checkNotNull(sessionProjection(series,zone))
        assertEquals(4,p.samples); assertEquals(27,p.last); assertEquals(27,p.low); assertEquals(28,p.high)
        assertNull(sessionProjection(series.takeLast(3),zone))
        val latest=series.last()
        for (bad in listOf(latest.copy(sets=latest.sets.dropLast(1)),latest.copy(sets=latest.sets.map{it.copy(kg=51.0)}),latest.copy(sets=latest.sets.map{it.copy(rir=null)}),latest.copy(sets=latest.sets.map{it.copy(rir=1)}),latest.copy(sets=latest.sets.map{it.copy(confirmed=false)}),latest.copy(sets=latest.sets.map{it.copy(kind=WARM)}),latest.copy(session=latest.session.copy(start=series[2].session.start)))) assertNull(sessionProjection(series.dropLast(1)+bad,zone))
        val mixed=series.dropLast(1)+latest.copy(sets=latest.sets.mapIndexed{ i, row -> if(i==0)row.copy(reps=9) else row })
        assertNull(sessionProjection(mixed,zone))
    }
    @Test fun reviewUsesOnlyCurrentConfirmedWorkAndNoFutureComparison() {
        val fixture=V42Test(); val s=fixture.sessions.first()
        val m=fixture.moves.first()
        val extra=listOf(WorkoutSet(m.id,9,500.0,30,rir=2,kind=WARM,confirmed=true),WorkoutSet(m.id,10,500.0,30,rir=2,confirmed=false))
        val data=fixture.snap.copy(sets=fixture.snap.sets+extra)
        val review=checkNotNull(fixture.analysis(data).reviewCompleted(s))
        assertEquals(3,review.sets); assertEquals(30,review.reps); assertEquals(1875.0,review.volume,0.001)
        assertEquals(3,review.exercises.single().delta)
        assertNull(review.exercises.single().projection)
        val old=checkNotNull(fixture.analysis(data).reviewCompleted(fixture.sessions.last()))
        assertNull(old.exercises.single().prior); assertNull(old.exercises.single().delta)
    }
    @Test fun painAndLowEnergyNeverGetSteigerung() {
        val fixture=V42Test(); val s=fixture.sessions.first(); val concern=s.copy(note="Knie schmerzt")
        val pain=fixture.snap.copy(sessions=fixture.sessions.map{if(it.id==s.id) concern else it})
        val r=checkNotNull(fixture.analysis(pain).reviewCompleted(concern)); assertNull(r.projection); assertTrue(r.recommendation.contains("nicht weitertrainieren")); assertTrue(r.projectionReason.orEmpty().contains("Beschwerden"))
        val tired=fixture.options(Options(checkins=mapOf(s.id to "Wenig Energie")))
        val t=checkNotNull(fixture.analysis(tired).reviewCompleted(s)); assertNull(t.projection); assertTrue(t.recommendation.contains("Erholung")); assertTrue(t.projectionReason.orEmpty().contains("wenig Energie"))
    }

    @Test fun assessmentExplainsMissingComparablesWithoutInventingRange() {
        val series = attempts()
        val three = assessSessionProjection(series.take(3), zone)
        assertNull(three.projection)
        assertTrue(three.reason.orEmpty().startsWith("3 von 4 aufeinanderfolgenden vergleichbaren Versuchen"))
        val four = assessSessionProjection(series, zone)
        assertNull(four.reason)
        val p = checkNotNull(four.projection)
        assertEquals(4, p.samples); assertEquals(50.0, p.load, 0.001)
        assertEquals(27, p.last); assertEquals(27, p.low); assertEquals(28, p.high)
        val latest = series.last()
        val changedLoad = latest.copy(sets = latest.sets.map { it.copy(kg = 51.0) })
        val changed = assessSessionProjection(series.dropLast(1) + changedLoad, zone)
        assertNull(changed.projection); assertTrue(changed.reason.orEmpty().startsWith("1 von 4"))
        val noReserve = latest.copy(sets = latest.sets.map { it.copy(rir = null) })
        val unknown = assessSessionProjection(series.dropLast(1) + noReserve, zone)
        assertNull(unknown.projection); assertTrue(unknown.reason.orEmpty().contains("Wiederholungsreserve"))
    }

    @Test fun completedReviewCountsOneSessionSeparatelyFromSameDayVolume() {
        val ex = Exercise("QA Übung", "Brust", "Langhantel", id="qa-review-ex")
        val series = attempts().map { a -> a.copy(session = a.session.copy(start = a.session.start + 14_400_000L, end = a.session.end!! + 14_400_000L)) }
        val current = series.last()
        val sameDay = WorkoutSession("Separates Training", current.session.start - 7_200_000L, current.session.start - 3_600_000L, day = current.session.day, active = null)
        val extra = Attempt(sameDay, Target(), listOf(WorkoutSet("extra-move", 0, 50.0, 10, rir = 2, confirmed = true)))
        val all = series + extra
        val moves = all.map { WorkoutSessionExercise(it.session.id, ex.id, 0, it.goal) }
        val data = Snapshot(exercises = listOf(ex), sessions = all.map { it.session }, moves = moves,
            sets = all.zip(moves).flatMap { (a,m) -> a.sets.map { it.copy(move = m.id) } })
        val analysis = Analysis(data, current.session.start.date(zone), zone)
        val three = checkNotNull(analysis.reviewCompleted(series[2].session))
        assertNull(three.projection); assertTrue(three.projectionReason.orEmpty().contains("3 von 4"))
        val review = checkNotNull(analysis.reviewCompleted(current.session))
        assertEquals(27, review.reps); assertEquals(3, review.sets); assertEquals(1350.0, review.volume, 0.001)
        assertEquals(1850.0, analysis.volumeOn(current.session.start.date(zone)), 0.001)
        assertNull(review.projectionReason)
        val p = checkNotNull(review.exercises.single().projection)
        assertEquals(4, p.samples); assertEquals(27, p.low); assertEquals(28, p.high)
        assertTrue(review.projection.orEmpty().contains("50 kg etwa 27–28 Gesamtwiederholungen"))
    }
}
