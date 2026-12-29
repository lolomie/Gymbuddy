package de.gymos

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImpulseCarouselDeviceTest {
    @get:Rule val compose = createComposeRule()
    @Test fun swipesAndAccessibleButtonsMoveInBothDirections() {
        val pages = listOf(ImpulsePage("Erster Impuls", "Fokus.", null),
            ImpulsePage("Zweiter Impuls", "Geduld.", null))
        compose.setContent {
            var index by remember { mutableIntStateOf(0) }
            GymTheme(false) { ImpulsePager(pages, index, { index = it }) }
        }
        compose.onNodeWithText("Erster Impuls").assertIsDisplayed()
        compose.onNodeWithContentDescription("Nächster Impuls").performClick()
        compose.onNodeWithText("Zweiter Impuls").assertIsDisplayed()
        compose.onNodeWithContentDescription("Vorheriger Impuls").performClick()
        compose.onNodeWithText("Erster Impuls").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Zweiter Impuls").assertIsDisplayed()
        compose.onNodeWithText("Zweiter Impuls").performTouchInput { swipeRight() }
        compose.onNodeWithText("Erster Impuls").assertIsDisplayed()
    }
}
