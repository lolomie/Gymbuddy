package de.gymos

import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class OfflineForecastConsistencyTest {
    private val zone = ZoneOffset.UTC
    private val start = LocalDate.of(2025, 1, 6)
    private val q = Question("Prognose Bankdrücken")
    private data class Fixture(val stats: Analysis, val ex: Exercise, val latest: WorkoutSession) {
        fun series() = stats.series(ex.id, latest.day)
        fun assessed() = stats.assessStrengthProjection(ex.id, latest, series())
    }
    private fun fixture(reserveChanged: Boolean = false, outsideTarget: Boolean = false,
        note: String = "", lowEnergy: Boolean = false, gear: String = "Langhantel"): Fixture {
        val ex = catalog.first().copy(gear = gear)
        val sessions = (0..3).map { i ->
            val t = start.plusDays(i * 2L).atStartOfDay(zone).toInstant().toEpochMilli()
            WorkoutSession("Synthetic", t, t + 60_000L, note = if(i == 3) note else "", day = "same", active = null, id = "forecast-$i")
        }
        val moves = sessions.mapIndexed { i,s -> WorkoutSessionExercise(s.id, ex.id, 0, Target(count=3,low=8,high=12,seconds=0), id="forecast-move-$i") }
        val rows = moves.flatMapIndexed { i,m -> (0..2).map { j ->
            val reps = if(outsideTarget && i==3) listOf(13,7,7)[j] else if(j==0) 8+i else 8
            WorkoutSet(m.id,j,50.0,reps,rir=if(reserveChanged && i==3)3 else 2,confirmed=true,id="forecast-row-$i-$j")
        } }
        val latest = sessions.last()
        val options = Options(quotes=false,memory=false,checkins=if(lowEnergy) mapOf(latest.id to "Wenig Energie") else emptyMap())
        val data = Snapshot(exercises=listOf(ex),sessions=sessions,moves=moves,sets=rows,
            settings=listOf(NotificationSettings(extra=backupFormat.encodeToString(options))))
        return Fixture(Analysis(data,start.plusDays(6),zone),ex,latest)
    }
    private fun noSupplement(answer: Answer, f: Fixture) {
        assertNull(answer.deviceCoachPrompt(f.stats.data,q))
        assertNull(answer.coachRequest(f.stats.data))
        assertNull(answer.cloudCoachBetaRequest("Mentor"))
    }
    @Test fun validSessionReviewQuestionAndChartShareObservedRange() {
        val f=fixture(); val p=checkNotNull(f.assessed().projection)
        assertNull(f.assessed().reason)
        assertEquals(4,p.samples); assertEquals(50.0,p.load,0.0)
        assertEquals(27,p.last);assertEquals(27,p.low);assertEquals(28,p.high)
        assertEquals(p,checkNotNull(f.stats.reviewCompleted(f.latest)).exercises.single().projection)
        assertEquals(RangeEstimate(27.0,28.0),strengthForecast(f.series(),zone))
        assertEquals(28.0,p.representativePoint(f.series()),0.0)
        val answer=LocalCoach.ask(f.stats,q)
        assertEquals("Szenario",answer.kind);assertTrue(answer.text.contains("50 kg etwa 27–28 Gesamtwiederholungen"))
        assertTrue(answer.text.contains("keine Garantie"));assertEquals(4,answer.evidence.size)
        noSupplement(answer,f)
    }
    @Test fun changedReserveAndOutOfTargetSetsDoNotBecomeOptimisticForecasts() {
        for((f,reason) in listOf(fixture(reserveChanged=true) to "1 von 4 aufeinanderfolgenden",
            fixture(outsideTarget=true) to "außerhalb des vorgesehenen Wiederholungsbereichs")) {
            assertNull(strengthForecast(f.series(),zone)); val assessed=f.assessed();assertNull(assessed.projection)
            assertTrue(assessed.reason.orEmpty().contains(reason))
            assertEquals(assessed.reason,checkNotNull(f.stats.reviewCompleted(f.latest)).exercises.single().projectionReason)
            val answer=LocalCoach.ask(f.stats,q);assertEquals("Unbekannt",answer.kind)
            assertTrue(answer.text.contains(reason));assertFalse(answer.text.contains("27–28 Gesamtwiederholungen"))
            noSupplement(answer,f)
        }
    }
    @Test fun latestContextBlocksForecastWithoutExposingNotes() {
        val cases=listOf(fixture(note="Knie schmerzt") to ProjectionBlock.CONCERN,
            fixture(lowEnergy=true) to ProjectionBlock.LOW_ENERGY,
            fixture(gear="Unterstützt") to ProjectionBlock.NON_COMPARABLE_GEAR)
        for((f,block) in cases) {
            val assessed=f.assessed();assertNull(assessed.projection);assertEquals(block,assessed.block)
            assertEquals(block.reason,checkNotNull(f.stats.reviewCompleted(f.latest)).exercises.single().projectionReason)
            val answer=LocalCoach.ask(f.stats,q);assertEquals("Unbekannt",answer.kind);assertTrue(answer.text.contains(block.reason))
            assertEquals(block==ProjectionBlock.CONCERN,answer.painStop)
            assertFalse(answer.text.contains("Knie schmerzt"));assertFalse(answer.text.contains("27–28 Gesamtwiederholungen"))
            noSupplement(answer,f)
        }
    }
    @Test fun staleOrInsufficientSeriesExplainsWhyButNeverInventsRange() {
        val f=fixture();val stale=f.stats.assessStrengthProjection(f.ex.id,f.latest,f.series().dropLast(1))
        assertNull(stale.projection);assertTrue(stale.reason.orEmpty().contains("zuletzt erfasste Einheit"))
        val insufficient=f.stats.assessStrengthProjection(f.ex.id,f.latest,f.series().takeLast(3))
        assertNull(insufficient.projection);assertTrue(insufficient.reason.orEmpty().contains("3 von 4"))
    }
    @Test fun earlierSameDayPartialWorkoutDoesNotReplaceDistinctDayEvidence() {
        val f=fixture();val last=f.latest.copy(start=f.latest.start+3_600_000L,end=f.latest.end!!+3_600_000L)
        val earlier=f.latest.copy(id="forecast-earlier-same-day",name="Synthetic partial",end=f.latest.start+60_000L)
        val move=WorkoutSessionExercise(earlier.id,f.ex.id,0,Target(count=3,low=8,high=12,seconds=0),id="forecast-earlier-move")
        val row=WorkoutSet(move.id,0,50.0,8,rir=2,confirmed=true,id="forecast-earlier-row")
        val d=f.stats.data
        val stats=Analysis(d.copy(sessions=d.sessions.dropLast(1)+listOf(earlier,last),moves=d.moves+move,sets=d.sets+row),f.stats.today,zone)
        val all=stats.series(f.ex.id,last.day)
        assertEquals(5,all.size)
        val chosen=projectionWindow(all,last,zone);assertEquals(4,chosen.size)
        assertTrue(chosen.none{it.session.id==earlier.id})
        val assessed=stats.assessStrengthProjection(f.ex.id,last,all)
        val p=checkNotNull(assessed.projection)
        assertEquals(p,checkNotNull(stats.reviewCompleted(last)).exercises.single().projection)
        assertEquals(27,p.low);assertEquals(28,p.high)
        val answer=LocalCoach.ask(stats,q);assertEquals("Szenario",answer.kind)
        assertEquals(4,answer.evidence.size);assertTrue(answer.evidence.none{it.session.id==earlier.id})
        assertTrue(answer.text.contains("27–28 Gesamtwiederholungen"))
    }
    @Test fun liveAttemptCannotBeForecastEvidence() {
        val f=fixture()
        val rows=f.series()
        assertNull(strengthForecast(rows.dropLast(1)+rows.last().copy(session=f.latest.copy(end=null,active=1)),zone))
    }
}
