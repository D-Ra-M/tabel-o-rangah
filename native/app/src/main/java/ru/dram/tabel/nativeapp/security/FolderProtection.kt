package ru.dram.tabel.nativeapp.security

import android.util.Base64
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.dram.tabel.nativeapp.storage.FolderLock
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal const val MIN_LENGTH = 6
internal const val MAX_LENGTH = 128
private const val ROUNDS = 600_000
private const val SALT_BYTES = 16
private const val HASH_BITS = 256
private const val LIMIT = 5
private const val DELAY = 30_000L
private const val FLAGS = Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE

private fun ByteArray.encoded() = Base64.encodeToString(this, FLAGS)
private fun String.bytes() = Base64.decode(this, FLAGS)

private fun derive(password: String, salt: ByteArray): ByteArray {
    val chars = password.toCharArray()
    val spec = PBEKeySpec(chars, salt, ROUNDS, HASH_BITS)
    chars.fill(Char.MIN_VALUE)
    return try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
        spec.clearPassword()
    }
}

private fun recoveryDigest(code: String) = MessageDigest.getInstance("SHA-256").digest(code.toByteArray())

internal data class LockState(val enabled: Boolean, val alias: String? = null)
internal enum class Verdict { Granted, Denied, Delayed }

internal class FolderProtection(private val db: TabelDatabase, private val folder: Long) {
    private val dao = db.locks()

    suspend fun state(): LockState = db.withTransaction {
        val lock = dao.read(folder)
        val alias = lock?.let { JSONObject(it.keyRef).optString("bio").ifBlank { null } }
        LockState(lock != null, alias)
    }

    suspend fun enable(password: String, biometric: Boolean): String = withContext(Dispatchers.IO) {
        require(password.length in MIN_LENGTH..MAX_LENGTH && password.isNotBlank())
        val salt = randomBytes(SALT_BYTES)
        val code = randomBytes(SALT_BYTES).encoded()
        val record = JSONObject().put("version", 1).put("salt", salt.encoded())
            .put("hash", derive(password, salt).encoded()).put("recovery", recoveryDigest(code).encoded())
        if (biometric) {
            val alias = "tabel.biometric.${UUID.randomUUID()}"
            DeviceKeys(alias).create(biometric = true)
            record.put("bio", alias)
        }
        db.withTransaction { dao.add(FolderLock(folder, record.toString())) }
        code
    }

    suspend fun verify(input: String, remove: Boolean = false, recovery: Boolean = false): Verdict =
        withContext(Dispatchers.IO) {
            val snapshot = db.withTransaction { checkNotNull(dao.read(folder)) }
            val record = JSONObject(snapshot.keyRef)
            check(record.getInt("version") == 1)
            if (record.optLong("until") > System.currentTimeMillis()) return@withContext Verdict.Delayed
            val valid = if (recovery) {
                MessageDigest.isEqual(recoveryDigest(input.trim()), record.getString("recovery").bytes())
            } else {
                MessageDigest.isEqual(derive(input, record.getString("salt").bytes()), record.getString("hash").bytes())
            }
            val result = db.withTransaction {
                check(dao.read(folder) == snapshot)
                if (valid && remove) {
                    dao.remove(folder)
                    Verdict.Granted
                } else {
                    updateAttempts(record, valid)
                }
            }
            if (valid && remove && record.has("bio")) DeviceKeys(record.getString("bio")).delete()
            result
        }

    private fun updateAttempts(record: JSONObject, valid: Boolean): Verdict {
        val failures = if (valid) 0 else record.optInt("failures") + 1
        val delayed = failures >= LIMIT
        record.put("failures", if (delayed) 0 else failures)
        record.put("until", if (delayed) System.currentTimeMillis() + DELAY else 0L)
        dao.update(FolderLock(folder, record.toString()))
        return when {
            valid -> Verdict.Granted
            delayed -> Verdict.Delayed
            else -> Verdict.Denied
        }
    }
}

internal fun portableLock(record: JSONObject): String {
    require(record.getInt("version") == 1)
    val clean = JSONObject().put("version", 1)
    for (field in listOf("salt", "hash", "recovery")) {
        val data = record.getString(field).bytes()
        require(data.size == if (field == "salt") SALT_BYTES else HASH_BITS / Byte.SIZE_BITS)
        clean.put(field, data.encoded())
    }
    return clean.toString()
}
