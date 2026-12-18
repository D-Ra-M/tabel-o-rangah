package ru.dram.tabel.nativeapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test

class HomeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun chooseThemesAndRecreateActivity() {
        compose.onNodeWithText("Таблиц пока нет").assertIsDisplayed()
        for (label in listOf("Тёмная", "Светлая", "Как на телефоне")) {
            val option = compose.onNodeWithText(label)
            option.performScrollTo().performClick()
            awaitChoice(label)
            compose.activityRule.scenario.recreate()
            awaitChoice(label)
        }
    }

    private fun awaitChoice(label: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            try {
                compose.onNodeWithText(label).assertIsSelected()
                true
            } catch (_: AssertionError) {
                false
            }
        }
    }
}
