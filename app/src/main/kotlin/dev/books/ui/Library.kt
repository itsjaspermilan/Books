package dev.books.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.DocumentsContract
import android.util.LruCache
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dev.books.data.Book
import dev.books.data.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val covers = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

@Composable
fun Cover(store: Store, book: Book, modifier: Modifier = Modifier, elevation: Dp = 0.dp) {
    val bmp by produceState(covers.get(book.id), book.id) {
        if (value == null && book.hasCover) value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(store.cover(book.id).path)?.also { covers.put(book.id, it) }
        }
    }
    val b = bmp
    val ratio = if (b != null && b.height > 0) b.width.toFloat() / b.height else 2f / 3f
    // The modifier defines a slot; the book keeps its true proportions and stands on the slot's bottom edge.
    Box(modifier, Alignment.BottomCenter) { BookFace(book, b, ratio, elevation) }
}

@Composable
private fun BookFace(book: Book, b: Bitmap?, ratio: Float, elevation: Dp) {
    val m = Modifier
        .aspectRatio(ratio)
        .shadow(elevation, RectangleShape, ambientColor = Color.Black, spotColor = Color.Black)
    if (b != null) {
        Image(b.asImageBitmap(), null, m, contentScale = ContentScale.FillBounds)
    } else {
        val hue = (book.title.hashCode().mod(360)).toFloat()
        Box(m.background(Brush.verticalGradient(listOf(Color.hsv(hue, 0.30f, 0.62f), Color.hsv((hue + 25) % 360, 0.40f, 0.40f)))).padding(14.dp), Alignment.Center) {
            Text(book.title, color = Color.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 5, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun folderName(tree: String?): String = tree?.let {
    runCatching { DocumentsContract.getTreeDocumentId(it.toUri()).substringAfter(':').ifEmpty { "Internal storage" } }.getOrNull()
} ?: "Not set"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapedIcon(icon: ImageVector, size: Dp = 128.dp) {
    Box(Modifier.size(size).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer), Alignment.Center) {
        Icon(icon, null, Modifier.size(size / 2), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun Onboarding(onPickFolder: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        ShapedIcon(RIcons.MenuBook, 176.dp)
        Spacer(Modifier.height(32.dp))
        Text("Welcome to Books", style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(
            "Pick the folder where you keep your EPUB books, for example “Books” in your phone's storage. Your library is built from it and stays up to date as you add or remove files.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(32.dp))
        Button(onPickFolder, contentPadding = ButtonDefaults.ContentPadding) {
            Icon(RIcons.FolderOpen, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Choose Books folder", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScreen(store: Store, importing: Boolean, refreshing: Boolean, onOpen: (String) -> Unit, onRefresh: () -> Unit, onPickFolder: () -> Unit) {
    var settings by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Book?>(null) }
    val books = store.books.sortedWith(compareByDescending<Book> { store.lastReadAt(it.id) }.thenByDescending { it.added })
    val current = books.firstOrNull { store.lastReadAt(it.id) > 0 && store.position(it.id).overall < 0.995f }
    val busy = importing || store.syncing

    if (store.treeUri == null && books.isEmpty()) { Onboarding(onPickFolder); return }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        Modifier.fillMaxSize().nestedScroll(scroll.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Books") },
                subtitle = { Text(if (books.isEmpty()) "Your library" else "${books.size} ${if (books.size == 1) "book" else "books"}") },
                actions = {
                    IconButton({ store.showList(!store.listView) }) { Icon(if (store.listView) RIcons.GridView else RIcons.ViewList, if (store.listView) "Grid view" else "List view") }
                    IconButton({ settings = true }) { Icon(RIcons.Settings, "Library settings") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface, scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer),
                scrollBehavior = scroll,
            )
        },
    ) { pad ->
        PullToRefreshBox(refreshing || store.syncing && !importing, onRefresh, Modifier.fillMaxSize().padding(pad)) {
            if (books.isEmpty() && !busy) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                    ShapedIcon(RIcons.FolderOpen)
                    Spacer(Modifier.height(24.dp))
                    Text("No books yet", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Add EPUB files to “${folderName(store.treeUri)}” and they'll show up here automatically. Pull down to check now.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge,
                    )
                    Spacer(Modifier.height(24.dp))
                    FilledTonalButton(onPickFolder) { Text("Change folder") }
                }
            } else {
                LazyVerticalGrid(
                    if (store.listView) GridCells.Fixed(1) else GridCells.Adaptive(150.dp), Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(if (store.listView) 12.dp else 24.dp),
                ) {
                    if (current != null) item(span = { GridItemSpan(maxLineSpan) }) { ContinueCard(store, current, onOpen) }
                    items(books, key = { it.id }) { b ->
                        val remove = if (b.doc.isEmpty()) ({ removing = b }) else null
                        if (store.listView) BookRow(store, b, onOpen, remove) else BookCard(store, b, onOpen, remove)
                    }
                }
            }
            if (busy) Surface(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp), shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer, shadowElevation = 6.dp,
            ) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    LoadingIndicator(Modifier.size(36.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (store.syncCount > 0) "Adding books… ${store.syncCount}" else "Adding books…", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }

    if (settings) ModalBottomSheet({ settings = false }) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Library", style = MaterialTheme.typography.headlineSmall)
            Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(RIcons.FolderOpen, null, Modifier.size(32.dp))
                    Column(Modifier.padding(start = 16.dp).weight(1f)) {
                        Text("Books folder", style = MaterialTheme.typography.labelLarge)
                        Text(folderName(store.treeUri), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("Subfolders are included. Changes are picked up automatically.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button({ settings = false; onPickFolder() }, Modifier.weight(1f)) { Text("Change folder") }
                FilledTonalButton({ settings = false; onRefresh() }, Modifier.weight(1f), enabled = store.treeUri != null) { Text("Rescan now") }
            }
        }
    }

    removing?.let { b ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove book?") },
            text = { Text("“${b.title}” will be removed from the library. The original file on your phone isn't touched.") },
            confirmButton = { TextButton({ store.remove(b.id); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContinueCard(store: Store, book: Book, onOpen: (String) -> Unit) {
    val p = store.position(book.id).overall
    Surface(
        onClick = { onOpen(book.id) }, shape = RoundedCornerShape(36.dp),
        color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(store, book, Modifier.width(104.dp).aspectRatio(0.62f), elevation = 8.dp)
            Column(Modifier.padding(start = 20.dp).weight(1f)) {
                Text("Continue reading", style = MaterialTheme.typography.labelLarge)
                Text(book.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (book.author.isNotBlank()) Text(book.author, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(14.dp))
                LinearWavyProgressIndicator({ p }, Modifier.fillMaxWidth())
                Text("${(p * 100).toInt()}% read", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookCard(store: Store, b: Book, onOpen: (String) -> Unit, onRemove: (() -> Unit)?) {
    Column(Modifier.combinedClickable(onClick = { onOpen(b.id) }, onLongClick = onRemove)) {
        Cover(store, b, Modifier.fillMaxWidth().aspectRatio(0.62f), elevation = 6.dp)
        Text(b.title, Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val p = store.position(b.id).overall
        Text(
            if (p <= 0f) b.author.ifBlank { "New" } else "${(p * 100).toInt()}% read",
            Modifier.padding(start = 4.dp, end = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BookRow(store: Store, b: Book, onOpen: (String) -> Unit, onRemove: (() -> Unit)?) {
    val p = store.position(b.id).overall
    Surface(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).combinedClickable(onClick = { onOpen(b.id) }, onLongClick = onRemove), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(store, b, Modifier.width(64.dp).aspectRatio(0.62f), elevation = 3.dp)
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(b.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (b.author.isNotBlank()) Text(b.author, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (p <= 0f) "New" else "${(p * 100).toInt()}% read", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
