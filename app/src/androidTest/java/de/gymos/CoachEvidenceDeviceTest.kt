package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CoachEvidenceDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun verifiedLinksOpenOnlyOnExplicitTap() {
        val opened = AtomicReference<String?>(null)
        var bright by mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                GymTheme(bright) {
                    Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                        CoachEvidenceList(listOf("FIT-RIR-2024", "invented")) { opened.set(it) }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertNull(opened.get())
        compose.onAllNodesWithText("Originalquelle öffnen").assertCountEquals(1)
        for (light in listOf(false, true)) {
            compose.runOnIdle { bright = light; opened.set(null) }
            val button = compose.onNodeWithText("Originalquelle öffnen")
            button.performScrollTo().assertIsDisplayed()
            assertNull(opened.get())
            button.performClick()
            compose.runOnIdle { assertEquals("https://pubmed.ncbi.nlm.nih.gov/38563729/", opened.get()) }
        }
    }
}
