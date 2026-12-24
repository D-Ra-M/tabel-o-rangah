package ru.dram.tabel.nativeapp.storage

import androidx.room.withTransaction

/** Grades of the first participant. Creates a table when the test database is empty. */
internal suspend fun TabelDatabase.samplePlayer(): Grades {
    val id = withTransaction {
        val sheet = versions().sheets().firstOrNull()?.id ?: library().add(Sheet("Тестовая таблица"))
        catalogRows().entries(sheet, 1).firstOrNull()?.grades?.participantId ?: rows().add(Participant(sheet, "Анна", 0)).also {
            rows().add(Grades(it, Counts()))
        }
    }
    return GradeStore(this).recover(id)
}

internal suspend fun TabelDatabase.verifyIntegrity() = withTransaction {
    val sqlite = openHelper.writableDatabase
    sqlite.query("PRAGMA quick_check").use { check(it.moveToFirst() && it.getString(0) == "ok") }
    sqlite.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) }
}
