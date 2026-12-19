package ru.dram.tabel.nativeapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import java.io.ByteArrayOutputStream

private const val MAX_BYTES = 30L * 1024 * 1024
private const val EDGE = 400
private const val QUALITY = 85

internal fun portrait(context: Context, uri: Uri): ByteArray {
    require(uri.scheme == "content")
    val resolver = context.contentResolver
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        return scalePhoto { checkNotNull(resolver.openInputStream(uri)) }
    }
    // One descriptor for cloud-backed and single-use providers. ImageDecoder applies EXIF rotation.
    val descriptor = checkNotNull(resolver.openAssetFileDescriptor(uri, "r"))
    return descriptor.use {
        require(it.length <= MAX_BYTES)
        val source = ImageDecoder.createSource { descriptor }
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val ratio = (EDGE.toDouble() / maxOf(w, h)).coerceAtMost(1.0)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize((w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1))
        }
        try {
            encode(bitmap)
        } finally {
            bitmap.recycle()
        }
    }
}

internal fun scalePhoto(stream: () -> java.io.InputStream): ByteArray {
    stream().use {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var size = 0L
        while (true) {
            val read = it.read(buffer)
            if (read < 0) break
            size += read
            require(size <= MAX_BYTES)
        }
    }
    val options = BitmapFactory.Options().apply {
        inSampleSize = 1
        inJustDecodeBounds = true
    }
    stream().use { BitmapFactory.decodeStream(it, null, options) }
    require(options.outWidth > 0 && options.outHeight > 0)
    val longest = maxOf(options.outWidth, options.outHeight)
    while (longest / options.inSampleSize > EDGE * 2) options.inSampleSize *= 2
    options.inJustDecodeBounds = false
    val orientation = stream().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }
    val bitmap = stream().use { checkNotNull(BitmapFactory.decodeStream(it, null, options)) }
    val scale = (EDGE.toFloat() / maxOf(bitmap.width, bitmap.height)).coerceAtMost(1f)
    val matrix = rotation(orientation).apply { postScale(scale, scale) }
    val resized = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    return try {
        encode(resized)
    } finally {
        if (bitmap !== resized) bitmap.recycle()
        resized.recycle()
    }
}

private fun encode(resized: Bitmap): ByteArray {
    return ByteArrayOutputStream().use {
        check(resized.compress(Bitmap.CompressFormat.JPEG, QUALITY, it))
        it.toByteArray()
    }
}

@Suppress("MagicNumber") // EXIF orientations in degrees.
private fun rotation(value: Int) = Matrix().apply {
    when (value) {
        ExifInterface.ORIENTATION_ROTATE_90 -> setRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> setRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> setRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> setScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> setScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> setValues(floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
        ExifInterface.ORIENTATION_TRANSVERSE -> setValues(floatArrayOf(0f, -1f, 0f, -1f, 0f, 0f, 0f, 0f, 1f))
    }
}
