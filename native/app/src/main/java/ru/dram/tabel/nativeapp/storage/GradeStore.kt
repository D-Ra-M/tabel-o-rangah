package ru.dram.tabel.nativeapp.storage

import androidx.room.withTransaction

data class Example(val player: Grades, val peers: List<Pair<String, Counts>>)

class GradeStore(private val db: TabelDatabase) {
    private val rows = db.rows()
    private val journal = db.journal()

    suspend fun exampleFolder(): Long = db.withTransaction {
        val catalog = db.library()
        val sheet = rows.example() ?: requireNotNull(catalog.sheet(createExample()))
        sheet.folderId ?: catalog.add(Folder("Учебные таблицы")).also {
            catalog.update(sheet.copy(folderId = it))
        }
    }

    suspend fun openExample(): Example {
        val people = db.withTransaction {
            val sheetId = rows.example()?.id ?: createExample()
            rows.rows(sheetId).map { it.name to rows.grades(it.id) }
        }
        val player = recover(people.first().second.participantId)
        return Example(player, people.drop(1).map { it.first to it.second.counts })
    }

    private fun createExample(): Long {
        val sheetId = db.library().add(Sheet("Пример рейтинга", demoKey = "rating"))
        val people = listOf(
            "Вы" to Counts(),
            "Анна" to Counts(five = 1, four = 1),
            "Самир" to Counts(five = 1),
            "Вера" to Counts(four = 1),
        )
        people.forEachIndexed { index, (name, counts) ->
            val row = rows.add(Participant(sheetId, name, index.toLong()))
            rows.add(Grades(row, counts))
        }
        return sheetId
    }

    // Commit the intent independently so a killed process can replay an unfinished write.
    suspend fun save(previous: Grades, next: Counts): Grades {
        db.withTransaction {
            val current = rows.grades(previous.participantId)
            check(current == previous) { "Stale edit" }
            verifyActive(current.participantId)
            journal.stage(Draft(current.participantId, current.revision, next))
        }
        return recover(previous.participantId)
    }

    suspend fun recover(id: Long): Grades = db.withTransaction {
        val old = rows.grades(id)
        val draft = journal.pending(id) ?: return@withTransaction old
        check(draft.baseRevision == old.revision) { "Stale draft" }
        val sheet = verifyActive(id)
        val saved = if (old.counts == draft.counts) {
            old
        } else {
            val now = System.currentTimeMillis()
            val updated = Grades(id, draft.counts, old.revision + 1)
            db.capture(sheet)
            journal.record(Change(id, old.revision, now, old.counts))
            rows.update(updated)
            rows.touch(sheet, now)
            updated
        }
        journal.clear(id)
        saved
    }

    private fun verifyActive(id: Long): Long {
        val sheet = requireNotNull(db.library().sheet(rows.owner(id)))
        require(sheet.deletedAt == null)
        db.library().validatePath(sheet.folderId)
        return sheet.id
    }
}
