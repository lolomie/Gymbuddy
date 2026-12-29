package de.gymos

import java.time.LocalDate
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class CardioTest {
    private val today = LocalDate.of(2026,1,7)
    private val entry = CardioSession(today.minusDays(1).toEpochDay(),"walk",23,1800,4,"Synthetic note",id="test-cardio")
    @Test fun validatesRetrospectiveAndOptionalFields() {
        assertTrue(entry.valid(today));assertTrue(entry.copy(day=today.toEpochDay(),distanceMeters=null,intensity=null,note="").valid(today))
        val invalid=listOf(entry.copy(day=today.plusDays(1).toEpochDay()),entry.copy(day=-1),entry.copy(minutes=0),entry.copy(minutes=1441),entry.copy(modality="unknown"),entry.copy(distanceMeters=0),entry.copy(distanceMeters=1_000_001),entry.copy(modality="stairs"),entry.copy(intensity=0),entry.copy(intensity=11),entry.copy(note="x".repeat(501)),entry.copy(note="bad\u0000"),entry.copy(id=""))
        invalid.forEach { assertFalse(it.toString(),it.valid(today)) }
        assertTrue(entry.copy(modality="stairs",distanceMeters=null).valid(today))
        assertTrue(entry.copy(modality="row", distanceMeters=null).valid(today))
    }
    @Test fun backupRoundtripAndOldCompatibility() {
        val old=V42Test().snap; val oldJson=old.backup();assertFalse(backupFormat.parseToJsonElement(oldJson).jsonObject.containsKey("cardio"));assertTrue(decodeBackup(oldJson).cardio.isEmpty())
        val changed=old.copy(cardio=listOf(entry));val restored=decodeBackup(changed.backup())
        assertEquals(changed.cardio,restored.cardio);assertEquals(changed.sets,restored.sets);assertEquals(changed.sessions,restored.sessions)
        assertTrue(runCatching{decodeBackup(changed.copy(cardio=listOf(entry,entry)).backup())}.isFailure)
        val tree=backupFormat.parseToJsonElement(changed.backup()).jsonObject;val bad=JsonObject(tree + ("cardio" to JsonArray(listOf(JsonObject(tree.getValue("cardio").jsonArray.single().jsonObject-"id")))))
        assertTrue(runCatching{decodeBackup(bad.toString())}.isFailure)
        val explicitEmpty=JsonObject(backupFormat.parseToJsonElement(oldJson).jsonObject + ("cardio" to JsonArray(emptyList())))
        assertTrue(decodeBackup(explicitEmpty.toString()).cardio.isEmpty())
    }
    @Test fun cardioDoesNotBecomeStrengthAndSeparateCsvIsSafe() {
        val f=V42Test();val old=f.snap;val changed=old.copy(cardio=listOf(entry.copy(note="=1+1")));val a=f.analysis(old);val b=f.analysis(changed)
        assertEquals(a.count,b.count);assertEquals(a.volume(a.week),b.volume(b.week),0.0);assertEquals(a.records,b.records);assertEquals(old.csv(),changed.csv())
        assertTrue(changed.cardioCsv().contains("\"'=1+1\""));assertTrue(changed.cardioCsv().contains("\"1800\""))
        assertFalse(changed.csv().contains("test-cardio"))
        assertTrue(changed.copy(cardio=listOf(entry.copy(distanceMeters=null))).cardioCsv().contains("\"\""))
    }
}
