package dev.books.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.security.MessageDigest

/** Copies EPUBs into app storage (so they stay readable) and extracts their metadata and cover. */
object Importer {
    /** Returns the book id, or null if the file isn't a readable EPUB. Must run off the main thread. */
    fun import(context: Context, store: Store, uri: Uri, doc: String = "", size: Long = 0, mod: Long = 0, name: String? = null): Book? {
        val tmp = File.createTempFile("import", ".tmp", context.cacheDir)
        try {
            val md = MessageDigest.getInstance("SHA-1")
            context.contentResolver.openInputStream(uri)?.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        md.update(buf, 0, n); out.write(buf, 0, n)
                    }
                }
            } ?: return null
            val id = md.digest().joinToString("") { "%02x".format(it) }.take(20)
            val dest = store.file(id)
            tmp.copyTo(dest, overwrite = true)
            val fallback = (name ?: displayName(context, uri)).removeSuffix(".epub").removeSuffix(".EPUB")
            return runCatching {
                Epub(dest).use { epub ->
                    val cover = epub.coverPath?.let { p -> epub.open(p)?.use { it.readBytes() } }?.let { writeCover(it, store.cover(id)) } ?: false
                    Book(id, epub.title.ifBlank { fallback }, epub.author, cover, System.currentTimeMillis(), doc, size, mod)
                }
            }.getOrElse { if (!store.has(id)) dest.delete(); null }
        } catch (e: Exception) {
            return null
        } finally {
            tmp.delete()
        }
    }

    private fun writeCover(bytes: ByteArray, dest: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return false
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 600) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return false
        dest.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        return true
    }

    private fun displayName(context: Context, uri: Uri): String =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
            ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Untitled"
}
