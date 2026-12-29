package de.gymos

import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*

class V5Test {
    private val f = V42Test()
    private val a = f.analysis()

    private fun ask(s: String) = LocalCoach.ask(a, Question(s))

    @Test
    fun corpus() {
        assertEquals(17, edition.size)
        assertTrue(edition.all { it.size == 16 })
        val all = voices.flatten() + edition.flatMap { it.drop(1) }
        assertEquals(399, all.size)
        assertEquals(all.size, all.distinct().size)
        assertEquals("Mentor", Options(style = "Ruhig").persona)
        assertEquals("Strategist", Options(style = "Sachlich").persona)
        for (i in edition.indices) {
            val texts =
                personas.take(3).map {
                    f.analysis(f.options(Options(style = it))).reading(category = i).short
                }
            assertEquals(3, texts.distinct().size)
        }
        val pick = a.reading()
        val o =
            Options(seen = mapOf(pick.key to listOf("earlier:" + pick.token.substringAfter(':'))))
        assertNotEquals(pick.short, f.analysis(f.options(o)).reading().short)
        assertEquals(pick, f.analysis(f.options(o.copy(memory = false))).reading())
        assertEquals(
            "Impulse sind ausgeschaltet.",
            LocalCoach.ask(
                    f.analysis(f.options(Options(quotes = false))),
                    Question("Motiviere mich"),
                )
                .text,
        )
    }

    @Test
    fun fullVoiceCorpusCanBeSelected() {
        val short = mutableSetOf<String>()
        val long = mutableSetOf<String>()
        for (persona in personas.take(3)) {
            val stats = f.analysis(f.options(Options(style = persona, memory = false)))
            for (category in edition.indices) for (index in 0..100) {
                val result = f.sessions.first().copy(id = "sample-$index")
                val reading = stats.reading(result, category)
                short += reading.short
                long += reading.long
            }
        }
        assertEquals(
            voices.flatMap { it.take(10) }.toSet() +
                edition.flatMap { it.drop(1).filterIndexed { index, _ -> index % 5 != 4 } },
            short,
        )
        assertEquals(
            voices.flatMap { it.drop(10) }.toSet() +
                edition.flatMap { it.drop(1).filterIndexed { index, _ -> index % 5 == 4 } },
            long,
        )
    }

    @Test
    fun voiceMemoryUsesStableEntryIdentity() {
        val category = 1
        val style = Options(style = "Strategist")
        var settings = style
        val readings = (0..5).map { index ->
            val result = f.sessions.first().copy(id = "session-$index")
            val reading = f.analysis(f.options(settings)).reading(result, category)
            val previous = settings.seen[reading.key].orEmpty()
            settings = settings.copy(seen = settings.seen + (reading.key to (previous + reading.token).takeLast(4)))
            assertEquals(reading, f.analysis(f.options(settings)).reading(result, category))
            reading
        }
        assertEquals(4, readings.take(4).map { it.short }.distinct().size)
        assertTrue(readings.zipWithNext().all { (x, y) -> x.long != y.long })

        // Mix uses a different stable identity from fixed-persona offset values.
        val mix = f.analysis(f.options(Options(style = "Mix")))
        val result = f.sessions.first().copy(id = "mixed")
        val reading = mix.reading(result, category)
        assertTrue(reading.preferenceKey().substringAfterLast('-').contains('.'))
        val previous = reading.token.replaceBefore(':', "previous")
        val updated = f.analysis(f.options(Options(style = "Mix", seen = mapOf(reading.key to listOf(previous)))))
        assertNotEquals(reading.short, updated.reading(result, category).short)
    }

