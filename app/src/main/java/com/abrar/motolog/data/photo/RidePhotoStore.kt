package com.abrar.motolog.data.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.exifinterface.media.ExifInterface
import com.abrar.motolog.domain.engine.PhotoPlacement
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** What the picked photo's EXIF says, read before the copy (the copy carries no EXIF). */
data class PhotoMetadata(
    val latitude: Double?,
    val longitude: Double?,
    val takenAtMs: Long?
)

data class StoredPhoto(val fileName: String, val metadata: PhotoMetadata)

/**
 * Keeps ride photos in app-private storage (filesDir/photos/), downscaled to at most
 * [PhotoPlacement.MAX_PHOTO_SIDE_PX] as JPEG. Photos are not part of the backup file.
 */
@Singleton
class RidePhotoStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dir: File get() = File(context.filesDir, PHOTO_DIR).apply { mkdirs() }

    /** Small decoded bitmaps for thumbnails and map-free lists, keyed by "name@size". */
    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun fileFor(fileName: String): File = File(dir, File(fileName).name)

    /**
     * Copies the picture at [uri] into private storage. Returns null when it cannot be read
     * or decoded. Runs blocking I/O: call from a background dispatcher.
     */
    fun importPhoto(uri: Uri, deviceZone: ZoneId = ZoneId.systemDefault()): StoredPhoto? {
        val resolver = context.contentResolver
        var orientation = ExifInterface.ORIENTATION_NORMAL
        val metadata = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                val exif = ExifInterface(input)
                orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                val latLong = exif.latLong
                PhotoMetadata(
                    latitude = latLong?.getOrNull(0),
                    longitude = latLong?.getOrNull(1),
                    takenAtMs = PhotoPlacement.parseExifDateTime(
                        exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                            ?: exif.getAttribute(ExifInterface.TAG_DATETIME),
                        exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL),
                        deviceZone
                    )
                )
            }
        }.getOrNull() ?: PhotoMetadata(null, null, null)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = PhotoPlacement.sampleSizeFor(bounds.outWidth, bounds.outHeight, PhotoPlacement.MAX_PHOTO_SIDE_PX)
        }
        val decoded = runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }.getOrNull() ?: return null

        val (w, h) = PhotoPlacement.scaledSize(decoded.width, decoded.height, PhotoPlacement.MAX_PHOTO_SIDE_PX)
        val scaled = if (w != decoded.width || h != decoded.height) {
            Bitmap.createScaledBitmap(decoded, w, h, true).also { if (it !== decoded) decoded.recycle() }
        } else {
            decoded
        }
        // The copy is saved without EXIF, so turn the pixels the way the camera meant them.
        val upright = rotateForOrientation(scaled, orientation)

        val name = "${UUID.randomUUID()}.jpg"
        val target = File(dir, name)
        return try {
            FileOutputStream(target).use { out -> upright.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out) }
            StoredPhoto(name, metadata)
        } catch (e: Exception) {
            target.delete()
            null
        } finally {
            upright.recycle()
        }
    }

    /** Decodes [fileName] no larger than about [maxSidePx]; cached. Blocking: call off the main thread. */
    fun loadBitmap(fileName: String, maxSidePx: Int): Bitmap? {
        val key = "$fileName@$maxSidePx"
        cache.get(key)?.let { return it }
        val file = fileFor(fileName)
        if (!file.exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = PhotoPlacement.sampleSizeFor(bounds.outWidth, bounds.outHeight, maxSidePx)
        }
        val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return null
        // Full-screen images are not kept in the small cache.
        if (maxSidePx <= THUMB_CACHE_MAX_SIDE) cache.put(key, bitmap)
        return bitmap
    }

    fun delete(fileName: String?) {
        if (fileName.isNullOrBlank()) return
        cache.snapshot().keys.filter { it.startsWith("$fileName@") }.forEach { cache.remove(it) }
        fileFor(fileName).delete()
    }

    private fun rotateForOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    companion object {
        const val PHOTO_DIR = "photos"
        private const val JPEG_QUALITY = 85
        private const val CACHE_BYTES = 16 * 1024 * 1024
        private const val THUMB_CACHE_MAX_SIDE = 512
    }
}
