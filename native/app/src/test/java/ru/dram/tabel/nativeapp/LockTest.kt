package ru.dram.tabel.nativeapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.dram.tabel.nativeapp.security.Kind
import ru.dram.tabel.nativeapp.security.LockState
import ru.dram.tabel.nativeapp.security.Update
import ru.dram.tabel.nativeapp.storage.Folder

class LockTest {
    @Test
    fun automaticPinNeedsKnownLengthAndSkipsRecovery() {
        val form = Credentials(Challenge(Folder("Приложение"), GateAction.Resume))
        form.reset(Kind.Pin)
        form.lock = LockState(true, kind = Kind.Pin)
        assertFalse(form.auto)
        for (size in 4..6) {
            form.lock = LockState(true, kind = Kind.Pin, digits = size)
            assertTrue(form.auto && form.pinSize == size)
        }
        form.recovery = true
        assertFalse(form.auto)
        form.back { error("Unexpected exit") }
        assertTrue(form.auto)
    }

    @Test
    fun patternOpensTheAppWithoutAButton() {
        val state = LockState(true, kind = Kind.Pattern)
        fun form(item: Challenge) = Credentials(item).also {
            it.lock = state
            it.reset(Kind.Pattern)
        }
        val app = form(Challenge(Folder("Приложение"), GateAction.Resume))
        assertTrue(app.auto)
        app.recovery = true
        assertFalse(app.auto)
        assertFalse(form(Challenge(Folder("Тест", id = 1), GateAction.Open)).auto)
    }

    @Test
    fun errorNamesTheUsedMethod() {
        val form = Credentials(Challenge(Folder("Тест", id = 1), GateAction.Open))
        val names = mapOf(Kind.Password to "пароль", Kind.Pin to "PIN-код", Kind.Pattern to "ключ")
        names.forEach { (kind, name) ->
            form.reset(kind)
            assertEquals("Неверно введён $name", form.wrong)
        }
        form.recovery = true
        assertEquals("Неверно введён код восстановления", form.wrong)
    }

    @Test
    fun biometryChoiceAndBack() {
        val form = Credentials(Challenge(Folder("Тест"), GateAction.Manage))
        form.lock = LockState(true)
        form.action = GateAction.Bio
        assertTrue(form.update == Update.Off)
        form.bio = true
        assertTrue(form.update == Update.Strong)
        form.back { error("Unexpected exit") }
        assertTrue(!form.bio && form.action == GateAction.Manage)
    }

    @Test
    fun unseenRecoveryCodeSurvivesScreenOff() {
        val unseen = UnseenCodes()
        val folder = Folder("Тест", id = 1)
        val interrupted = Challenge(folder, GateAction.Create)
        unseen.keep(interrupted)
        // The lock is written while the screen is already off.
        interrupted.savedCode = "code"
        val next = Challenge(folder, GateAction.Open)
        unseen.keep(next)
        assertTrue(unseen.show(next, enabled = true))
        assertTrue(next.savedCode == "code")
        // The second confirmation closes the sheet.
        assertFalse(unseen.show(next, enabled = true))
    }

    @Test
    fun recoveryCodeOfRemovedLockIsForgotten() {
        val unseen = UnseenCodes()
        val folder = Folder("Тест", id = 1)
        unseen.keep(Challenge(folder, GateAction.Create).also { it.savedCode = "code" })
        assertFalse(unseen.show(Challenge(Folder("Другая", id = 2), GateAction.Open), enabled = true))
        assertFalse(unseen.show(Challenge(folder, GateAction.Open), enabled = false))
        assertFalse(unseen.show(Challenge(folder, GateAction.Open), enabled = true))
    }

    @Test
    fun pinsKeepLeadingZeroesAndRequireExactLength() {
        assertTrue(Kind.ShortPin.valid("0123"))
        assertTrue(Kind.LongPin.valid("000007"))
        assertFalse(Kind.ShortPin.valid("12345"))
        assertFalse(Kind.LongPin.valid("1234"))
        assertFalse(Kind.ShortPin.valid("1a23"))
    }

    @Test
    fun unifiedPinAcceptsFourThroughSixDigits() {
        listOf("0123", "00123", "000123").forEach { assertTrue(Kind.Pin.valid(it)) }
        listOf("", "123", "1234567", "12 34", "abcd").forEach { assertFalse(Kind.Pin.valid(it)) }
    }

    @Test
    fun onlyAppUnlockUsesFullScreen() {
        val app = Folder("Приложение")
        assertTrue(Credentials(Challenge(app, GateAction.Resume)).full)
        assertFalse(Credentials(Challenge(app, GateAction.Create)).full)
        assertFalse(Credentials(Challenge(Folder("Тест", id = 1), GateAction.Open)).full)
    }

    @Test
    fun patternUsesDistinctNodes() {
        assertTrue(Kind.Pattern.valid("14789"))
        assertFalse(Kind.Pattern.valid("1471"))
        assertFalse(Kind.Pattern.valid("123"))
        assertFalse(Kind.Pattern.valid("0123"))
    }

    @Test
    fun changingMethodClearsBothFields() {
        val form = Credentials(Challenge(Folder("Тест"), GateAction.Create))
        form.lock = LockState(false)
        form.input = "secret"
        form.repeat = "secret"
        assertTrue(form.valid)
        form.reset(Kind.ShortPin)
        assertFalse(form.valid)
        assertTrue(form.input.isEmpty() && form.repeat.isEmpty())
    }
}
