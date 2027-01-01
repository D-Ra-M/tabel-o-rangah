package ru.dram.tabel.nativeapp

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.dram.tabel.nativeapp.security.Kind
import ru.dram.tabel.nativeapp.security.LockState
import ru.dram.tabel.nativeapp.security.Update
import ru.dram.tabel.nativeapp.storage.Folder

class LockTest {
    @Test
    fun selectingCurrentMethodKeepsBothEntries() {
        val form = Credentials(Challenge(Folder("Тест"), GateAction.Create))
        listOf(Kind.Password, Kind.Pin, Kind.Pattern).forEach { method ->
            form.selectMethod(method)
            assertTrue(form.kind == method)
            assertTrue(form.input.isEmpty() && form.repeat.isEmpty())
            form.input = "123456"
            form.repeat = "123456"
            form.selectMethod(method)
            assertTrue(form.input == "123456" && form.repeat == "123456")
        }
    }

    @Test
    fun busyFormKeepsCurrentMethod() {
        val form = Credentials(Challenge(Folder("Тест"), GateAction.Create))
        form.busy = true
        form.selectMethod(Kind.Pattern)
        assertTrue(form.kind == Kind.Password)
    }

    @Test
    fun automaticPinNeedsKnownLengthAndSkipsRecovery() {
        val form = Credentials(Challenge(Folder("Приложение"), GateAction.Resume))
        form.reset(Kind.Pin)
        form.lock = LockState(true, kind = Kind.Pin)
        assertFalse(form.autoPin)
        for (size in 4..6) {
            form.lock = LockState(true, kind = Kind.Pin, digits = size)
            assertTrue(form.autoPin && form.pinSize == size)
        }
        form.recovery = true
        assertFalse(form.autoPin)
        form.back { error("Unexpected exit") }
        assertTrue(form.autoPin)
    }

    @Test
    fun independentBiometryChoicesAndBack() {
        val form = Credentials(Challenge(Folder("Тест"), GateAction.Manage))
        form.lock = LockState(true)
        form.action = GateAction.Bio
        assertTrue(form.update == Update.Off)
        form.bio = true
        assertTrue(form.update == Update.Strong)
        form.face = true
        assertTrue(form.update == Update.Both)
        form.bio = false
        assertTrue(form.update == Update.Face)
        form.back { error("Unexpected exit") }
        assertTrue(!form.bio && !form.face && form.action == GateAction.Manage)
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
