package de.gymos

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.graphics.Bitmap
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.time.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class) class LowResourceCoreTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.now(zone)
    private fun fixture(n: Int): Snapshot {
        val exercises = catalog.take(10)
        val sessions = List(n) { i ->
            val t = today.minusDays(i.toLong() * 2 + 1).atStartOfDay(zone).toInstant().toEpochMilli()
            WorkoutSession("Synthetic", t, t + 3_600_000, active = null, id = "qa-session-$i")
        }
        val moves = sessions.flatMapIndexed { i, s ->
            List(4) { j -> WorkoutSessionExercise(s.id, exercises[(i + j) % exercises.size].id, j, Target(count = 10), id = "qa-move-$i-$j") }
        }
        val sets = moves.flatMap { m ->
            List(10) { j -> WorkoutSet(m.id, j, 30.0, 8, 2, WORK, true, id = "qa-set-${m.id}-$j") }
        }
        val cardio = List(300) { i ->
            CardioSession(today.minusDays(i.toLong() + 1).toEpochDay(), CardioModality.WALK.key, 20, 1000, id = "qa-cardio-$i")
        }
        return Snapshot(exercises = exercises, sessions = sessions, moves = moves, sets = sets, cardio = cardio)
    }
    private fun ms(start: Long) = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
    private fun p95(samples: List<Double>) = samples.sorted()[(kotlin.math.ceil(samples.size * .95).toInt() - 1).coerceIn(0, samples.lastIndex)]

    @Test fun seededCoreLookupAndAnalysis() = runBlocking {
        val c = ApplicationProvider.getApplicationContext<Context>()
        val name = "qa-perf-${uid()}.db"
        val db = Room.databaseBuilder(c, GymDatabase::class.java, name).build()
        try {
            val source = fixture(500)
            db.dao().restore(source)
            val read = db.dao().read()
            assertEquals(500, read.history.size)
            assertEquals(20_000, read.sets.size)
            assertEquals(300, read.cardio.size)
            val analysisTimes = mutableListOf<Double>()
            val queryTimes = mutableListOf<Double>()
            repeat(12) { i ->
                val start = SystemClock.elapsedRealtimeNanos()
                val a = Analysis(read.copy(), today, zone)
                val full = withContext(Dispatchers.Default) { a.efforts.sumOf { it.work.size } to a.records.size }
                assertEquals(20_000, full.first)
                if (i >= 2) analysisTimes += ms(start)
                val begin = SystemClock.elapsedRealtimeNanos()
                repeat(100) { j ->
                    val sess = read.history[j]
                    assertEquals(4, read.movesOf(sess.id).size)
                    assertEquals(10, read.setsOf(read.movesOf(sess.id).first().id).size)
                    assertEquals(4, a.effortRows(sess).size)
                }
                if (i >= 2) queryTimes += ms(begin)
            }
            Log.i("GYM_PERF", "seed=500/20000 analysis_p95_ms=${p95(analysisTimes)} lookup100_p95_ms=${p95(queryTimes)} pss_kb=${android.os.Debug.getPss()}")
            // Deliberately coarse gross-regression gates; not UI frame or physical phone metrics.
            assertTrue("Seed analysis exceeds 2s", p95(analysisTimes) < 2000.0)
            assertTrue("100 indexed lookups exceed 250ms", p95(queryTimes) < 250.0)
            val backup = read.backup()
            assertEquals(read, decodeBackup(backup))
            assertEquals(300, decodeBackup(backup).cardio.size)
        } finally { db.close(); c.deleteDatabase(name) }
    }

    @Test fun malformedOrOversizedCrewImagesAreRejectedBeforeDecode() {
        fun picture(w: Int, h: Int): String {
            val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val out = ByteArrayOutputStream()
            try { assertTrue(bm.compress(Bitmap.CompressFormat.PNG, 100, out)) }
            finally { bm.recycle() }
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        }
        assertNull(decodeCrewPreview("not an image"))
        assertNull(decodeCrewPreview("a".repeat(400_001)))
        assertNull(decodeCrewPreview(picture(1081, 1))) // small compressed file, invalid dimensions
        val valid = checkNotNull(decodeCrewPreview(picture(48, 48), compact = true))
        assertTrue(valid.width in 1..48)
        assertTrue(valid.height in 1..48)
        valid.recycle()
    }
}
