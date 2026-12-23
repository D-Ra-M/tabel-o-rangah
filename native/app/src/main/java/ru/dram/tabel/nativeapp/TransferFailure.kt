package ru.dram.tabel.nativeapp

import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.DigestOutputStream
import java.security.MessageDigest

internal class TransferFailure(val reason: String) : Exception(reason)

// Keep only an open descriptor. Cancellation or process death cannot leave a readable copy behind.
internal suspend fun stagedArchive(
    directory: File,
    write: suspend (OutputStream) -> Unit,
    destination: () -> OutputStream
) {
    val file = File.createTempFile("tabel", ".tmp", directory)
    try {
        RandomAccessFile(file, "rw").use { local ->
            check(file.delete())
            val digest = MessageDigest.getInstance("SHA-256")
            val output = DigestOutputStream(
                object : OutputStream() {
                    override fun write(b: Int) = local.write(b)
                    override fun write(b: ByteArray, off: Int, len: Int) = local.write(b, off, len)
                },
                digest
            ).buffered()
            write(output)
            output.flush()
            local.fd.sync()
            val expected = digest.digest()
            check(local.length() > 0)
            local.replay { buffer, count -> digest.update(buffer, 0, count) }
            check(expected.contentEquals(digest.digest()))
            destination().use { target ->
                local.replay { buffer, count -> target.write(buffer, 0, count) }
                target.flush()
            }
        }
    } finally {
        file.delete()
    }
}

private fun RandomAccessFile.replay(consume: (ByteArray, Int) -> Unit) {
    seek(0)
    val bytes = ByteArray(DEFAULT_BUFFER_SIZE)
    while (filePointer < length()) {
        val count = read(bytes)
        check(count > 0)
        consume(bytes, count)
    }
}
