package ru.dram.tabel.nativeapp.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KEYSTORE = "AndroidKeyStore"
private const val AES_BITS = 256
private const val IV_BYTES = 12
private const val TAG_BITS = 128
private const val TRANSFORM = "AES/GCM/NoPadding"

internal fun randomBytes(size: Int) = ByteArray(size).also { SecureRandom().nextBytes(it) }

internal class DeviceKeys(private val alias: String) {
    private val store get() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    fun delete() = store.deleteEntry(alias)
    fun present() = store.containsAlias(alias)

    fun create(biometric: Boolean = false): SecretKey {
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(AES_BITS)
            .setUserAuthenticationRequired(biometric)
        if (biometric) spec.setInvalidatedByBiometricEnrollment(true)
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(spec.build())
            generateKey()
        }
    }

    private fun existing() = checkNotNull(store.getKey(alias, null) as? SecretKey)

    fun encryption(key: SecretKey = existing()) = Cipher.getInstance(TRANSFORM).apply {
        init(Cipher.ENCRYPT_MODE, key)
    }

    fun seal(data: ByteArray, purpose: String, key: SecretKey = existing()): ByteArray {
        val cipher = encryption(key)
        cipher.updateAAD(purpose.toByteArray())
        return cipher.iv + cipher.doFinal(data)
    }

    fun unseal(box: ByteArray, purpose: String): ByteArray {
        check(box.size >= IV_BYTES + TAG_BITS / Byte.SIZE_BITS)
        return Cipher.getInstance(TRANSFORM).run {
            init(Cipher.DECRYPT_MODE, existing(), GCMParameterSpec(TAG_BITS, box, 0, IV_BYTES))
            updateAAD(purpose.toByteArray())
            doFinal(box, IV_BYTES, box.size - IV_BYTES)
        }
    }

    fun databaseKey(file: File, databaseExists: Boolean): ByteArray {
        val envelope = AtomicFile(file)
        val purpose = "database-v1:$alias"
        val bytes = AES_BITS / Byte.SIZE_BITS
        if (file.exists() || databaseExists || File(file.path + ".bak").exists()) {
            return unseal(envelope.readFully(), purpose).also { check(it.size == bytes) }
        }
        val secret = randomBytes(bytes)
        val box = seal(secret, purpose, create())
        val output = envelope.startWrite()
        try {
            output.write(box)
            envelope.finishWrite(output)
        } catch (failure: IOException) {
            envelope.failWrite(output)
            throw failure
        }
        check(secret.contentEquals(unseal(envelope.readFully(), purpose)))
        return secret
    }
}
