package ru.dram.tabel.nativeapp

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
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
            compose.onAllNodes(hasContentDescription("Действия")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Действия").performClick()
        compose.onNodeWithText("Пример и тема").performScrollTo().performClick()
    }

    @Test
    fun chooseThemesAndRecreateActivity() {
        compose.onNodeWithText("Учебная таблица").assertIsDisplayed()
        for (label in listOf("Тёмная", "Светлая", "Как на телефоне")) {
            val option = compose.onNodeWithText(label)
            option.performScrollTo().performClick()
            awaitChoice(label)
            compose.activityRule.scenario.recreate()
            awaitChoice(label)
        }
    }

    @Test
    fun tryRankingAndReset() {
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodes(hasText("Открыть рейтинг")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Открыть рейтинг").performScrollTo().performClick()
        awaitSaved()
        compose.onNodeWithContentDescription("Добавить 5, сейчас 0").performScrollTo().performClick()
        compose.onNodeWithText("Оценок 1 · Баллы 10").assertExists()
        compose.onNodeWithContentDescription("Добавить Пропуск, сейчас 0").performScrollTo().performClick()
        compose.onNodeWithText("Оценок 1 · Баллы 8").assertExists()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("Оценок 1 · Баллы 8").assertExists()
        compose.onNodeWithText("Сбросить").performScrollTo().performClick()
        compose.onNodeWithText("Оценок 0 · Баллы 0").assertExists()
        awaitSaved()
        compose.onNodeWithText("Закрыть").performScrollTo().performClick()
        compose.onNodeWithText("Учебная таблица").assertExists()
    }

    private fun awaitSaved() {
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.onAllNodes(hasText("Сохранено на телефоне")).fetchSemanticsNodes().isNotEmpty()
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
