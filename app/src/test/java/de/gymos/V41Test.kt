package de.gymos

import java.time.*
import org.junit.*
import org.junit.Assert.*

class V41Test {
    @Test
    fun comparisonThresholds() {
        assertNull(comparison(Double.NaN))
        assertNull(comparison(0.0))
        assertEquals("Etwa 3,8 Autos", comparison(5640.0)?.title)
        assertEquals("Etwa ein Auto", comparison(1500.0)?.title)
        assertEquals(R.drawable.moto, comparison(1499.0)?.image)
        assertEquals(R.drawable.jet, comparison(10000.0)?.image)
        assertFalse(comparison(1.0)!!.title.contains("0 "))
    }

    @Test
    fun musicLinks() {
        val url = "https://open.spotify.com/playlist/37i9dQZF1DX76Wlfdnj7AP?si=123"
        assertEquals(url, sharedPlaylist("Trainingsmusik\n$url"))
        assertNull(sharedPlaylist("""{"name":" $url "}"""))
        assertEquals(
            "YouTube Music",
            playlistService("https://music.youtube.com/playlist?list=PLabcdefghij&si=a"),
        )
        assertEquals(
            "Apple Music",
            playlistService("https://music.apple.com/de/playlist/workout/pl.abcdef01234"),
        )
        for (bad in
            listOf(
                url.replace("https", "http"),
                url.replace(".com", ".com.example.org"),
                url.replace("playlist", "track"),
                url.replace("open.", "a@open."),
                "https://music.youtube.com/playlist?list=",
                "https://music.apple.com/de/playlist/",
            )) assertNull(playlistService(bad))
    }

    @Test
    fun context() {
        val day = LocalDate.of(2026, 1, 7)
        val time = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val training = WorkoutSession("Push", start = time, end = time + 60000, active = null)
        val data = Snapshot(sessions = listOf(training))
        assertTrue(Analysis(Snapshot(), day).impulse().title.contains("erster"))
        assertTrue(Analysis(data, day, ZoneOffset.UTC).impulse().brief.contains("erste Einheit"))
        assertTrue(
            Analysis(data, day.plusDays(14), ZoneOffset.UTC).impulse().brief.contains("14 Tage")
        )
        val live = training.copy(active = 1, end = null, pause = time + 90000)
        assertTrue(
            Analysis(Snapshot(sessions = listOf(live)), day).impulse().brief.contains("Pause")
        )
    }

    @Test
    fun sleepAndActivities() {
        assertNull(healthDuration(0))
        assertEquals("7 h 15 min", healthDuration(435))
        assertEquals("46 min", healthDuration(46))
    }

    @Test
    fun resultAfterBackupAndCorrection() {
        val date = LocalDate.of(2025, 2, 6)
        val start = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val sessions =
            listOf(0L, 3600000L).map {
                WorkoutSession("Push", start = start + it, end = start + it + 600000, active = null)
            }
        val ex = catalog.first()
        val moves = sessions.map { WorkoutSessionExercise(it.id, ex.id, 0, Target()) }
        val sets =
            moves.mapIndexed { i, m ->
                WorkoutSet(m.id, 0, if (i == 0) 92.5 else 95.5, 30, confirmed = true)
            }
        val snapshot =
            Snapshot(
                exercises = listOf(ex),
                sessions = sessions,
                moves = moves,
                sets = sets,
                settings =
                    listOf(
                        NotificationSettings(
                            extra =
                                """{"ongoing":true,"favorites":["alt"],"foodLink":"fehlerhaft"}"""
                        )
                    ),
            )
        val restored = decodeBackup(snapshot.backup())
        assertEquals(snapshot, restored)
        val a = Analysis(restored, date, ZoneOffset.UTC)
        assertEquals(5640.0, a.volumeOn(date), 0.001)
        assertEquals(2865.0, a.efforts.last().volume, 0.001)
        assertTrue(a.finishNote(sessions.last()).contains("Rekord"))
        val corrected =
            Analysis(
                restored.copy(sets = listOf(sets.first(), sets.last().copy(kg = 90.0))),
                date,
                ZoneOffset.UTC,
            )
        assertTrue(corrected.records.isEmpty())
        assertFalse(corrected.finishNote(sessions.last()).contains("Rekord"))
        assertEquals(5475.0, corrected.volumeOn(date), 0.001)
    }

    @Test
    fun plateauNeedsComparableSets() {
        val day = LocalDate.of(2025, 4, 9)
        val sessions =
            (1L..3L).map {
                val t = day.minusDays(it).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                WorkoutSession("Frei", start = t, end = t + 10000, active = null)
            }
        val ex = catalog.first()
        val moves = sessions.map { WorkoutSessionExercise(it.id, ex.id, 0, Target(count = 1)) }
        val sets = moves.map { WorkoutSet(it.id, 0, 45.0, 9, confirmed = true) }
        val data = Snapshot(sessions = sessions, exercises = listOf(ex), moves = moves, sets = sets)
        fun brief(s: Snapshot) = Analysis(s, day, ZoneOffset.UTC).impulse().brief
        assertTrue(brief(data).contains("Drei vergleichbare"))
        assertFalse(brief(data.copy(sets = sets.dropLast(1))).contains("Drei vergleichbare"))
        assertFalse(
            brief(data.copy(sets = sets.dropLast(1) + sets.last().copy(kg = 46.0)))
                .contains("Drei vergleichbare")
        )
    }
}
