package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrewNavigationDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun allFiveTabsRemainReachableAndProtectRecoveryAtLargeFont() {
        var selected by mutableStateOf(GymTab.TODAY)
        var canLeave by mutableStateOf(true)
        var bright by mutableStateOf(false)
        var configured by mutableStateOf(true)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                GymTheme(bright) {
                    Box(Modifier.width(320.dp)) {
                        GymBottomTabs(GymTab.available(configured), selected, canLeave) { selected = it }
                    }
                }
            }
        }
        for (light in listOf(false, true)) {
            compose.runOnIdle { bright = light; canLeave = true }
            for (tab in GymTab.available(true)) {
                compose.onNodeWithText(tab.label).assertIsDisplayed().performClick()
                compose.runOnIdle { assertEquals(tab, selected) }
            }
            compose.onNodeWithText("CREW").performClick()
            compose.runOnIdle { canLeave = false }
            compose.onNodeWithText("Training").assertIsNotEnabled()
            compose.onNodeWithText("Fortschritt").assertIsNotEnabled()
            compose.onNodeWithText("CREW").assertIsDisplayed()
        }
        compose.runOnIdle { canLeave = true; configured = false; selected = GymTab.TODAY }
        compose.onNodeWithText("CREW").assertDoesNotExist()
        for (tab in GymTab.available(false)) compose.onNodeWithText(tab.label).assertIsDisplayed()
    }
}
