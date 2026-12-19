package ru.dram.tabel.nativeapp.security

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import org.junit.Rule
import org.junit.Test
import ru.dram.tabel.nativeapp.MainActivity

class LockScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun click(label: String) {
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(label).performScrollTo().performClick()
    }

    private fun enter(index: Int) {
        compose.onAllNodes(hasSetTextAction())[index].performTextInput("test-only")
    }

    @Test
    fun cancelAndUnlockWithPassword() {
        compose.waitUntil(timeoutMillis = 20_000) {
            compose.onAllNodes(hasContentDescription("Действия")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Действия").performClick()
        click("Пример и тема")
        click("Открыть рейтинг")
        click("Закрыть")
        click("Защитить папку")
        enter(0)
        enter(1)
        click("Установить пароль")
        click("Код сохранён")
        click("Открыть рейтинг")
        click("Отмена")
        compose.onNodeWithText("Пример рейтинга").assertDoesNotExist()
        click("Открыть рейтинг")
        enter(0)
        click("Открыть")
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(hasText("Закрыть")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        click("Открыть рейтинг")
        compose.onNodeWithText("Пример рейтинга").assertDoesNotExist()
        click("Отмена")
        click("Снять пароль папки")
        enter(0)
        compose.onAllNodes(hasText("Снять пароль"))[1].performScrollTo().performClick()
        click("Открыть рейтинг")
        click("Закрыть")
    }
}
