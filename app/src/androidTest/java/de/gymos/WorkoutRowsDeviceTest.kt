package de.gymos

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkoutRowsDeviceTest {
    @get:Rule val compose = createComposeRule()
    @Test fun compactRowReadableAndEditableAt200Percent() {
        val row = WorkoutSet("move", 0, 62.5, 12, kind = SUPER, confirmed = true)
        var clicked = false
        var light by mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                GymTheme(light) {
                    Box(Modifier.width(280.dp)) {
                        WorkoutSetRow(1, row, false, compact = true) { clicked = true }
                    }
                }
            }
        }
        for (isLight in listOf(false, true)) {
            compose.runOnIdle { light = isLight }
            compose.onNodeWithContentDescription(workoutSetAccessibility(1, row))
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Bestätigt"))
                .performClick()
            compose.runOnIdle { assertTrue(clicked) }
        }
    }
}
