package dev.books.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/** [doc] is the document id inside the Books folder; empty for books opened from outside it. */
class Book(val id: String, val title: String, val author: String, val hasCover: Boolean, val added: Long, val doc: String = "", val size: Long = 0, val mod: Long = 0)
class Pos(val ch: Int, val frac: Float, val overall: Float = 0f)

enum class ReadMode(val label: String) { Pages("Pages"), VPages("Vertical"), Scroll("Scroll") }

class ReaderSettings(
    val font: String = "Literata",
    val size: Int = 19,
    val weight: Int = 400,
    val line: Float = 1.5f,
    val para: Float = 0.6f,
    val hMargin: Int = 24,
    val vMargin: Int = 36,
    val justify: Boolean = false,
    val theme: String = "Paper",
    val mode: ReadMode = ReadMode.Pages,
    val hyphenate: Boolean = true,
) {
    fun toJson() = JSONObject().put("font", font).put("size", size).put("weight", weight).put("line", line.toDouble())
        .put("para", para.toDouble()).put("h", hMargin).put("v", vMargin).put("justify", justify).put("theme", theme).put("mode", mode.name).put("hyphenate", hyphenate)

    fun copy(
        font: String = this.font, size: Int = this.size, weight: Int = this.weight, line: Float = this.line, para: Float = this.para,
        hMargin: Int = this.hMargin, vMargin: Int = this.vMargin, justify: Boolean = this.justify, theme: String = this.theme, mode: ReadMode = this.mode,
        hyphenate: Boolean = this.hyphenate,
    ) = ReaderSettings(font, size, weight, line, para, hMargin, vMargin, justify, theme, mode, hyphenate)

    companion object {
        fun fromJson(o: JSONObject?): ReaderSettings {
            val d = ReaderSettings()
            if (o == null) return d
            return ReaderSettings(
                o.optString("font", d.font), o.optInt("size", d.size), o.optInt("weight", d.weight), o.optDouble("line", d.line.toDouble()).toFloat(),
                o.optDouble("para", d.para.toDouble()).toFloat(), o.optInt("h", d.hMargin), o.optInt("v", d.vMargin), o.optBoolean("justify", d.justify),
                o.optString("theme", d.theme), runCatching { ReadMode.valueOf(o.optString("mode")) }.getOrDefault(d.mode),
                o.optBoolean("hyphenate", d.hyphenate),
            )
        }
    }
}

/** Library, reading positions and settings. The last page is written to disk on every change so it survives the app being killed. */
class Store(private val context: Context) {
    val books = mutableStateListOf<Book>()
    var settings by mutableStateOf(ReaderSettings())
    var openBook by mutableStateOf<String?>(null)
    var treeUri by mutableStateOf<String?>(null)
    var listView by mutableStateOf(false)
    var syncing by mutableStateOf(false)
    var syncCount by mutableStateOf(0)
    var panelOpen by mutableStateOf(false)
    private val positions = HashMap<String, Pos>()
    private val lastRead = HashMap<String, Long>()
    private val io = Executors.newSingleThreadExecutor()
    private val libraryFile = File(context.filesDir, "library.json")
    private val stateFile = File(context.filesDir, "state.json")
    val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    val coversDir = File(context.filesDir, "covers").apply { mkdirs() }

    init {
        runCatching {
            val arr = JSONArray(libraryFile.readText())
            for (i in 0 until arr.length()) arr.getJSONObject(i).let {
                books += Book(it.getString("id"), it.getString("title"), it.optString("author"), it.optBoolean("cover"), it.optLong("added"), it.optString("doc"), it.optLong("size"), it.optLong("mod"))
            }
        }
        runCatching {
            val o = JSONObject(stateFile.readText())
            settings = ReaderSettings.fromJson(o.optJSONObject("settings"))
            treeUri = o.optString("tree").ifEmpty { null }
            listView = o.optBoolean("list")
            openBook = o.optString("open").ifEmpty { null }?.takeIf { id -> books.any { it.id == id } }
            o.optJSONObject("pos")?.let { p -> p.keys().forEach { id ->
                val v = p.getJSONObject(id); positions[id] = Pos(v.getInt("c"), v.getDouble("f").toFloat(), v.optDouble("o", 0.0).toFloat()); lastRead[id] = v.optLong("t")
            } }
        }
    }

