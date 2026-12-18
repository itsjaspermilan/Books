package dev.books.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.net.URLDecoder
import java.util.zip.ZipFile

class SpineItem(val path: String, val size: Long)
class TocEntry(val title: String, val path: String, val fragment: String?, val level: Int)

/** A parsed EPUB: metadata, reading order (spine), table of contents and cover. Entries are read straight from the zip. */
class Epub(file: File) : AutoCloseable {
    private val zip = ZipFile(file)
    var title = ""
    var author = ""
    var coverPath: String? = null
    val spine = mutableListOf<SpineItem>()
    val toc = mutableListOf<TocEntry>()
    val totalSize get() = spine.sumOf { it.size }.coerceAtLeast(1)

    init {
        val container = text("META-INF/container.xml") ?: error("Not an EPUB")
        val opfPath = Regex("full-path=\"([^\"]+)\"").find(container)?.groupValues?.get(1) ?: error("No package document")
        parseOpf(decode(opfPath))
    }

    fun open(path: String): InputStream? = zip.getEntry(path)?.let { zip.getInputStream(it) }
    fun has(path: String) = zip.getEntry(path) != null
    fun text(path: String): String? = open(path)?.use { it.readBytes().toString(Charsets.UTF_8) }
    fun indexOf(path: String) = spine.indexOfFirst { it.path == path }
    override fun close() = zip.close()

    private fun parser(path: String): XmlPullParser? = open(path)?.let { s ->
        Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(s, null) }
    }

    private fun parseOpf(opf: String) {
        val dir = opf.substringBeforeLast('/', "")
        val p = parser(opf) ?: error("Missing package document")
        class Item(val href: String, val type: String, val props: String)
        val manifest = linkedMapOf<String, Item>()
        val order = mutableListOf<String>()
        var coverId: String? = null
        var ncxId: String? = null
        var inTitle = false
        var inCreator = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            val name = p.name?.substringAfter(':')
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (name) {
                    "title" -> inTitle = title.isEmpty()
                    "creator" -> inCreator = author.isEmpty()
                    "meta" -> if (p.getAttributeValue(null, "name") == "cover") coverId = p.getAttributeValue(null, "content")
                    "item" -> manifest[p.getAttributeValue(null, "id") ?: ""] = Item(
                        p.getAttributeValue(null, "href") ?: "", p.getAttributeValue(null, "media-type") ?: "", p.getAttributeValue(null, "properties") ?: "",
                    )
                    "spine" -> ncxId = p.getAttributeValue(null, "toc")
                    "itemref" -> p.getAttributeValue(null, "idref")?.let { order += it }
                }
                XmlPullParser.TEXT -> {
                    if (inTitle) title = p.text.trim().also { if (it.isNotEmpty()) inTitle = false }
                    if (inCreator) author = p.text.trim().also { if (it.isNotEmpty()) inCreator = false }
                }
                XmlPullParser.END_TAG -> when (name) { "title" -> inTitle = false; "creator" -> inCreator = false }
            }
        }
        fun resolve(href: String) = normalize(dir, href)
        for (id in order) {
            val it = manifest[id] ?: continue
            val path = resolve(it.href)
            val size = zip.getEntry(path)?.size ?: continue
            spine += SpineItem(path, size.coerceAtLeast(1))
        }
        coverPath = (manifest.values.firstOrNull { "cover-image" in it.props }
            ?: manifest[coverId]?.takeIf { it.type.startsWith("image") }
            ?: manifest.values.firstOrNull { it.type.startsWith("image") && it.href.contains("cover", true) })?.let { resolve(it.href) }
        val nav = manifest.values.firstOrNull { "nav" in it.props.split(' ') }
        runCatching {
            if (nav != null) parseNav(resolve(nav.href))
            if (toc.isEmpty()) manifest[ncxId]?.let { parseNcx(resolve(it.href)) }
            if (toc.isEmpty()) manifest.values.firstOrNull { it.type == "application/x-dtbncx+xml" }?.let { parseNcx(resolve(it.href)) }
        }
    }

    private fun entry(base: String, href: String, title: String, level: Int) {
        val path = normalize(base.substringBeforeLast('/', ""), href.substringBefore('#'))
        val frag = href.substringAfter('#', "").ifEmpty { null }
        if (title.isNotBlank() && indexOf(path) >= 0) toc += TocEntry(title.trim().replace(Regex("\\s+"), " "), path, frag, level)
    }

    private fun parseNav(path: String) {
        val p = parser(path) ?: return
        var inToc = false
        var depth = 0
        var href: String? = null
        val label = StringBuilder()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name.substringAfter(':')) {
                    "nav" -> inToc = (p.getAttributeValue(null, "epub:type") ?: p.getAttributeValue(null, "type") ?: "").contains("toc")
                    "ol" -> if (inToc) depth++
                    "a" -> if (inToc) { href = p.getAttributeValue(null, "href"); label.clear() }
                }
                XmlPullParser.TEXT -> if (href != null) label.append(p.text)
                XmlPullParser.END_TAG -> when (p.name.substringAfter(':')) {
                    "nav" -> inToc = false
                    "ol" -> if (inToc) depth--
                    "a" -> if (inToc && href != null) { entry(path, href, label.toString(), depth - 1); href = null }
                }
            }
        }
    }

    private fun parseNcx(path: String) {
        val p = parser(path) ?: return
        var depth = 0
        var inLabel = false
        val label = StringBuilder()
        var pendingLabel = ""
        val stack = mutableListOf<String>()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "navPoint" -> { depth++; stack += ""; label.clear() }
                    "text" -> { inLabel = true; label.clear() }
                    "content" -> if (stack.isNotEmpty()) entry(path, p.getAttributeValue(null, "src") ?: "", pendingLabel, depth - 1)
                }
                XmlPullParser.TEXT -> if (inLabel) label.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "text" -> { inLabel = false; pendingLabel = label.toString() }
                    "navPoint" -> { depth--; stack.removeAt(stack.lastIndex) }
                }
            }
        }
    }

    companion object {
        fun decode(s: String) = runCatching { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") }.getOrDefault(s)

        /** Resolves [href] against directory [dir] inside the zip, collapsing "." and "..". */
        fun normalize(dir: String, href: String): String {
            val parts = ArrayDeque<String>()
            val raw = if (href.startsWith("/")) href.drop(1) else if (dir.isEmpty()) href else "$dir/$href"
            for (seg in decode(raw).split('/')) when (seg) {
                "", "." -> {}
                ".." -> parts.removeLastOrNull()
                else -> parts.addLast(seg)
            }
            return parts.joinToString("/")
        }
    }
}
