package ru.dram.tabel.nativeapp

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class CatalogUiTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun rememberDisplayAndSortTabsSeparately() {
        compose.waitUntil(20_000) {
            compose.onAllNodes(hasContentDescription("Действия")).fetchSemanticsNodes().isNotEmpty()
        }
        click("Вид")
        click("Папки")
        selected("Папки")
        click("Сетка")
        click("Готово")
        click("Сортировка")
        selected("Таблицы")
        click("Готово")
        compose.activityRule.scenario.recreate()
        click("Вид")
        selected("Папки")
        click("Список")
        click("Таблицы")
        selected("Таблицы")
        click("Готово")
    }

    private fun click(label: String) {
        if (label == "Вид" || label == "Сортировка") {
            compose.onNode(hasContentDescription("Действия")).performClick()
        }
        compose.onNode(hasText(label) and hasClickAction()).performClick()
    }

    private fun selected(label: String) {
        compose.waitUntil(5_000) {
            try {
                compose.onNode(hasText(label) and hasClickAction()).assertIsSelected()
                true
            } catch (_: AssertionError) {
                false
            }
        }
    }
}
