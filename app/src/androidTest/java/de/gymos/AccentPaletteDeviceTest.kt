package de.gymos

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccentPaletteDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun allPalettesReachableAndApplyRequiresExplicitPreview() {
        var current by mutableStateOf("lime")
        var allowed by mutableStateOf(false)
        val applies = mutableListOf<String>()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                GymTheme(false, current) {
                    Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                        AccentPalettePicker(current, allowed) { id -> applies += id; current = id }
                    }
                }
            }
        }
        accentPalettes.forEach { p -> compose.onNodeWithText(p.label).performScrollTo().assertIsDisplayed() }
        compose.onNodeWithText("Pink").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Helle Vorschau").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Akzent übernehmen").performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { assertTrue(applies.isEmpty()); assertEquals("lime", current); allowed = true }
        compose.onNodeWithText("Blau").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("Akzent übernehmen").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf("blue"), applies); assertEquals("blue", current) }
        compose.onNodeWithText("Akzent übernehmen").performScrollTo().assertIsNotEnabled()
    }

    @Test fun alternateHeroTextRemainsReadableInDarkAndLightAtLargeFont() {
        val sentence = "Beim Bankdrücken fehlt dir im letzten Satz noch eine Wiederholung bis zu deinem Etappenziel."
        var light by mutableStateOf(false)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                GymTheme(light, "pink") {
                    Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                        CoachFace("Deine Etappe.", sentence)
                    }
                }
            }
        }
        for (isLight in listOf(false, true)) {
            compose.runOnIdle { light = isLight }
            compose.onNodeWithText(sentence).performScrollTo().assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { get ->
                    val layouts = mutableListOf<TextLayoutResult>()
                    assertTrue(get(layouts))
                    val layout = layouts.single()
                    assertFalse(layout.hasVisualOverflow)
                    assertEquals(sentence.length, layout.getLineEnd(layout.lineCount - 1))
                    assertEquals(accentPalette("pink").softOnBrightColor, layout.layoutInput.style.color)
                }
        }
    }
}
