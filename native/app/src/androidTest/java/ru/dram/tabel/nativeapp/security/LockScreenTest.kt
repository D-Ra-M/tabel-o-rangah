package ru.dram.tabel.nativeapp.security

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import org.junit.Rule
import org.junit.Test
import ru.dram.tabel.nativeapp.MainActivity

class LockScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val name = "Lock ${System.nanoTime()}"
    private val menu = hasContentDescription("Действия $name")
    private val folder = hasText(name) and hasClickAction()
    private val inside = hasContentDescription("На главную")

    private fun await(node: SemanticsMatcher, present: Boolean = true) {
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(node).fetchSemanticsNodes().isNotEmpty() == present
        }
    }

    private fun tap(node: SemanticsMatcher) {
        await(node)
        compose.onNode(node).performClick()
    }

    private fun click(label: String) = tap(hasText(label) and hasClickAction())

    private fun enter(text: String, index: Int = 0) {
        await(hasSetTextAction())
        compose.onAllNodes(hasSetTextAction())[index].performTextInput(text)
    }

    private fun expectLocked() {
        tap(folder)
        await(hasText("Открыть") and hasClickAction())
        compose.onNode(inside).assertDoesNotExist()
    }

    @Test
    fun lockedFolderNeedsPasswordAgainAfterBackground() {
        tap(hasContentDescription("Создать папку"))
        enter(name)
        click("Сохранить")
        tap(menu)
        click("Установить пароль")
        enter("test-only")
        enter("test-only", 1)
        click("Установить пароль")
        click("Код сохранён")

        expectLocked()
        click("Отмена")
        compose.onNode(inside).assertDoesNotExist()

        expectLocked()
        enter("incorrect")
        click("Открыть")
        await(hasText("Неверный пароль, PIN или ключ"))
        compose.onNode(inside).assertDoesNotExist()
        enter("test-only")
        click("Открыть")
        await(inside)

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        await(inside, present = false)
        expectLocked()
        click("Отмена")

        tap(menu)
        click("Пароль")
        click("Снять пароль")
        enter("test-only")
        click("Снять пароль")
        await(hasSetTextAction(), present = false)
        tap(folder)
        await(inside)
    }
}