    fun file(id: String) = File(booksDir, "$id.epub")
    fun cover(id: String) = File(coversDir, "$id.jpg")
    fun position(id: String) = positions[id] ?: Pos(0, 0f)
    fun lastReadAt(id: String) = lastRead[id] ?: 0L
    fun has(id: String) = books.any { it.id == id }

    fun add(book: Book) {
        books += book
        saveLibrary()
    }

    /** Adds a book, or refreshes the entry with the same id (e.g. the file moved inside the Books folder). */
    fun upsert(book: Book) {
        val i = books.indexOfFirst { it.id == book.id }
        if (i >= 0) books[i] = Book(book.id, book.title, book.author, book.hasCover, books[i].added, book.doc, book.size, book.mod) else books += book
        saveLibrary()
    }

    /** Takes a book out of the library but keeps its reading position, so it resumes if the file comes back. */
    fun drop(id: String, keepProgress: Boolean = true) {
        books.removeAll { it.id == id }
        if (!keepProgress) { positions.remove(id); lastRead.remove(id) }
        if (openBook == id) openBook = null
        io.execute { file(id).delete(); cover(id).delete() }
        saveLibrary(); saveState()
    }

    fun remove(id: String) = drop(id, keepProgress = false)

    /** A changed file gets a new content id; carry its reading position over. */
    fun migrate(from: String, to: String) {
        if (from == to) return
        positions[from]?.let { if (to !in positions) positions[to] = it }
        lastRead[from]?.let { if (to !in lastRead) lastRead[to] = it }
        if (openBook == from) openBook = to
        saveState()
    }

    fun setTree(uri: String?) { treeUri = uri; saveState() }
    fun showList(v: Boolean) { listView = v; saveState() }

    fun setPosition(id: String, pos: Pos) {
        positions[id] = pos
        lastRead[id] = System.currentTimeMillis()
        saveState()
    }

    fun updateSettings(s: ReaderSettings) { settings = s; saveState() }
    fun open(id: String?) { openBook = id; saveState() }

    private fun saveLibrary() {
        val arr = JSONArray()
        books.forEach { arr.put(JSONObject().put("id", it.id).put("title", it.title).put("author", it.author).put("cover", it.hasCover).put("added", it.added).put("doc", it.doc).put("size", it.size).put("mod", it.mod)) }
        val text = arr.toString()
        io.execute { write(libraryFile, text) }
    }

    private fun saveState() {
        val pos = JSONObject()
        positions.forEach { (id, p) -> pos.put(id, JSONObject().put("c", p.ch).put("f", p.frac.toDouble()).put("o", p.overall.toDouble()).put("t", lastRead[id] ?: 0L)) }
        val text = JSONObject().put("settings", settings.toJson()).put("open", openBook ?: "").put("tree", treeUri ?: "").put("list", listView).put("pos", pos).toString()
        io.execute { write(stateFile, text) }
    }

    private val countsFile = File(context.filesDir, "pagecounts.json")
    private val counts: MutableMap<String, String> = synchronized(this) {
        val m = LinkedHashMap<String, String>()
        runCatching { JSONObject(countsFile.readText()).let { o -> o.keys().forEach { m[it] = o.getString(it) } } }
        m
    }

    /** Exact per-chapter page counts, cached by book and layout signature. */
    @Synchronized fun pageCounts(key: String): String = counts[key] ?: ""

    @Synchronized fun putPageCounts(key: String, json: String) {
        counts.remove(key); counts[key] = json
        while (counts.size > 40) counts.remove(counts.keys.first())
        val text = JSONObject(counts as Map<*, *>).toString()
        io.execute { write(countsFile, text) }
    }

    private fun write(f: File, text: String) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(text)
        tmp.renameTo(f)
    }

    /** Blocks until pending writes are on disk. */
    fun flush() { io.submit {}.get() }
}
