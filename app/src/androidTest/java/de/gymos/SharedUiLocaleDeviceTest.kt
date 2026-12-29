package de.gymos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedUiLocaleDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun sharedTabsUseExplicitPilotOnlyAndKeepRoutesAtLargeFont() {
        var requested by mutableStateOf<String?>(null)
        var selected by mutableStateOf(GymTab.TODAY)
        var light by mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, 2f),
                LocalGymLocalePilot provides requested,
            ) {
                GymTheme(light = light) {
                    Box(Modifier.width(320.dp)) {
                        GymBottomTabs(GymTab.available(true), selected, true) { selected = it }
                    }
                }
            }
        }
        compose.onNodeWithText("Heute").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Fortschritt").assertIsDisplayed()
        compose.runOnIdle { requested = "en" }
        val today = if (BuildConfig.LOCALE_PILOT) "Today" else "Heute"
        val progress = if (BuildConfig.LOCALE_PILOT) "Progress" else "Fortschritt"
        for (bright in listOf(false, true)) {
            compose.runOnIdle { light = bright; selected = GymTab.TODAY }
            compose.onNodeWithText(today).assertIsDisplayed().assertIsSelected()
            compose.onNodeWithText(progress).assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(GymTab.PROGRESS, selected) }
            compose.onNodeWithText("CREW").assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(GymTab.CREW, selected) }
        }
        compose.runOnIdle { requested = "ar"; selected = GymTab.TODAY }
        compose.onNodeWithText("Heute").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Today").assertDoesNotExist()
    }

    @Test fun sharedCancelAndStickyCloseStayReachableInBothModes() {
        var requested by mutableStateOf<String?>(null)
        var drawer by mutableStateOf(false)
        var sheet by mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, 2f),
                LocalGymLocalePilot provides requested,
            ) {
                GymTheme(light = false) {
                    Column(Modifier.width(320.dp)) {
                        Confirm("Test action", "Synthetic test") { error("cancel must not confirm") }
                        Action("Drawer fixture") { drawer = true }
                        Action("Sheet fixture") { sheet = true }
                    }
                    if (drawer) Drawer("Fixture", { drawer = false }) {
                        repeat(12) { Text("Fixture row ${it + 1}") }
                    }
                    if (sheet) Sheet("Fixture", { sheet = false }) { Text("Synthetic test") }
                }
            }
        }
        for (tag in listOf(null, "en")) {
            compose.runOnIdle { requested = tag }
            val translated = BuildConfig.LOCALE_PILOT && tag == "en"
            val cancel = if (translated) "Cancel" else "Abbrechen"
            val close = if (translated) "Close" else "Schließen"
            val back = if (translated) "Back" else "Zurück"
            compose.onNodeWithText("Test action").assertIsDisplayed().performClick()
            compose.onNodeWithText(cancel).performScrollTo().assertIsDisplayed().performClick()
            compose.onNodeWithText("Drawer fixture").performClick()
            compose.onNodeWithContentDescription(close).assertIsDisplayed()
            compose.onNodeWithText("Fixture row 12").performScrollTo().assertIsDisplayed()
            compose.onNodeWithContentDescription(close).assertIsDisplayed().performClick()
            compose.onNodeWithText("Sheet fixture").performClick()
            compose.onNodeWithContentDescription(back).assertIsDisplayed().performClick()
        }
    }
}
