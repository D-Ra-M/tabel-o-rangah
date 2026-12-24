package ru.dram.tabel.nativeapp

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModelProvider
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

    @Test
    fun menuStaysClosedWhenTheWindowGrows() {
        val model = ViewModelProvider(compose.activity)[CatalogModel::class.java]
        var width by mutableStateOf(300.dp)
        compose.runOnUiThread {
            compose.activity.setContent {
                Box(Modifier.wrapContentWidth(Alignment.Start, unbounded = true).width(width)) {
                    Catalog(model, emptyPreferences(), rememberLazyGridState())
                }
            }
        }
        val title = compose.onNode(hasText("Папки") and isHeading())
        title.assertIsNotDisplayed()
        compose.runOnIdle { width = 640.dp }
        title.assertIsNotDisplayed()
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
