package ru.dram.tabel.nativeapp.security

import android.util.Base64
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.dram.tabel.nativeapp.storage.ExtraLock
import ru.dram.tabel.nativeapp.storage.FolderLock
import ru.dram.tabel.nativeapp.storage.TabelDatabase
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.ProviderException
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

internal const val MIN_LENGTH = 6
internal const val MAX_LENGTH = 128
private const val ROUNDS = 600_000
private const val SALT_BYTES = 16
private const val HASH_BITS = 256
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

internal data class LockState(
    val enabled: Boolean,
    val alias: String? = null,
    val kind: Kind = Kind.Password,
    val digits: Int = if (kind == Kind.Pin) 0 else kind.digits
)
internal enum class Update { None, Strong, Off, Password }
internal enum class Verdict { Granted, Denied, Delayed }

internal class FolderProtection(
    private val db: TabelDatabase,
    private val folder: Long,
    private val uptime: Uptime
) {
    private val dao = db.locks()
    private var verified: FolderLock? = null
    var pause = 0L
        private set

    private fun read() = if (folder > 0) dao.read(folder) else dao.extra(folder)?.let { FolderLock(folder, it) }

    private fun attach(record: JSONObject) {
        val alias = "tabel.biometric.${UUID.randomUUID()}"
        DeviceKeys(alias).create(biometric = true)
        record.put("bio", alias)
    }

    suspend fun state(): LockState = db.withTransaction {
        val lock = read()
        val alias = lock?.let { JSONObject(it.keyRef).optString("bio").ifBlank { null } }
        val data = lock?.let { JSONObject(it.keyRef) }
        val method = data?.let(::kind) ?: Kind.Password
        val digits = if (method == Kind.Pin) data?.pinLength() ?: 0 else method.digits
        LockState(lock != null, alias, method, digits)
    }

    suspend fun enable(
        password: String,
        biometric: Boolean,
        kind: Kind = Kind.Password
    ): String = withContext(
        Dispatchers.IO
    ) {
        require(kind.valid(password))
        val salt = randomBytes(SALT_BYTES)
        val code = randomBytes(SALT_BYTES).encoded()
        val record = JSONObject().put("version", 1).put("salt", salt.encoded())
            .put("hash", derive(password, salt).encoded()).put("recovery", recoveryDigest(code).encoded())
        record.put("kind", kind.name)
        if (kind == Kind.Pin) record.put("digits", password.length)
        if (biometric) attach(record)
        db.withTransaction {
            if (folder > 0) {
                dao.add(FolderLock(folder, record.toString()))
            } else {
                dao.insertExtra(ExtraLock(folder, record.toString()))
            }
        }
        code
    }

    /** Returns a new recovery code. The previous one stops working together with the old password. */
    suspend fun replace(value: String, kind: Kind): String = withContext(Dispatchers.IO) {
        require(kind.valid(value))
        val snapshot = checkNotNull(verified)
        val salt = randomBytes(SALT_BYTES)
        val code = randomBytes(SALT_BYTES).encoded()
        val record = JSONObject(snapshot.keyRef).put("salt", salt.encoded()).put("kind", kind.name)
            .put("hash", derive(value, salt).encoded()).put("recovery", recoveryDigest(code).encoded())
        record.remove("digits")
        if (kind == Kind.Pin) record.put("digits", value.length)
        db.withTransaction {
            check(read() == snapshot)
            updateAttempts(record, true)
            verified = null
        }
        code
    }

    suspend fun verify(
        input: String,
        remove: Boolean = false,
        recovery: Boolean = false,
        change: Update = Update.None
    ): Verdict =
        withContext(Dispatchers.IO) {
            val snapshot = db.withTransaction { checkNotNull(read()) }
            val record = JSONObject(snapshot.keyRef)
            check(record.getInt("version") == 1)
            pause = record.attempts().remaining(uptime.boot, uptime.now())
            if (pause > 0) return@withContext Verdict.Delayed
            val valid = if (recovery) {
                MessageDigest.isEqual(recoveryDigest(input.trim()), record.getString("recovery").bytes())
            } else {
                MessageDigest.isEqual(derive(input, record.getString("salt").bytes()), record.getString("hash").bytes())
            }
            if (valid) record.rememberPin(input, recovery)
            val old = record.optString("bio")
            val result = db.withTransaction {
                check(read() == snapshot)
                if (valid && remove) {
                    if (folder > 0) dao.remove(folder) else dao.deleteExtra(folder)
                    Verdict.Granted
                } else {
                    if (valid) applyChange(record, change)
                    val verdict = updateAttempts(record, valid)
                    verified = if (valid && change == Update.Password) read() else null
                    verdict
                }
            }
            val detached = remove || old != record.optString("bio")
            if (valid && old.isNotEmpty() && detached) DeviceKeys(old).delete()
            result
        }

    private fun applyChange(record: JSONObject, change: Update) {
        when (change) {
            Update.Strong -> if (!record.has("bio")) attach(record)
            Update.Off -> record.remove("bio")
            else -> if (record.optBoolean("face") && !record.has("bio")) replaceWeakBiometry(record)
        }
        record.remove("face")
    }

    // Before 1.0.2 any class 2 sensor was accepted without a key. The password has just been confirmed.
    private fun replaceWeakBiometry(record: JSONObject) {
        try {
            attach(record)
        } catch (_: GeneralSecurityException) {
            record.remove("bio")
        } catch (_: IllegalStateException) {
            record.remove("bio")
        } catch (_: ProviderException) {
            record.remove("bio")
        }
    }

    private fun updateAttempts(record: JSONObject, valid: Boolean): Verdict {
        val now = uptime.now()
        val attempts = if (valid) Attempts() else record.attempts().failed(uptime.boot, now)
        pause = attempts.remaining(uptime.boot, now)
        record.put(attempts)
        if (folder > 0) {
            dao.update(FolderLock(folder, record.toString()))
        } else {
            dao.updateExtra(ExtraLock(folder, record.toString()))
        }
        return when {
            valid -> Verdict.Granted
            pause > 0 -> Verdict.Delayed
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
    record.pinLength()?.let { clean.put("digits", it) }
    return clean.put("kind", kind(record).name).toString()
}

private fun JSONObject.rememberPin(input: String, recovery: Boolean) {
    if (!recovery && kind(this) == Kind.Pin) put("digits", input.length)
}

private fun JSONObject.pinLength() = optInt("digits").takeIf { it in Kind.ShortPin.digits..Kind.LongPin.digits }

private fun kind(record: JSONObject) = Kind.valueOf(record.optString("kind", Kind.Password.name))

@Suppress("MagicNumber")
internal enum class Kind(val title: String, val digits: Int = 0) {
    Password("Пароль"), ShortPin("PIN · 4", 4), LongPin("PIN · 6", 6), Pin("PIN", 6), Pattern("Графический ключ");

    val label get() = if (digits > 0) "PIN" else title

    fun valid(value: String) = when (this) {
        Password -> value.length in MIN_LENGTH..MAX_LENGTH && value.isNotBlank()
        Pin -> value.length in 4..6 && value.all { it in '0'..'9' }
        Pattern -> value.length in ShortPin.digits..9 && value.all { it in '1'..'9' } &&
            value.toSet().size == value.length
        else -> value.length == digits && value.all { it in '0'..'9' }
    }
}
