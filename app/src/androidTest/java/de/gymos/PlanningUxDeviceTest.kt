package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlanningUxDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sevenDaysAndDisclosureRemainReachableAtLargeFont() {
        var light by mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            var expanded by remember { mutableStateOf(false) }
            var days by remember { mutableIntStateOf(0) }
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                GymTheme(light) {
                    Column(Modifier.width(280.dp).verticalScroll(rememberScrollState())) {
                        TrainingDisclosure("Weitere Trainings", "Zwei Tage", expanded) { expanded = it }
                        if (expanded) OnboardingWeekdays(days) { days = it }
                    }
                }
            }
        }
        compose.onNodeWithText("Weitere Trainings")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Geschlossen"))
            .performClick()
        compose.onNodeWithText("Weitere Trainings")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Geöffnet"))
        for (isLight in listOf(false, true)) {
            compose.runOnIdle { light = isLight }
            onboardingWeekdayNames.forEach {
                compose.onNodeWithContentDescription(it).performScrollTo().assertIsDisplayed()
            }
        }
        compose.onNodeWithContentDescription("Montag").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Sonntag").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Montag").performScrollTo().assertIsSelected()
        compose.onNodeWithText("Weitere Trainings").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Sonntag").assertDoesNotExist()
    }
}
