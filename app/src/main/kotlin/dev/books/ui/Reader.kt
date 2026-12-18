package dev.books.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color as AColor
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.delay
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.luminance
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.books.data.Epub
import dev.books.data.PageServer
import dev.books.data.Pos
import dev.books.data.ReadMode
import dev.books.data.Store
import dev.books.data.css
import dev.books.data.themeOf
import org.json.JSONObject

/** Methods the page script calls; they arrive on a WebView thread, so everything is forwarded to the main thread. */
class ReaderBridge(
    private val onPos: (Int, Float, Int, Int) -> Unit,
    private val onTap: () -> Unit,
    private val onEdge: (Int) -> Unit,
    private val onLink: (String) -> Unit,
    private val onDrag: (Int, Int, Int) -> Unit,
    private val onGetCounts: (String) -> String,
    private val onPutCounts: (String, String) -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    @JavascriptInterface fun pos(ch: Int, frac: Double, page: Int, pages: Int) { main.post { onPos(ch, frac.toFloat(), page, pages) } }
    @JavascriptInterface fun tap() { main.post { onTap() } }
    @JavascriptInterface fun edge(dir: Int) { main.post { onEdge(dir) } }
    @JavascriptInterface fun link(href: String) { main.post { onLink(href) } }
    @JavascriptInterface fun drag(state: Int, page: Int, pages: Int) { main.post { onDrag(state, page, pages) } }
    @JavascriptInterface fun counts(sig: String): String = onGetCounts(sig)
    @JavascriptInterface fun putCounts(sig: String, json: String) { onPutCounts(sig, json) }
    @JavascriptInterface fun ready() {}
}

