package com.mirrorwalk.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

data class ProcessedRunPhoto(val imageBytes: ByteArray, val thumbnailBytes: ByteArray)

object RunPostMediaProcessor {
    suspend fun compressPhotos(context: Context, uris: List<Uri>): List<ProcessedRunPhoto> = withContext(Dispatchers.IO) {
        require(uris.size <= MAX_PHOTOS) { "Choose up to $MAX_PHOTOS photos." }
        uris.map { uri -> compressPhoto(context, uri) }
    }

    private fun compressPhoto(context: Context, uri: Uri): ProcessedRunPhoto {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val boundsStream = resolver.openInputStream(uri) ?: error("Could not open one of the selected photos.")
        boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }

        val sampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, MAX_SIDE)
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: error("Could not decode one of the selected photos.")

        val scaled = scaleToFit(decoded, MAX_SIDE)
        if (scaled !== decoded) decoded.recycle()

        val bytes = try {
            var quality = 86
            var encoded = encode(scaled, quality)
            while (encoded.size > MAX_BYTES && quality > 52) {
                quality -= 8
                encoded = encode(scaled, quality)
            }
            require(encoded.size <= MAX_BYTES) { "A selected photo could not be compressed below 180 KB." }
            encoded
        } finally {
            scaled.recycle()
        }

        val thumbnailBitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: error("Could not create a thumbnail for one of the selected photos.")
        val thumbnailScaled = scaleToFit(thumbnailBitmap, THUMBNAIL_MAX_SIDE)
        if (thumbnailScaled !== thumbnailBitmap) thumbnailBitmap.recycle()
        val thumbnailBytes = try {
            var quality = THUMBNAIL_QUALITY
            var encoded = encode(thumbnailScaled, quality)
            while (encoded.size > MAX_THUMBNAIL_BYTES && quality > MIN_THUMBNAIL_QUALITY) {
                quality -= 8
                encoded = encode(thumbnailScaled, quality)
            }
            require(encoded.size <= MAX_THUMBNAIL_BYTES) { "A photo thumbnail could not be compressed." }
            encoded
        } finally {
            thumbnailScaled.recycle()
        }
        return ProcessedRunPhoto(imageBytes = bytes, thumbnailBytes = thumbnailBytes)
    }

    private fun encode(bitmap: Bitmap, quality: Int): ByteArray = ByteArrayOutputStream().use { output ->
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
        output.toByteArray()
    }

    private fun scaleToFit(bitmap: Bitmap, maxSide: Int): Bitmap {
        val largestSide = maxOf(bitmap.width, bitmap.height)
        if (largestSide <= maxSide) return bitmap
        val factor = maxSide.toFloat() / largestSide
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * factor).toInt().coerceAtLeast(1),
            (bitmap.height * factor).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun calculateSampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sampleSize = 1
        while (width / sampleSize > maxSide || height / sampleSize > maxSide) sampleSize *= 2
        return sampleSize
    }

    private const val MAX_PHOTOS = 3
    private const val MAX_SIDE = 1024
    private const val THUMBNAIL_MAX_SIDE = 360
    private const val THUMBNAIL_QUALITY = 72
    private const val MIN_THUMBNAIL_QUALITY = 40
    private const val MAX_BYTES = 180 * 1024
    private const val MAX_THUMBNAIL_BYTES = 48 * 1024
}
