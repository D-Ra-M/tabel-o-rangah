package ru.dram.tabel.nativeapp

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import ru.dram.tabel.nativeapp.security.PrivateFiles
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

private const val MIB = 1024 * 1024
private const val MAX_CACHE = 8 * MIB
private const val SMALL_CACHE = 2 * MIB
private const val HEAP_SHARE = 32
private const val PHOTO_LIMIT = MIB

internal fun cacheLimit(heap: Long, lowRam: Boolean): Int =
    (heap / HEAP_SHARE).coerceIn(1L, (if (lowRam) SMALL_CACHE else MAX_CACHE).toLong()).toInt()

/** One editor session, no disk cache. Drawn bitmaps may outlive their cache entry. */
internal class Thumbnails(context: Context) : ComponentCallbacks2 {
    private val app = context.applicationContext
    private val files = PrivateFiles(app)
    private val lowRam = app.getSystemService(ActivityManager::class.java).isLowRamDevice
    val limit = cacheLimit(Runtime.getRuntime().maxMemory(), lowRam)
    private val permits = Semaphore(if (lowRam) 1 else 2)
    private val generation = AtomicInteger()
    private val cache = object : LruCache<String, Bitmap>(limit) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    val bytes get() = cache.size()

    fun cached(file: String) = cache.get(file)

    fun attach() = app.registerComponentCallbacks(this)

    fun detach() {
        app.unregisterComponentCallbacks(this)
        clear()
    }

    private fun clear() = synchronized(cache) {
        generation.incrementAndGet()
        cache.evictAll()
    }

    fun discard(file: String) = synchronized(cache) {
        generation.incrementAndGet()
        cache.remove(file)
    }

    override fun onConfigurationChanged(newConfig: Configuration) = clear()

    @Deprecated("Legacy Android callback. Use onTrimMemory.")
    override fun onLowMemory() = clear()

    override fun onTrimMemory(level: Int) = clear()

    suspend fun load(file: String, edge: Int, full: Boolean = false): Bitmap? {
        if (!full) cached(file)?.let { return it }
        val ticket = generation.get()
        return permits.withPermit {
            withContext(Dispatchers.IO) {
                val bitmap = decode(file, edge) ?: return@withContext null
                ensureActive()
                synchronized(cache) {
                    if (!full && ticket == generation.get()) cache.put(file, bitmap)
                }
                bitmap
            }
        }
    }

    private fun decode(file: String, edge: Int): Bitmap? = try {
        val data = files.read(UUID.fromString(file), PHOTO_LIMIT)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        options.inSampleSize = sampleSize(maxOf(options.outWidth, options.outHeight), edge)
        options.inJustDecodeBounds = false
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
    } catch (_: IOException) {
        null
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalStateException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

internal fun sampleSize(longest: Int, edge: Int): Int {
    require(longest > 0 && edge > 0)
    var sample = 1
    while (longest / sample / 2 >= edge) sample *= 2
    return sample
}
