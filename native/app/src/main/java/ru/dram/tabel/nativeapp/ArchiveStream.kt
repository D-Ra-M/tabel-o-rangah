@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal const val PAGED_VERSION = 0x54423133
internal const val STREAM_VERSION = 0x54423132

// One random key per archive, wrapped by the password-protected header.
// Record position determines the unique nonce and binds the order of the records.
internal class Records(secret: ByteArray?, private val version: Int = STREAM_VERSION) {
    private val key = secret?.let { SecretKeySpec(it, "AES") }
    private var sequence = 0L

    private fun transform(data: ByteArray, mode: Int): ByteArray {
        val nonce = ByteBuffer.allocate(12).putInt(version).putLong(sequence++).array()
        if (key == null) {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(nonce)
            return if (mode == Cipher.ENCRYPT_MODE) {
                digest.digest(data) + data
            } else {
                val body = data.copyOfRange(32, data.size)
                require(MessageDigest.isEqual(data.copyOf(32), digest.digest(body)))
                body
            }
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, key, GCMParameterSpec(128, nonce))
        return cipher.doFinal(data)
    }

    fun write(out: DataOutputStream, bytes: ByteArray) {
        require(bytes.size <= LIMIT)
        val frame = transform(bytes, Cipher.ENCRYPT_MODE)
        out.writeInt(frame.size)
        out.write(frame)
    }

    fun read(input: DataInputStream): ByteArray {
        val size = input.readInt()
        require(size in 16..LIMIT + 32)
        val frame = ByteArray(size)
        input.readFully(frame)
        return transform(frame, Cipher.DECRYPT_MODE)
    }
}
