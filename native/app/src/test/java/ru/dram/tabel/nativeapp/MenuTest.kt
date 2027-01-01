package ru.dram.tabel.nativeapp

import androidx.datastore.preferences.core.emptyPreferences
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.dram.tabel.nativeapp.storage.Sheet

class MenuTest {
    @Test
    fun dialogButtonsStackWhenEitherLabelExceedsHalfWidth() {
        assertEquals(true, actionsFit(286, 6, 90, 140))
        assertEquals(false, actionsFit(285, 6, 90, 140))
        assertEquals(false, actionsFit(286, 6, 141, 90))
        assertEquals(true, actionsFit(500, 6, 140, 180))
    }

    @Test
    fun singleTableControlsDependOnEntryPoint() {
        val cards = listOf(CardData(Sheet("А", id = 1), emptyList(), 0))
        assertEquals(true, TableChoice(cards, true).single)
        assertEquals(false, TableChoice(cards, false).single)
        assertEquals(false, TableChoice(cards, true, emptySet()).single)
    }

    @Test
    fun skipExistingFilesInDestination() {
        val names = mutableSetOf("итог.json", "итог (2).json")
        assertEquals("Итог (3).json", uniqueJsonName("Итог", names))
    }

    @Test
    fun uniqueNamesSurviveSanitizingAndCaseChanges() {
        val names = mutableSetOf<String>()
        assertEquals("А_Б.json", uniqueJsonName("А/Б", names))
        assertEquals("а_б (2).json", uniqueJsonName("а:б", names))
        assertEquals("А_Б (3).json", uniqueJsonName("А_Б", names))
    }

    @Test
    fun lockedCardsAreExcludedUntilUnlocked() {
        val open = CardData(Sheet("А", id = 1), emptyList(), 0)
        val locked = CardData(Sheet("Б", id = 2), emptyList(), 0, closed = true)
        val choice = TableChoice(listOf(open, locked), true)
        assertEquals(setOf(1L), choice.picked)
        choice.cards = listOf(open, locked.copy(closed = false))
        assertEquals(setOf(1L, 2L), choice.all)
        assertEquals(setOf(1L), choice.picked)
    }

    @Test
    fun changesStayInDraftUntilConfirmed() {
        val original = emptyPreferences()
        val draft = DisplayDraft(original)
        draft.setting(gridKey(false, null), 1)
        draft.setting("sorttrue", Order.Name.ordinal)
        assertEquals(false, original.layout(false).grid)
        assertEquals(Order.Created, original.layout(true).order)
        assertEquals(true, draft.prefs.layout(false).grid)
        assertEquals(Order.Name, draft.prefs.layout(true).order)
        assertEquals(2, draft.changes.size)
    }

    @Test
    fun cancelReturnsButDismissClosesAllMenus() {
        val ui = Browser()
        ui.target = Item(1, "Папка")
        ui.popup = Popup.Trash
        ui.cancelDelete()
        assertEquals(Popup.Actions, ui.popup)
        ui.popup = Popup.Trash
        ui.dismissMenu()
        assertEquals(null, ui.popup)
        assertEquals(null, ui.target)
        assertEquals(false, ui.menuState.value)
    }

    @Test
    fun closingBulkActionKeepsOriginalSelection() {
        val ui = Browser()
        ui.selected = setOf(1L, 2L)
        ui.popup = Popup.Move
        ui.dismissMenu()
        assertEquals(setOf(1L, 2L), ui.selected)
        assertEquals(null, ui.popup)
    }
}
