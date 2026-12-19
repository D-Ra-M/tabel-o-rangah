package ru.dram.tabel.nativeapp

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import ru.dram.tabel.nativeapp.storage.prune
import java.util.UUID

// Serialize publication of new photo references with collection after startup or permanent deletion.
internal val photoPublication = Mutex()

internal suspend fun collectPhotos(context: Context, db: TabelDatabase) = photoPublication.withLock {
    withContext(Dispatchers.IO) {
        val dir = context.noBackupFilesDir.resolve("photos")
        val files = dir.listFiles().orEmpty()
        if (files.isNotEmpty()) {
            val referenced = db.withTransaction {
                db.prune()
                db.editor().referencedFiles().toHashSet().apply {
                    db.versions().files().forEach { addAll(it.split(",")) }
                }
            }
            files.forEach { file ->
                if (file.name !in referenced && file.isFile && isPhotoName(file.name)) file.delete()
            }
        }
    }
}

private fun isPhotoName(name: String): Boolean =
    runCatching { UUID.fromString(name).toString() == name }.getOrDefault(false)
