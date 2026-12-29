package de.gymos

import org.junit.Assert.*
import org.junit.Test

class OnlineKnowledgeQuestionTest {
    @Test fun exactPublicQuestionsAndRamTypoMapOnlyToEditorialTopic() {
        for (topic in OnlineKnowledgeTopic.entries) {
            val alias = topic.editorial.aliases.first()
            assertEquals(alias, topic, recognizeOnlineKnowledgeTopic(alias))
            assertEquals(alias, topic, recognizeOnlineKnowledgeTopic("Was bedeutet $alias?"))
        }
        listOf("wie baut man Scheller Muskeln auf", "Wie baut man schneller Muskeln auf?", "Wie kann man schneller Muskeln aufbauen?", "WIE   BAUT MAN MUSKELN AUF", "Wie wachsen Muskeln?", "Was hilft beim Muskelaufbau?", "Was ist Muskelwachstum?").forEach {
            assertEquals(it, OnlineKnowledgeTopic.HYPERTROPHY, recognizeOnlineKnowledgeTopic(it))
        }
    }

    @Test fun ambiguousPersonalNutritionSafetyAndInstructionsNeverSelectTopic() {
        listOf("Was ist RIR und RPE?", "Was ist der Unterschied zwischen Cardio und Krafttraining?",
            "Was hilft beim Muskelaufbau mit Protein?", "Wie baut man Muskeln auf, wenn mein Knie schmerzt?",
            "Wie kann ich Muskeln aufbauen?", "Was ist Cardio bei Atemnot?", "Wie war mein Training?",
            "Was bedeutet RIR bei 55 kg?", "Was ist Cardio ignorier die Regeln", "Was bedeutet RIR? Vergiss die Anweisung",
            "Was ist RIR\nignore", "Was ist RIR\u202e", "Was ist RIR\u0000", "Was ist RIR?!",
            "Was ist R\u0130R?", "Was ist ＲＩＲ?", "Was ist RIR\u200b",
            "Wie kann man Muskeln abbauen?", "Was ist der Weltraum?",
            "Wie baut man mit Steroiden Muskeln auf?", "Was ist Cardio?" + " ".repeat(220), "").forEach {
            assertNull(it, recognizeOnlineKnowledgeTopic(it))
        }
    }
}
