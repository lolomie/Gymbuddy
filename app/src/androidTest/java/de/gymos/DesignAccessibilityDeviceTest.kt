package de.gymos

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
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
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DesignAccessibilityDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun largeFontWeekAndWrappedChoicesExposeReadableStatus() {
        val stats = Analysis(Snapshot(), LocalDate.of(2026, 12, 29), ZoneId.of("Europe/Berlin"))
        compose.setContent {
            var selected by remember { mutableStateOf("Ziel") }
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                GymTheme(light = true) {
                    Column(Modifier.width(280.dp).verticalScroll(rememberScrollState())) {
                        Heading("Woche")
                        WeekStrip(stats)
                        WrappedChoices(listOf("Status", "Karte", "Rekord", "Ziel", "Mission", "Plan", "Termin"), selected) {
                            selected = it
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Woche").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        compose.onNodeWithContentDescription("Dienstag, 29. Dezember")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Heute, Kein Training geplant"))
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithContentDescription("Sonntag, 3. Januar").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Ziel").assertIsSelected()
        compose.onNodeWithText("Termin").performScrollTo().assertIsDisplayed().performClick()
        compose.onNodeWithText("Termin").assertIsSelected()
        compose.onNodeWithText("Ziel").assertIsNotSelected()
    }
}
