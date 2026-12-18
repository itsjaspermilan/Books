package dev.books.data

import android.content.Context
import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

class ReadTheme(val name: String, val bg: Long, val fg: Long, val link: Long, val dark: Boolean)

val ReadThemes = listOf(
    ReadTheme("Paper", 0xFFFFFFFF, 0xFF1C1B1F, 0xFF1A5FB4, false),
    ReadTheme("Sepia", 0xFFF4ECD8, 0xFF4B3A2A, 0xFF8A4B14, false),
    ReadTheme("Gray", 0xFF3B3D42, 0xFFD9DADC, 0xFF8AB4F8, true),
    ReadTheme("Dark", 0xFF16171A, 0xFFCFCFD1, 0xFF8AB4F8, true),
    ReadTheme("Black", 0xFF000000, 0xFFA9A9AD, 0xFF7AA7E8, true),
)

/** Bundled variable fonts; null file = the book's own fonts. */
class ReadFont(val name: String, val file: String?, val fallback: String)

val ReadFonts = listOf(
    ReadFont("Publisher", null, "serif"),
    ReadFont("Literata", "Literata.ttf", "serif"),
    ReadFont("Source Serif", "SourceSerif.ttf", "serif"),
    ReadFont("Lora", "Lora.ttf", "serif"),
    ReadFont("Inter", "Inter.ttf", "sans-serif"),
    ReadFont("Atkinson", "Atkinson.ttf", "sans-serif"),
    ReadFont("Serif", null, "serif"),
    ReadFont("Sans", null, "sans-serif"),
    ReadFont("Mono", null, "monospace"),
)

fun themeOf(name: String) = ReadThemes.firstOrNull { it.name == name } ?: ReadThemes[0]

fun css(s: ReaderSettings, bg: Long, fg: Long, link: Long): String {
    fun c(v: Long) = "#%06X".format(v and 0xFFFFFF)
    val font = ReadFonts.firstOrNull { it.name == s.font } ?: ReadFonts[0]
    val family = when {
        font.file != null -> "'RD ${font.name}',${font.fallback}"
        font.name == "Publisher" -> null
        else -> font.fallback
    }
    val face = font.file?.let { "@font-face{font-family:'RD ${font.name}';src:url('https://epub.local/__fonts/$it');font-weight:100 900;font-display:block}" } ?: ""
    return buildString {
        append(face)
        append("html{background:${c(bg)} !important}")
        append("body{color:${c(fg)} !important;background:${c(bg)} !important;font-size:${s.size}px !important;font-weight:${s.weight} !important;-webkit-text-size-adjust:none}")
        append("body *{color:${c(fg)} !important;background-color:transparent !important;line-height:${s.line} !important}")
        if (family != null) append("body,body *{font-family:$family !important}")
        append("a,a *{color:${c(link)} !important}")
        append("b,strong,h1,h2,h3,h4,h5,h6,th{font-weight:${minOf(900, s.weight + 300)} !important}")
        append("p{margin-top:0 !important;margin-bottom:${s.para}em !important;orphans:2;widows:2;${if (s.justify) "text-align:justify !important" else "text-align:left !important"}}")
        append(if (s.hyphenate) "body,body *{hyphens:auto !important;-webkit-hyphens:auto !important}" else "body,body *{hyphens:none !important;-webkit-hyphens:none !important;word-break:normal !important;overflow-wrap:break-word}")
        append("h1,h2,h3,h4{break-after:avoid;text-align:left !important}")
        append("img,svg,image,video{max-width:100% !important;max-height:var(--ph,none) !important;width:auto;height:auto;object-fit:contain;break-inside:avoid}")
        append("pre,table{max-width:100%;overflow:hidden}")
    }
}

/** Serves book entries, bundled fonts and the paging script to the WebView under https://epub.local/. */
class PageServer(private val context: Context, private val epub: Epub) {
    val spineUrls: List<String> = epub.spine.map { urlOf(it.path) }
    var config: () -> JSONObject = { JSONObject() }

    fun urlOf(path: String) = "https://epub.local/" + path.split('/').joinToString("/") { Uri.encode(it) }

    fun intercept(req: WebResourceRequest): WebResourceResponse? {
        val uri = req.url
        if (uri.host != "epub.local") return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        val path = Uri.decode(uri.encodedPath ?: "").removePrefix("/")
        return runCatching {
            when {
                path == "__book.js" -> asset("book.js", "application/javascript")
                path.startsWith("__fonts/") -> asset("fonts/" + path.removePrefix("__fonts/"), "font/ttf")
                path.endsWith(".js", true) -> ByteArrayInputStream(ByteArray(0)).let { WebResourceResponse("application/javascript", "utf-8", it) }
                epub.indexOf(path) >= 0 && uri.getQueryParameter("raw") == null -> chapter(path)
                else -> epub.open(path)?.let { WebResourceResponse(mime(path), null, it) } ?: notFound()
            }
        }.getOrElse { notFound() }
    }

    private fun notFound() = WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))

    private fun asset(name: String, type: String) = WebResourceResponse(type, null, context.assets.open(name))

    private fun chapter(path: String): WebResourceResponse {
        val html = epub.text(path)!!.removePrefix("\uFEFF")
        val xhtml = !path.endsWith(".html", true) && !path.endsWith(".htm", true)
        val rc = config().put("spine", JSONArray(spineUrls)).put("ch", epub.indexOf(path)).toString().replace("</", "<\\/")
        val inject = "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no\"/>" +
            "<style>html{opacity:0}</style>" +
            "<script>//<![CDATA[\nwindow.RC=$rc;\n//]]></script><script src=\"/__book.js\"></script>"
        val body = html.replace(Regex("^\\s*<\\?xml[^>]*\\?>"), "").let { s ->
            val head = Regex("<head[^>]*>", RegexOption.IGNORE_CASE).find(s)
            val root = Regex("<html[^>]*>", RegexOption.IGNORE_CASE).find(s)
            when {
                head != null -> s.substring(0, head.range.last + 1) + inject + s.substring(head.range.last + 1)
                root != null -> s.substring(0, root.range.last + 1) + "<head>$inject</head>" + s.substring(root.range.last + 1)
                else -> "<html><head>$inject</head><body>$s</body></html>"
            }
        }
        return WebResourceResponse(if (xhtml) "application/xhtml+xml" else "text/html", "utf-8", ByteArrayInputStream(body.toByteArray()))
    }

    private fun mime(path: String) = when (path.substringAfterLast('.').lowercase()) {
        "xhtml", "xml" -> "application/xhtml+xml"
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "webp" -> "image/webp"
        "ttf" -> "font/ttf"
        "otf" -> "font/otf"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        else -> "application/octet-stream"
    }
}
