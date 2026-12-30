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
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DeviceCoachDiagnosticDeviceTest {
    @get:Rule val compose=createComposeRule()
    @Test fun statusRequiresExplicitTapAndShowsOnlyTypedMetadataAtLargeFont() {
        val diagnostic=checkNotNull(DeviceWorkerDiagnostic.parse("OUTPUT|NONE|LT5S|LT15S|LT15S|GE30S|1|0")).display() + "\nAusgabefilter: ${checkNotNull(parseDeviceOutputRejection("NUMERIC_OR_CONTROL")).name}."
        val calls=AtomicInteger()
        compose.setContent {
            var status by remember { mutableStateOf<String?>(null) }
            val density=LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density,2f)) {
                GymTheme(false) {
                    Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                        DeviceCoachDiagnosticStatus(false,status) { calls.incrementAndGet(); status=diagnostic }
                    }
                }
            }
        }
        compose.onNodeWithText("Technischen Status anzeigen").performScrollTo().assertIsDisplayed()
        assertEquals(0,calls.get())
        compose.onNodeWithText("Technischen Status anzeigen").performClick()
        compose.onNodeWithText(diagnostic).performScrollTo().assertExists()
        compose.onNodeWithText("Technischen Status aktualisieren").performScrollTo().assertIsDisplayed()
        assertEquals(1,calls.get())
        compose.onNodeWithText("Nur lokal sichtbar. Keine Fragen, Trainingsdaten oder Protokollinhalte werden übertragen.").performScrollTo().assertExists()
    }
}
