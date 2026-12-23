package ru.dram.tabel.nativeapp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.exifinterface.media.ExifInterface
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PortraitTest {
    @Test
    fun resizesRotatesAndStripsMetadata() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("portrait", ".jpg", context.cacheDir)
        try {
            val source = Bitmap.createBitmap(1600, 800, Bitmap.Config.ARGB_8888)
            file.outputStream().use { source.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                setAttribute(ExifInterface.TAG_ARTIST, "Test")
                saveAttributes()
            }
            val result = scalePhoto { file.inputStream() }
            val decoded = BitmapFactory.decodeByteArray(result, 0, result.size)
            assertEquals(640, decoded.width)
            assertEquals(1280, decoded.height)
            assertTrue(result.size <= 1024 * 1024)
            assertEquals(null, ExifInterface(result.inputStream()).getAttribute(ExifInterface.TAG_ARTIST))
        } finally {
            file.delete()
        }
    }

    @Test
    fun brokenPhotoIsRejected() {
        assertTrue(runCatching { scalePhoto { byteArrayOf(1, 2, 3).inputStream() } }.isFailure)
    }
}
