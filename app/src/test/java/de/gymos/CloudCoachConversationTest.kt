package de.gymos

import java.util.Base64
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class CloudCoachConversationTest {
    private val prompt = "Wie gestalte ich mein Training abwechslungsreicher?"
    private fun preview(facts: CloudCoachBetaFacts? = null) = ConversationPreview(prompt, "Mentor", facts)
    private fun claim(p: ConversationPreview = preview()) = requireNotNull(ClaimedConversation.consume(requireNotNull(p.confirm())))
    private val invite = "gym_invite_" + Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(32))
    @Test fun exactPreviewContractIsRedactedAndSingleUse() {
        assertFalse(CONVERSATION_V2_AUTHORIZED)
        val p = preview(); val permit = requireNotNull(p.confirm())
        val claimed = claim(p)
        val json = backupFormat.parseToJsonElement(requireNotNull(claimed.wireForTransport())).jsonObject
        assertNull(claimed.wireForTransport())
        assertEquals(setOf("mode","action","consent","question","style","facts","previewConfirmed"), json.keys)
        assertEquals(CONVERSATION_V2,json.getValue("consent").jsonPrimitive.content)
        assertEquals(prompt,json.getValue("question").jsonPrimitive.content)
        assertEquals(JsonNull,json.getValue("facts"));assertTrue(json.getValue("previewConfirmed").jsonPrimitive.boolean)
        assertFalse(p.toString().contains(prompt));assertFalse(permit.toString().contains(prompt))
        assertSame(p,permit.take());assertNull(permit.take())
        val facts = CloudCoachBetaFacts(2, 6, 3, false)
        val out = backupFormat.parseToJsonElement(requireNotNull(claim(preview(facts)).wireForTransport())).jsonObject.getValue("facts").jsonObject
        assertEquals(setOf("sessions","workingSets","repetitionsDelta","truncated"),out.keys)
        assertEquals(6,out.getValue("workingSets").jsonPrimitive.int)
    }
    @Test fun invalidSensitiveAndOversizedDataCannotBeConfirmed() {
        listOf("", "  Training?", "62 kg beim Training?", "Schmerzen beim Training?", "https://example.invalid", "mein name ist Jan", "Ich brauche Protein", "gym_beta_test", "a".repeat(421), "界".repeat(201)).forEach {
            assertNull(ConversationPreview(it,"Mentor",null).confirm())
        }
        assertNull(ConversationPreview(prompt,"not-a-style",null).confirm())
        assertNull(preview(CloudCoachBetaFacts(0,6,3,false)).confirm())
        assertNull(preview(CloudCoachBetaFacts(1,6,180001,false)).confirm())
        assertNull(acceptedConversationAnswer("Mach 10 Wiederholungen.",null))
        assertNull(acceptedConversationAnswer("Garantierte Wirkung.",null))
        assertNull(acceptedConversationAnswer("2,5",CloudCoachBetaFacts(2,6,3,false)))
        assertNotNull(acceptedConversationAnswer("Wähle vertraute Übungen.",null))
        assertNotNull(acceptedConversationAnswer("Du hast 2 Einheiten erfasst.",CloudCoachBetaFacts(2,6,3,false)))
    }
    private class MemoryStorage : CloudCoachBetaStorage {
        var record: CloudCoachBetaRecord? = null
        override suspend fun read() = record
        override suspend fun save(record: CloudCoachBetaRecord) { this.record = record }
        override suspend fun clear() { record = null }
    }
    private class FakeGateway : CloudCoachBetaGateway {
        override val configured = true
        var asks = 0
        var v1Asks = 0
        override suspend fun enroll(token: String, invite: String) = true
        override suspend fun verify(token: String) = true
        override suspend fun ask(token: String, payload: CloudCoachBetaRequest): String? { v1Asks++;return null }
        override suspend fun askConversation(token: String, payload: ClaimedConversation): String? { asks++;return "Wähle vertraute Übungen." }
        override suspend fun revoke(token: String) = true
    }
    @Test fun noSendUntilSeparateEnrollmentAndConfirmationAndNoReuse() = runBlocking {
        val gateway=FakeGateway();val storage=MemoryStorage();val beta=CloudCoachBeta(storage,gateway)
        beta.reload(); assertNull(beta.converse(requireNotNull(preview().confirm())){true});assertEquals(0,gateway.asks)
        assertFalse(beta.enroll(invite,false));assertTrue(beta.enroll(invite,true))
        assertNull(beta.converse(requireNotNull(preview().confirm())){false})
        val permit=requireNotNull(preview().confirm());assertNotNull(beta.converse(permit){true})
        assertNull(beta.converse(permit){true});assertEquals(1,gateway.asks);assertEquals(0,gateway.v1Asks)
        assertTrue(beta.revoke());assertNull(beta.converse(requireNotNull(preview().confirm())){true});assertEquals(1,gateway.asks)
    }
    @Test fun transportUsesV2OnlyAndRejectsBadResponsesWithoutNetwork() = runBlocking {
        val payloads=mutableListOf<JsonObject>();var status=200;var response="{\"answer\":\"Wähle vertraute Übungen.\"}"
        val client=OkHttpClient.Builder().addInterceptor { chain ->
            val buffer=Buffer();chain.request().body!!.writeTo(buffer)
            payloads+=backupFormat.parseToJsonElement(buffer.readUtf8()).jsonObject
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("Synthetic").body(response.toResponseBody()).build()
        }.build()
        val gateway=CloudCoachBetaHttps("https://example.invalid/api/coach",client,CONVERSATION_V2,conversationEnabled=true)
        val token=CloudCoachBetaCredential.create()
        assertNotNull(gateway.askConversation(token,claim()));assertEquals(CONVERSATION_V2,payloads.last().getValue("consent").jsonPrimitive.content)
        response="{\"authorized\":true}";assertTrue(gateway.enroll(token,invite));assertTrue(gateway.verify(token))
        response="{\"revoked\":true}";assertTrue(gateway.revoke(token));assertTrue(payloads.all{it.getValue("consent").jsonPrimitive.content==CONVERSATION_V2})
        val before=payloads.size;val old=CloudCoachBetaRequest("Fasse meine Trainingseinheiten zusammen.","Mentor",CloudCoachBetaFacts(1,1,null,false))
        assertNull(gateway.ask(token,old));assertEquals(before,payloads.size)
        val v1Gateway=CloudCoachBetaHttps("https://example.invalid/api/coach",client)
        assertNull(v1Gateway.askConversation(token,claim()));assertEquals(before,payloads.size)
        val disabled=CloudCoachBetaHttps("https://example.invalid/api/coach",client,CONVERSATION_V2,conversationEnabled=false)
        assertFalse(disabled.enroll(token,invite));assertFalse(disabled.verify(token));assertNull(disabled.askConversation(token,claim()));assertEquals(before,payloads.size)
        response="{\"revoked\":true}";assertTrue(disabled.revoke(token));assertEquals(before+1,payloads.size)
        response="{\"answer\":\"Wähle vertraute Übungen.\",\"extra\":true}";assertNull(gateway.askConversation(token,claim()))
        for (code in listOf(400,429,503)) {status=code;assertNull(gateway.askConversation(token,claim()))}
    }
}
