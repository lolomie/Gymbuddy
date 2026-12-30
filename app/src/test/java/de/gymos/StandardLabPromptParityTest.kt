package de.gymos

import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test

/** Only validates synthetic prompt bytes of the exact old v25 candidate. No model or raw logs. */
class StandardLabPromptParityTest {
    @Test fun standardLabPromptParity() {
        val f=V42Test()
        fun sha(s:String)=MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
        fun prove(p:String, base:String, suffixed:String) {
            assertEquals(base,sha(p))
            assertEquals(suffixed,sha(p+"\n/no_think"))
        }
        for((q,h,s) in listOf(
            Triple("Was bedeutet RIR?","063cf3867cac70f4e7d06a4cfd037714363d3c47d54a70a74367f4644cdf2b3b","45cf84a4fe6e6f4836a265140b5f73311c92649973ac2a0b492a08957c56902e"),
            Triple("Was ist Hypertrophie?","b48eec04007aba7d76855aabdf8bd2ce09a1607ddce136b4f72cc653c8ad7691","9986b6dd98172240d7e9860cb285f506ae860d3bc9b23738852851b0f37b1e66")
        )){
            val question=Question(q)
            prove(checkNotNull(LocalCoach.ask(f.analysis(),question).deviceCoachPrompt(f.snap,question)),h,s)
        }
        // Historical diagnostic for the former personal-supplement path only.
        // This is synthetic and will not represent the new production safety policy.
        val older=Effort(f.sessions[1],f.ex.id,f.sets.takeLast(3).map{it.copy(reps=10)})
        val newer=Effort(f.sessions[0],f.ex.id,f.sets.take(3).map{it.copy(reps=9)})
        val negative=Answer("Abgeleitet","synthetic",Question("synthetic","Vergleich",f.ex.id,"Woche"),listOf(older,newer),repetitionsDelta=-3)
        prove(checkNotNull(negative.deviceCoachPrompt(f.options(Options(style="Mentor")))),
            "b8c06ed0e4af69879c8335e7a6c1bab9186c141795c3c035ec18030225132eed",
            "6b9b8b11e85637ac20d11c236d1c244719a78dd6638ebd0586cd2c37dc70b1f1")
    }
}
