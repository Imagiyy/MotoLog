package com.abrar.motolog.data.documents

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps copies of document photos and PDFs in app-private storage (filesDir/documents/).
 *
 * The database stores only bare file names, never absolute paths, so names cannot point
 * outside this folder. Files are shared with viewer apps through the app's FileProvider.
 */
@Singleton
class DocumentFileStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val dir: File get() = File(context.filesDir, DIR_NAME).apply { mkdirs() }

    /** Copies the picked file in and returns its stored name, or null if it could not be read. */
    suspend fun importFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)
        val ext = when {
            mime == "application/pdf" -> "pdf"
            mime != null -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "jpg"
            else -> "jpg"
        }
        val name = "${UUID.randomUUID()}.$ext"
        val target = File(dir, name)
        try {
            val input = resolver.openInputStream(uri) ?: return@withContext null
            input.use { src ->
                target.outputStream().use { out ->
                    val copied = src.copyTo(out)
                    if (copied > MAX_FILE_BYTES) throw IllegalArgumentException("File too large")
                }
            }
            name
        } catch (e: Exception) {
            target.delete()
            null
        }
    }

    /** The stored file for [name], or null for names that are missing or not plain file names. */
    fun fileFor(name: String): File? {
        if (!isSafeName(name)) return null
        return File(dir, name).takeIf { it.isFile }
    }

    suspend fun delete(names: Collection<String>) = withContext(Dispatchers.IO) {
        names.filter(::isSafeName).forEach { File(dir, it).delete() }
    }

    fun contentUri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    /** A small preview bitmap for an image attachment. */
    suspend fun loadThumbnail(name: String, maxSidePx: Int): Bitmap? = withContext(Dispatchers.IO) {
        val file = fileFor(name) ?: return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSidePx) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    companion object {
        const val DIR_NAME = "documents"
        private const val MAX_FILE_BYTES = 30L * 1024 * 1024

        fun isPdf(name: String): Boolean = name.endsWith(".pdf", ignoreCase = true)

        fun mimeTypeFor(name: String): String =
            if (isPdf(name)) "application/pdf"
            else MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
                ?: "image/*"

        fun isSafeName(name: String): Boolean =
            name.isNotBlank() && '/' !in name && '\\' !in name && name != "." && name != ".."
    }
}