private fun ReadMode.js() = when (this) { ReadMode.Pages -> "pages"; ReadMode.VPages -> "vpages"; ReadMode.Scroll -> "scroll" }

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReaderScreen(store: Store, bookId: String, modifier: Modifier = Modifier, onClose: () -> Unit) {
    val context = LocalContext.current
    val book = store.books.firstOrNull { it.id == bookId } ?: return
    val epub = remember(bookId) { Epub(store.file(bookId)) }
    DisposableEffect(epub) { onDispose { epub.close() } }
    val server = remember(epub) { PageServer(context, epub) }
    val rs = store.settings
    val theme = themeOf(rs.theme)

    val start = remember(bookId) { store.position(bookId).let { Pos(it.ch.coerceIn(0, (epub.spine.size - 1).coerceAtLeast(0)), it.frac) } }
    var ch by remember { mutableIntStateOf(start.ch) }
    var frac by remember { mutableFloatStateOf(start.frac) }
    var page by remember { mutableIntStateOf(0) }
    var pages by remember { mutableIntStateOf(0) }
    var chrome by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf<ReaderSheet?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }
    var loadedMode by remember { mutableStateOf(rs.mode) }
    var scrubbing by remember { mutableStateOf<Float?>(null) }

    val weights = remember(epub) { epub.spine.map { it.size.toFloat() } }
    val before = remember(epub) { weights.runningFold(0f) { a, b -> a + b } }
    val total = before.last().coerceAtLeast(1f)
    fun overall(c: Int, f: Float) = ((before[c.coerceIn(0, weights.size - 1)] + f * weights[c.coerceIn(0, weights.size - 1)]) / total).coerceIn(0f, 1f)
    fun titleFor(c: Int) = epub.toc.lastOrNull { epub.indexOf(it.path) <= c }?.title ?: book.title
    fun cfg(s: dev.books.data.ReaderSettings = store.settings, c: Int = ch): JSONObject {
        val t = themeOf(s.theme)
        val i = c.coerceIn(0, weights.size - 1)
        return JSONObject().put("mode", s.mode.js()).put("hm", s.hMargin).put("vm", s.vMargin).put("css", css(s, t.bg, t.fg, t.link))
            .put("fg", "#%06X".format(t.fg and 0xFFFFFF)).put("title", titleFor(i)).put("ow0", (before[i] / total).toDouble()).put("ows", (weights[i] / total).toDouble())
            .put("bg", "#%06X".format(t.bg and 0xFFFFFF))
            .put("titles", org.json.JSONArray(weights.indices.map { titleFor(it) }))
            .put("offs", org.json.JSONArray(weights.indices.map { (before[it] / total).toDouble() }))
            .put("spans", org.json.JSONArray(weights.indices.map { (weights[it] / total).toDouble() }))
    }

    fun load(target: Int, f: Float, end: Boolean = false, frag: String? = null) {
        val w = web ?: return
        val i = target.coerceIn(0, epub.spine.size - 1)
        ch = i; frac = f
        server.config = { cfg().put("frac", f.toDouble()).put("end", end).put("frag", frag ?: JSONObject.NULL) }
        w.loadUrl(server.spineUrls[i])
    }

    fun openLink(href: String) {
        val u = href.toUri()
        if (u.host != "epub.local") return
        val idx = epub.indexOf(Epub.decode(u.encodedPath.orEmpty()).removePrefix("/"))
        if (idx >= 0) load(idx, 0f, frag = u.fragment)
    }

    val bridge = remember(bookId) {
        ReaderBridge(
            onPos = { c, f, p, n ->
                ch = c; frac = f; page = p; pages = n
                store.setPosition(bookId, Pos(c, f, overall(c, f)))
            },
            onTap = { if (sheet == ReaderSheet.Settings) sheet = null else chrome = !chrome },
            onEdge = { dir ->
                if (dir > 0 && ch < epub.spine.size - 1) load(ch + 1, 0f)
                else if (dir < 0 && ch > 0) load(ch - 1, 1f, end = true)
            },
            onLink = { openLink(it) },
            onDrag = { _, _, _ -> },
            onGetCounts = { store.pageCounts("$bookId|$it") },
            onPutCounts = { sig, json -> store.putPageCounts("$bookId|$sig", json) },
        )
    }

    // Apply setting changes live; a different reading mode needs the page reloaded.
    LaunchedEffect(rs, web) {
        val w = web ?: return@LaunchedEffect
        w.setBackgroundColor(theme.bg.toInt())
        if (rs.mode != loadedMode) {
            loadedMode = rs.mode
            load(ch, frac)
        } else {
            w.evaluateJavascript("window.RD&&RD.apply(${cfg(rs)})", null)
        }
    }

    // Persist the position as soon as the app leaves the foreground, since it may be swiped away from recents.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP || e == Lifecycle.Event.ON_PAUSE) { store.setPosition(bookId, Pos(ch, frac, overall(ch, frac))); store.flush() } }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs); store.setPosition(bookId, Pos(ch, frac, overall(ch, frac))); store.flush() }
    }

    // Immersive reading: bars come back with the controls.
    val view = LocalView.current
    val showBars = chrome || sheet == ReaderSheet.Contents
    DisposableEffect(showBars) {
        val window = (context as Activity).window
        val c = WindowCompat.getInsetsController(window, view)
        c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (showBars) c.show(WindowInsetsCompat.Type.systemBars()) else c.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {}
    }
    // The page colour is independent of the app theme, so keep status/nav icons legible on it.
    val pageLight = androidx.compose.ui.graphics.Color(theme.bg).luminance() > 0.5f
    val appLight = !isSystemInDarkTheme()
    DisposableEffect(pageLight) {
        val c = WindowCompat.getInsetsController((context as Activity).window, view)
        c.isAppearanceLightStatusBars = pageLight
        c.isAppearanceLightNavigationBars = pageLight
        onDispose { c.isAppearanceLightStatusBars = appLight; c.isAppearanceLightNavigationBars = appLight }
    }
    DisposableEffect(Unit) { onDispose { WindowCompat.getInsetsController((context as Activity).window, view).show(WindowInsetsCompat.Type.systemBars()) } }

    fun seekOverall(v: Float) {
        val target = v * total
        var c = before.indexOfLast { it <= target }.coerceIn(0, weights.size - 1)
        val f = ((target - before[c]) / weights[c]).coerceIn(0f, 0.999f)
        if (c == ch) { frac = f; web?.evaluateJavascript("RD.seek($f)", null) } else load(c, f)
    }
    val chapterTitle = remember(ch) { titleFor(ch) }

    // The screen stays on while a book is open.
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(sheet) { store.panelOpen = sheet == ReaderSheet.Settings }
    DisposableEffect(Unit) { onDispose { store.panelOpen = false } }
    BackHandler(sheet == ReaderSheet.Settings) { sheet = null }
    val panelHeight = (LocalConfiguration.current.screenHeightDp * 0.46f).dp
    val panelPad = if (sheet == ReaderSheet.Settings) panelHeight else 0.dp

    Box(modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(theme.bg))) {
        AndroidView(
            modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout).padding(bottom = panelPad),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(theme.bg.toInt())
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setSupportZoom(false)
                    settings.builtInZoomControls = false
                    settings.domStorageEnabled = false
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    overScrollMode = android.view.View.OVER_SCROLL_NEVER
                    isLongClickable = false
                    setOnLongClickListener { true }
                    addJavascriptInterface(bridge, "Native")
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest): WebResourceResponse? = server.intercept(r)
                        override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest) = true
                    }
                    web = this
                    server.config = { cfg().put("frac", start.frac.toDouble()).put("end", false).put("frag", JSONObject.NULL) }
                    loadUrl(server.spineUrls[start.ch.coerceIn(0, server.spineUrls.size - 1)])
                }
            },
            onRelease = { it.removeJavascriptInterface("Native"); it.destroy() },
        )

        AnimatedVisibility(chrome && sheet == null, Modifier.align(Alignment.TopCenter), enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            Surface(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
                Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Library") }
                    Column(Modifier.weight(1f)) {
                        Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (book.author.isNotBlank()) Text(book.author, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton({ sheet = ReaderSheet.Contents }) { Icon(RIcons.Toc, "Contents") }
                    FilledTonalIconButton({ sheet = ReaderSheet.Settings; chrome = false }) { Icon(RIcons.TextFormat, "Appearance") }
                }
            }
        }

        AnimatedVisibility(chrome && sheet == null, Modifier.align(Alignment.BottomCenter), enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            Surface(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    val shown = scrubbing ?: overall(ch, frac)
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                        Text(chapterTitle, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 12.dp))
                        val pg = if (pages > 0 && rs.mode != ReadMode.Scroll) "  ·  page $page of $pages" else ""
                        Text("${(shown * 100).toInt()}%$pg", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Slider(shown, { scrubbing = it }, onValueChangeFinished = { scrubbing?.let { seekOverall(it) }; scrubbing = null })
                }
            }
        }

        // Non-modal: the page above stays visible and reflows live while settings change.
        AnimatedVisibility(sheet == ReaderSheet.Settings, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
            AppearancePanel(store, panelHeight) { sheet = null }
        }

        if (sheet == ReaderSheet.Contents) ContentsSheet(epub, ch, { sheet = null }) { c, f, frag -> sheet = null; chrome = false; if (c == ch && frag == null) { frac = 0f; web?.evaluateJavascript("RD.seek(0)", null) } else load(c, f, frag = frag) }
    }
}

enum class ReaderSheet { Settings, Contents }
