package ru.dram.tabel.nativeapp

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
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
            val source = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888)
            file.outputStream().use { source.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            ExifInterface(file.path).apply {
                setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
                setAttribute(ExifInterface.TAG_ARTIST, "Test")
                saveAttributes()
            }
            val result = scalePhoto { file.inputStream() }
            val decoded = BitmapFactory.decodeByteArray(result, 0, result.size)
            assertEquals(200, decoded.width)
            assertEquals(400, decoded.height)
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
