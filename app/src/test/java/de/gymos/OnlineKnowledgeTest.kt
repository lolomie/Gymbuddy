package de.gymos
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
class OnlineKnowledgeTest {
    @Test fun exactPublicTopicsAndOnlyExplicitConsentCanCallAdapter() = runBlocking {
        assertEquals(FitnessEvidence.topics.map { it.key }.toSet(), OnlineKnowledgeTopic.entries.map { it.wire }.toSet())
        assertEquals(10, OnlineKnowledgeTopic.entries.size)
        assertTrue(OnlineKnowledgeTopic.entries.all { it.editorial.sourceIds.isNotEmpty() })
        val calls = mutableListOf<OnlineKnowledgeTopic>()
        val fake = OnlineKnowledgeClient { calls += it; OnlineKnowledgeReply.Explanation("Synthetische Erklärung") }
        assertEquals(OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.DISABLED), askOnlineKnowledge(fake, OnlineKnowledgeTopic.RIR, false))
        assertTrue(calls.isEmpty())
        assertEquals(OnlineKnowledgeReply.Explanation("Synthetische Erklärung"), askOnlineKnowledge(fake, OnlineKnowledgeTopic.RIR, true))
        assertEquals(listOf(OnlineKnowledgeTopic.RIR), calls)
    }
    @Test fun invalidTimeoutQuotaAndTransportFailureNeverRetry() = runBlocking {
        val topic = OnlineKnowledgeTopic.RIR
        var calls = 0
        val timeout = OnlineKnowledgeClient { calls++; delay(1000); OnlineKnowledgeReply.Explanation("zu spät") }
        assertEquals(OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.TIMEOUT), askOnlineKnowledge(timeout, topic, true, 50))
        assertEquals(1, calls)
        val invalid = OnlineKnowledgeClient { calls++; OnlineKnowledgeReply.Explanation("https://example.invalid/quelle") }
        assertEquals(OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.INVALID), askOnlineKnowledge(invalid, topic, true))
        val limited = OnlineKnowledgeClient { calls++; OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.LIMITED) }
        assertEquals(OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.LIMITED), askOnlineKnowledge(limited, topic, true))
        val broken = OnlineKnowledgeClient { calls++; throw java.io.IOException("synthetic") }
        assertEquals(OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.UNAVAILABLE), askOnlineKnowledge(broken, topic, true))
        assertEquals(4, calls)
        assertNull(safeOnlineKnowledgeText("x".repeat(1801)))
        assertNull(safeOnlineKnowledgeText("\u202eText"))
        assertNull(safeOnlineKnowledgeText("<script>"))
    }
}
