package ru.dram.tabel.nativeapp.security

import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import ru.dram.tabel.nativeapp.MainActivity

class LockScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val name = "T${System.nanoTime() % 10_000}"
    private val menu = hasContentDescription("Действия $name")
    private val folder = hasText(name) and hasClickAction()
    private val secret = hasSetTextAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)
    private val inside = hasContentDescription("На главную")

    // The closed drawer stays in the tree with its own search field and folder list.
    private fun visible(node: SemanticsMatcher): List<SemanticsNodeInteraction> {
        val all = compose.onAllNodes(node)
        return List(all.fetchSemanticsNodes().size) { all[it] }.filter { it.isDisplayed() }
    }

    private fun await(node: SemanticsMatcher, present: Boolean = true) {
        try {
            compose.waitUntil(timeoutMillis = 30_000) { visible(node).isNotEmpty() == present }
        } catch (error: ComposeTimeoutException) {
            val shown = visible(hasClickAction()).map { item ->
                val config = item.fetchSemanticsNode().config
                listOf(SemanticsProperties.Text, SemanticsProperties.ContentDescription, SemanticsProperties.Disabled)
                    .mapNotNull { config.getOrNull(it) }
            }
            throw AssertionError("${node.description}, present=$present. Screen: $shown", error)
        }
    }

    // Buttons stay disabled while the catalog is loading.
    private fun tap(node: SemanticsMatcher) {
        await(node and isEnabled())
        visible(node and isEnabled()).first().performClick()
    }

    private fun click(label: String) = tap(hasText(label) and hasClickAction())

    // On a small screen the keyboard covers part of the form, so wait for presence and scroll.
    private fun exists(node: SemanticsMatcher, count: Int = 1) {
        compose.waitUntil(timeoutMillis = 30_000) {
            compose.onAllNodes(node).fetchSemanticsNodes().size >= count
        }
    }

    private fun password(text: String, index: Int = 0) {
        exists(secret, index + 1)
        compose.onAllNodes(secret)[index].performScrollTo().performTextInput(text)
    }

    private fun shell(command: String) {
        val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }

    private fun turnScreenOffAndOn() {
        shell("input keyevent KEYCODE_SLEEP")
        SystemClock.sleep(2_000)
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        SystemClock.sleep(2_000)
    }

    private fun expectLocked() {
        tap(folder)
        await(hasText("Открыть") and hasClickAction())
        assertTrue(visible(inside).isEmpty())
    }

    @Test
    fun lockedFolderNeedsPasswordAgainAfterScreenOff() {
        tap(hasContentDescription("Создать папку"))
        await(hasSetTextAction())
        visible(hasSetTextAction()).first().performTextInput(name)
        click("Сохранить")
        tap(menu)
        click("Установить пароль")
        password("test-only")
        password("test-only", 1)
        click("Установить пароль")
        click("Код сохранён")

        expectLocked()
        click("Отмена")
        assertTrue(visible(inside).isEmpty())

        expectLocked()
        password("incorrect")
        click("Открыть")
        exists(hasText("Неверный пароль, PIN или ключ"))
        assertTrue(visible(inside).isEmpty())
        password("test-only")
        click("Открыть")
        await(inside)

        turnScreenOffAndOn()
        await(inside, present = false)
        expectLocked()
        click("Отмена")

        tap(menu)
        click("Пароль")
        click("Снять пароль")
        password("test-only")
        click("Снять пароль")
        await(secret, present = false)
        tap(folder)
        await(inside)
    }
}
