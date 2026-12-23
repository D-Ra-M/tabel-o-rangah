package ru.dram.tabel.nativeapp.storage

import androidx.room.withTransaction

/** Grades of the first participant. Creates a table when the test database is empty. */
internal suspend fun TabelDatabase.samplePlayer(): Grades {
    val id = withTransaction {
        val sheet = versions().sheets().firstOrNull()?.id ?: library().add(Sheet("Тестовая таблица"))
        rows().rows(sheet).firstOrNull()?.id ?: rows().add(Participant(sheet, "Анна", 0)).also {
            rows().add(Grades(it, Counts()))
        }
    }
    return GradeStore(this).recover(id)
}
