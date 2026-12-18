package dev.books.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Keeps the library in step with the EPUB files inside the user's Books folder. */
object LibrarySync {
    private class Found(val doc: String, val uri: Uri, val name: String, val size: Long, val mod: Long)

    private val lock = Mutex()
    private const val MAX_DEPTH = 10

    fun childrenUri(tree: Uri): Uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    /** Lists every EPUB below [tree] with one cheap provider query per folder; null if the folder can't be read. */
    private fun list(context: Context, tree: Uri): List<Found>? {
        val out = ArrayList<Found>()
        val cols = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        fun walk(dirId: String, depth: Int, root: Boolean): Boolean {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId)
            val cursor = runCatching { context.contentResolver.query(children, cols, null, null, null) }.getOrNull()
            if (cursor == null) return !root
            val dirs = ArrayList<String>()
            cursor.use {
                while (it.moveToNext()) {
                    val id = it.getString(0) ?: continue
                    val name = it.getString(1) ?: continue
                    if (name.startsWith(".")) continue
                    if (it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) dirs += id
                    else if (name.endsWith(".epub", true)) out += Found(id, DocumentsContract.buildDocumentUriUsingTree(tree, id), name, it.getLong(3), it.getLong(4))
                }
            }
            if (depth < MAX_DEPTH) dirs.forEach { walk(it, depth + 1, false) }
            return true
        }
        return if (walk(DocumentsContract.getTreeDocumentId(tree), 0, true)) out else null
    }

    /** Adds new and changed books and removes the ones whose file is gone. Returns false if the folder couldn't be read (the library is then left alone). */
    suspend fun sync(context: Context, store: Store, tree: Uri): Boolean = lock.withLock {
        withContext(Dispatchers.IO) {
            val found = list(context, tree) ?: return@withContext false
            val known = store.books.filter { it.doc.isNotEmpty() }.associateBy { it.doc }
            val todo = found.filter { f -> known[f.doc].let { k -> k == null || k.size != f.size || k.mod != f.mod || !store.file(k.id).exists() } }
            if (todo.isNotEmpty()) withContext(Dispatchers.Main) { store.syncCount = 0; store.syncing = true }
            try {
                var n = 0
                for (f in todo) {
                    val book = Importer.import(context, store, f.uri, f.doc, f.size, f.mod, f.name)
                    withContext(Dispatchers.Main) {
                        if (book != null) {
                            known[f.doc]?.let { old -> if (old.id != book.id) { store.migrate(old.id, book.id); store.drop(old.id) } }
                            store.upsert(book)
                        }
                        store.syncCount = ++n
                    }
                }
                val present = found.mapTo(HashSet()) { it.doc }
                withContext(Dispatchers.Main) {
                    store.books.filter { it.doc.isNotEmpty() && it.doc !in present }.forEach { store.drop(it.id) }
                }
            } finally {
                withContext(Dispatchers.Main) { store.syncing = false }
            }
            true
        }
    }
}