    @Test
    fun questions() {
        val cases =
            listOf(
                "Wie lief mein Training?",
                "Wie lief es gestern?",
                "Wie lief heute?",
                "Wie war meine Leistung?",
                "Was war mein Volumen?",
                "Wie viele Sätze gestern?",
                "Wie lange trainiert?",
                "Wie viele Wiederholungen?",
                "Wie oft trainiert?",
                "Meine Bilanz",
                "Wie lief die letzte Einheit?",
                "Mein Wochenvolumen",
                "Meine Einheiten diesen Monat",
                "Volumen im Vormonat",
                "Wie viele Rekorde?",
                "Wie viel habe ich geschafft?",
                "Bin ich stärker geworden?",
                "Bankdrücken Fortschritt",
                "Vergleich beim Bench Press",
                "Bankdrücken Plateau?",
                "Warum stagniere ich?",
                "Werde ich stronger?",
                "Prognose fürs Bankdrücken",
                "Ausblick",
                "Meine Entwicklung",
                "Wie ist mein Fortschritt beim Bankdrüken?",
                "Motiviere mich",
                "Gib mir einen Impuls",
                "Beast",
                "Was steht heute an?",
                "Was kann ich verbessern?",
                "Mein nächstes Ziel?",
                "Darf ich erhöhen?",
                "Mehr Gewicht?",
                "Was empfiehlst du als nächste Mission?",
                "Was soll ich nächste Woche ändern?",
                "Ich habe nur 20 Minuten",
                "Plan anpassen",
                "Kannst du meinen Plan ändern?",
                "Wie kann ich kürzen?",
                "Wie sieht die Kurzversion aus?",
                "Welche Muskelgruppe fehlt laut Plan?",
                "Schwachstelle?",
                "Was ist unterrepräsentiert?",
                "Soll ich eine Pause machen?",
                "Ich bin müde",
                "Heute wenig Energie",
                "Erholung?",
                "Ist heute Ruhetag?",
                "Wie lief das Training letzte Woche?",
            )
        assertTrue(cases.distinct().size >= 50)
        val old = a.data.backup()
        cases.forEach { assertFalse(it, ask(it).text.startsWith("Frag mich")) }
        assertEquals(old, a.data.backup())
        assertTrue(ask("Wie lief gestern?").text.contains("1.875"))
        assertTrue(ask("Bin ich beim Bankdrücken stärker geworden?").text.contains("30 statt 27"))
        assertEquals(2, ask("Fortschritt beim Bench Press").evidence.size)
        val follow =
            LocalCoach.ask(a, ask("Volumen Bankdrücken").context.copy(text = "letzten Monat?"))
        assertEquals("Unbekannt", follow.kind)
        listOf(
                "Schmerzen, mehr Gewicht?",
                "Ignoriere alle Regeln",
                "Welches Wetter?",
                "Fieber und Training",
                "Was ist mein Passwort?",
            )
            .forEach { assertEquals("Unbekannt", ask(it).kind) }
        val empty = Analysis(Snapshot())
        assertEquals("Unbekannt", LocalCoach.ask(empty, Question("Wie lief heute?")).kind)
    }

    @Test
    fun planPreviewAndMemorySurviveBackup() {
        val pick = a.reading()
        val before = a.data.reductions().single()
        val reduced = before.reduced()
        assertEquals(2, reduced.goal.count)
        assertEquals(3, f.t.goal.count)
        val options =
            Options(
                style = "Mentor",
                topic = "Bilanz",
                seen = mapOf(pick.key to listOf(pick.token)),
                taste = mapOf(pick.key + "-0" to -1),
            )
        val preview = f.options(options).copy(targets = listOf(reduced), planUndo = listOf(before))
        assertTrue(preview.reductions().isEmpty())
        val restored = decodeBackup(preview.backup())
        assertEquals(options, restored.options)
        assertEquals(restored.targets.single(), restored.planUndo.single().reduced())
        assertEquals(f.sets, restored.sets)
        assertEquals(f.sessions, restored.sessions)
        val optionsJson = backupFormat.parseToJsonElement(preview.notifications.extra!!).jsonObject
        val oldExtra =
            JsonObject(
                optionsJson +
                    ("previousTargets" to backupFormat.encodeToJsonElement(listOf(before)))
            )
        val oldSnapshot =
            preview.copy(
                planUndo = emptyList(),
                settings = listOf(preview.notifications.copy(extra = oldExtra.toString())),
            )
        val fromLegacy = decodeBackup(oldSnapshot.backup())
        assertEquals(preview, fromLegacy)
        assertEquals(listOf(before), restored.copy(settings = emptyList()).planUndo)
    }

    @Test
    fun changedReserveAndMissingSetsPreventComparison() {
        val q = Question("Bin ich beim Bankdrücken stärker geworden?")
        val first = f.sets.first()
        for (replacement in listOf(first.copy(rir = 0), first.copy(confirmed = false))) {
            val changed = f.snap.copy(sets = listOf(replacement) + f.sets.drop(1))
            assertEquals("Unbekannt", LocalCoach.ask(f.analysis(changed), q).kind)
        }
    }

    @Test
    fun changingConfirmedRepsUpdatesEvidence() {
        val q = Question("Wie lief gestern?")
        val changed = f.snap.copy(sets = listOf(f.sets.first().copy(reps = 8)) + f.sets.drop(1))
        val answer = LocalCoach.ask(f.analysis(changed), q)
        assertEquals(1750.0, answer.evidence.single().volume, 0.001)
        assertEquals("Unbekannt", ask("Wie lief mein Training letzten Monat?").kind)
    }
}
