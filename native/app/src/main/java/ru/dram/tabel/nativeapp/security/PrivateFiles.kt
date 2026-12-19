package ru.dram.tabel.nativeapp.security

import android.content.Context
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Files are immutable. Publish a reference only after put returns. Use on a worker thread. */
internal class PrivateFiles(context: Context, private val temporary: Boolean = false) {
    private val purpose = if (temporary) "outbox" else "photos"
    private val directory = File(if (temporary) context.cacheDir else context.noBackupFilesDir, purpose)
    private val keys = DeviceKeys("tabel.files.$purpose")

    fun put(data: ByteArray): UUID {
        val id = UUID.randomUUID()
        val file = File(directory, id.toString())
        synchronized(PrivateFiles::class.java) {
            check(directory.isDirectory || directory.mkdirs())
            if (!keys.present()) {
                check(directory.list()?.isEmpty() == true)
                keys.create()
            }
        }
        val box = keys.seal(data, "$purpose:$id")
        var saved = false
        try {
            file.writeBytes(box)
            saved = true
            return id
        } finally {
            if (!saved) file.delete()
        }
    }

    fun read(id: UUID, maxBytes: Int = Int.MAX_VALUE): ByteArray {
        val file = File(directory, id.toString())
        check(file.length() <= maxBytes)
        check(!expired(file, System.currentTimeMillis()))
        return keys.unseal(file.readBytes(), "$purpose:$id")
    }

    fun remove(id: UUID) = File(directory, id.toString()).delete()

    fun cleanup(now: Long = System.currentTimeMillis()) {
        directory.listFiles()?.filter { expired(it, now) }?.forEach { it.delete() }
    }

    private fun expired(file: File, now: Long) =
        temporary && now - file.lastModified() >= TimeUnit.DAYS.toMillis(1)
}
