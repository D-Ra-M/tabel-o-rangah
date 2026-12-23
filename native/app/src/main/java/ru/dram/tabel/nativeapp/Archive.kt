@file:Suppress("MagicNumber")

package ru.dram.tabel.nativeapp

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

private fun cipher(password: String, header: ByteArray, mode: Int): Cipher {
    require(password.length in 10..256 && password.isNotBlank())
    val spec = PBEKeySpec(password.toCharArray(), header.copyOfRange(4, 20), 600000, 256)
    val secret = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
    spec.clearPassword()
    return Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(secret.encoded, "AES"), GCMParameterSpec(128, header, 20, 12))
        updateAAD(header)
    }
}

internal fun pack(data: ByteArray, password: String): ByteArray {
    require(data.size <= LIMIT - 64)
    if (password.isEmpty()) return "TB10".toByteArray() + MessageDigest.getInstance("SHA-256").digest(data) + data
    val header = "TB11".toByteArray() + ByteArray(28).also { SecureRandom().nextBytes(it) }
    return header + cipher(password, header, Cipher.ENCRYPT_MODE).doFinal(data)
}

internal fun unpack(data: ByteArray, password: String): ByteArray {
    require(data.size in 37..LIMIT)
    if (password.isEmpty()) {
        require(String(data, 0, 4) == "TB10")
        val content = data.copyOfRange(36, data.size)
        require(MessageDigest.isEqual(data.copyOfRange(4, 36), MessageDigest.getInstance("SHA-256").digest(content)))
        return content
    }
    require(String(data, 0, 4) == "TB11")
    return cipher(password, data.copyOf(32), Cipher.DECRYPT_MODE).doFinal(data, 32, data.size - 32)
}

internal fun archiveProtected(stream: java.io.InputStream): Boolean {
    val input = java.io.DataInputStream(stream)
    val version = input.readInt()
    val header = if (version == STREAM_VERSION || version == PAGED_VERSION) {
        require(input.readInt() in 37..LIMIT)
        input.readInt()
    } else {
        version
    }
    return when (header) {
        0x54423130 -> false // TB10
        0x54423131 -> true // TB11
        else -> error("Неизвестный формат архива")
    }
}
