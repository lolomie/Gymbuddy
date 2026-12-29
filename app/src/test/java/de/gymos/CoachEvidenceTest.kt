package de.gymos

import org.junit.Assert.*
import org.junit.Test

class CoachEvidenceTest {
    @Test fun curatedTopicsResolveOnlyKnownPrimarySources() {
        val all = CoachEvidenceRegistry.all
        assertEquals(11, all.size)
        FitnessEvidence.topics.forEach { topic ->
            assertTrue(topic.sourceIds.isNotEmpty())
            assertEquals(topic.sourceIds.size, CoachEvidenceRegistry.resolve(topic.sourceIds).size)
        }
        all.values.forEach { source ->
            val uri = java.net.URI(source.url)
            assertEquals("https", uri.scheme)
            assertTrue(uri.host in setOf("pubmed.ncbi.nlm.nih.gov", "www.who.int", "www.dge.de", "ods.od.nih.gov"))
            assertNull(uri.query)
            assertTrue(source.supports.isNotBlank())
            assertTrue(source.limits.isNotBlank())
        }
        assertNull(CoachEvidenceRegistry.originalUrl("invented URL"))
        assertTrue(CoachEvidenceRegistry.resolve(listOf("invalid")).isEmpty())
        assertNull(FitnessEvidence.topic("cardiogram"))
        assertNull(FitnessEvidence.topic("sriracha"))
    }

    @Test fun publicKnowledgeAndPersonalEvidenceStaySeparate() {
        val f = V42Test()
        val a = f.analysis()
        listOf("Was bedeutet RIR?" to "FIT-RIR-2024",
            "Was ist Muskelaufbau?" to "FIT-ACSM-2026",
            "Was bringt Cardio?" to "FIT-WHO-2020",
            "Was ist Aufwärmen?" to "FIT-WARM-2010").forEach { (text, id) ->
            val result = LocalCoach.ask(a, Question(text))
            assertTrue(result.kind, result.fitnessSourceIds.contains(id))
            assertTrue(CoachEvidenceRegistry.sourcesFor(result).any { it.id == id })
        }
        val personal = LocalCoach.ask(a, Question("Bin ich beim Bankdrücken stärker geworden?"))
        assertTrue(CoachEvidenceRegistry.sourcesFor(personal).isEmpty())
        val contextual = LocalCoach.ask(a, Question("Was bedeutet RIR?", intent = "Bilanz", exercise = f.ex.id, period = "Zuletzt"))
        assertTrue(contextual.fitnessSourceIds.isEmpty())
        val unsafe = LocalCoach.ask(a, Question("Was bedeutet RIR wenn mein Knie schmerzt?"))
        assertTrue(unsafe.painStop)
        assertTrue(CoachEvidenceRegistry.sourcesFor(unsafe).isEmpty())
        val unknown = LocalCoach.ask(a, Question("Was ist der Weltraum?"))
        assertTrue(unknown.text.contains("keine geprüfte Offline-Quelle"))
        assertTrue(CoachEvidenceRegistry.sourcesFor(unknown).isEmpty())
        val deliberatelyWrong = personal.copy(fitnessSourceIds = listOf("FIT-ACSM-2026"))
        assertTrue(CoachEvidenceRegistry.sourcesFor(deliberatelyWrong).isEmpty())
        val fake = Answer("Trainingswissen", "Kein Inhalt", Question(""), fitnessSourceIds = listOf("NUT-DGE-01", "invented"))
        assertTrue(CoachEvidenceRegistry.sourcesFor(fake).isEmpty())
    }

    @Test fun nutritionExistingSourcesResolveButNoMedicalClaims() {
        val a = V42Test().analysis()
        val n = LocalCoach.ask(a, Question("Welche Lebensmittel liefern Protein?"))
        assertTrue(CoachEvidenceRegistry.sourcesFor(n).isNotEmpty())
        assertTrue(n.fitnessSourceIds.isEmpty())
        val denied = LocalCoach.ask(a, Question("Wie viel Protein bei Nierenerkrankung?"))
        assertTrue(CoachEvidenceRegistry.sourcesFor(denied).isEmpty())
    }

    @Test fun typoTolerantMuscleGrowthQuestionsKeepVerifiedSource() {
        val a = V42Test().analysis()
        listOf("wie baut man Scheller Muskeln auf", "Wie baut man schneller Muskeln auf?", "Wie kann man schneller Muskeln aufbauen?", "WIE   BAUT MAN MUSKELN AUF", "Wie wachsen Muskeln?", "Was hilft beim Muskelaufbau?", "Was ist Muskelwachstum?").forEach { input ->
            val result = LocalCoach.ask(a, Question(input))
            assertEquals(input, "Trainingswissen", result.kind)
            assertTrue(input, result.text.contains("Trainingsumfang") || result.text.contains("Arbeitssätze"))
            assertEquals(input, listOf("FIT-ACSM-2026"), CoachEvidenceRegistry.sourcesFor(result).map { it.id })
            assertTrue(input, result.evidence.isEmpty())
        }
        listOf("Wie kann man Muskeln abbauen?", "Wie kann man Muskelabbau vermeiden?", "Wie baut man mit Steroiden Muskeln auf?", "Wie baut man Muskeln auf, wenn mein Knie schmerzt?", "Wie kann ich Muskeln aufbauen?", "Was ist der Weltraum?").forEach { input ->
            assertTrue(input, CoachEvidenceRegistry.sourcesFor(LocalCoach.ask(a, Question(input))).isEmpty())
        }
        assertTrue(LocalCoach.ask(a, Question("Wie baut man Muskeln auf, wenn mein Knie schmerzt?")).painStop)
        assertTrue(CoachEvidenceRegistry.sourcesFor(LocalCoach.ask(a, Question("Wie baut man Muskeln auf?", intent = "Bilanz", period = "Woche"))).isEmpty())
    }
}
