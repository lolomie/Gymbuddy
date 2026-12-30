package de.gymos

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class PlanGeneratorTest {
    private fun prefs(days:Set<Int> = setOf(1,3,5), minutes:Int=45, gear:Set<GeneratedGear> = setOf(GeneratedGear.MACHINE, GeneratedGear.DUMBBELL, GeneratedGear.BODYWEIGHT), exp:GeneratedExperience=GeneratedExperience.BEGINNER) =
        PlanPreferences(GeneratedGoal.MUSCLE, exp, days, minutes, gear)

    @Test fun validPlanUsesActualGearAndFitsTime() {
        val p=prefs()
        val ready=generatePlan(p) as GeneratedPlan.Ready
        assertEquals(p.weekdays.sorted(),ready.file.days.map{it.weekday})
        assertEquals(ready.file,parsePlan(transferJson.encodeToString(ready.file)))
        assertEquals(false,ready.draft.plan.enabled)
        assertTrue(ready.estimatedMinutes.all{it<=p.minutes})
        for (day in ready.file.days) {
            assertTrue(day.exercises.size>=4)
            assertEquals(day.exercises.size,day.exercises.map{it.id}.distinct().size)
            day.exercises.forEach { m -> assertTrue(m.goal.valid()); assertTrue(m.goal.count<=2); assertTrue(p.gear.any{it.wire==m.gear}); assertEquals(1,m.matches(catalog).size) }
        }
        val second=generatePlan(p) as GeneratedPlan.Ready
        assertNotEquals(ready.draft.plan.id,second.draft.plan.id)
        assertTrue(ready.draft.days.map{it.day.id}.intersect(second.draft.days.map{it.day.id}.toSet()).isEmpty())
    }

    @Test fun splitKeepsDaysAndLabels() {
        val one=generatePlan(prefs(setOf(7))) as GeneratedPlan.Ready
        assertEquals("Ganzkörper",one.file.days.single().name)
        val two=generatePlan(prefs(setOf(2,5))) as GeneratedPlan.Ready
        assertEquals(2,two.file.days.size)
        val four=generatePlan(prefs(setOf(1,2,4,5))) as GeneratedPlan.Ready
        assertEquals(listOf("Oberkörper","Unterkörper","Oberkörper","Unterkörper"),four.file.days.map{it.name})
    }

    @Test fun rejectsImpossibleSelectionsAndUnsafeAssumptions() {
        val bad=listOf(prefs(emptySet()),prefs(setOf(0)),prefs(setOf(1,2,3)),prefs(setOf(1,7)),prefs(minutes=10),prefs(minutes=15,exp=GeneratedExperience.INTERMEDIATE),prefs(gear=emptySet()),prefs(gear=setOf(GeneratedGear.BODYWEIGHT)),prefs(gear=setOf(GeneratedGear.CABLE)))
        bad.forEach { assertTrue(it.toString(),generatePlan(it) is GeneratedPlan.Unavailable) }
        val novice=prefs(gear=setOf(GeneratedGear.BODYWEIGHT)).copy(pullupBar=true)
        assertTrue(generatePlan(novice) is GeneratedPlan.Unavailable)
        val bodyweight=prefs(gear=setOf(GeneratedGear.BODYWEIGHT),exp=GeneratedExperience.INTERMEDIATE).copy(pullupBar=true)
        assertTrue(generatePlan(bodyweight) is GeneratedPlan.Ready)
        assertTrue(generatePlan(prefs(),emptyList()) is GeneratedPlan.Unavailable)
    }

    @Test fun unavailableHasStableReasonCode() {
        assertEquals(GeneratedPlanError.DAYS,(generatePlan(prefs(emptySet())) as GeneratedPlan.Unavailable).code)
        assertEquals(GeneratedPlanError.MINUTES,(generatePlan(prefs(minutes=10)) as GeneratedPlan.Unavailable).code)
        assertEquals(GeneratedPlanError.GEAR,(generatePlan(prefs(gear=emptySet())) as GeneratedPlan.Unavailable).code)
        assertEquals(GeneratedPlanError.REST,(generatePlan(prefs(setOf(1,2))) as GeneratedPlan.Unavailable).code)
        val missing = generatePlan(prefs(),emptyList()) as GeneratedPlan.Unavailable
        assertEquals(GeneratedPlanError.MISSING_ROLE,missing.code); assertEquals(PlanRole.KNEE,missing.missingRole)
        assertEquals(GeneratedPlanError.TIME,(generatePlan(prefs(minutes=15,exp=GeneratedExperience.INTERMEDIATE)) as GeneratedPlan.Unavailable).code)
    }

    @Test fun rejectsChangedOrAmbiguousCatalogAndDoesNotMutateSource() {
        val onlyMachine=prefs(gear=setOf(GeneratedGear.MACHINE))
        val source=catalog.toList()
        val changed=source.map{if(it.id in setOf("base-0-6")) it.copy(name="Falsche Variante") else it}
        assertTrue(generatePlan(onlyMachine,changed) is GeneratedPlan.Unavailable)
        val duplicate=source+source.first{it.id=="base-0-6"}
        assertTrue(generatePlan(onlyMachine,duplicate) is GeneratedPlan.Unavailable)
        assertEquals(source,catalog)
    }
}
