package ru.dram.tabel.nativeapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class HomeTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Before
    fun openMenu() {
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodes(hasContentDescription("Меню")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Меню").performClick()
        compose.onNodeWithContentDescription("Настройки").assertIsDisplayed().performClick()
    }

    @Test
    fun chooseThemesAndRecreateActivity() {
        compose.onNodeWithText("Настройки").assertIsDisplayed()
        for (label in listOf("Тёмная", "Светлая", "Как на телефоне")) {
            val option = compose.onNodeWithText(label)
            option.performScrollTo().performClick()
            awaitChoice(label)
            compose.activityRule.scenario.recreate()
            awaitChoice(label)
        }
    }

    @Test
    fun archiveActionsAreInSettings() {
        compose.onNodeWithText("Учебная таблица").assertDoesNotExist()
        compose.onNodeWithText("Восстановить из архива").assertExists()
        compose.onNodeWithText("Сохранить архив").performScrollTo().performClick()
        compose.onNodeWithText("Табель").assertIsDisplayed()
        compose.onNodeWithText("С паролем").assertExists()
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
