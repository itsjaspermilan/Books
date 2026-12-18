package dev.books

import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.books.data.Importer
import dev.books.data.LibrarySync
import dev.books.data.Store
import dev.books.ui.BooksTheme
import dev.books.ui.Root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private lateinit var store: Store
    private var importing by mutableStateOf(false)
    private var refreshing by mutableStateOf(false)
    private val trigger = Channel<Boolean>(Channel.CONFLATED)

    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            runCatching { contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val old = store.treeUri
            if (old != null && old != tree.toString()) runCatching { contentResolver.releasePersistableUriPermission(old.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            store.setTree(tree.toString())
            trigger.trySend(true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(navigationBarStyle = androidx.activity.SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        window.isNavigationBarContrastEnforced = false
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS }
        store = Store(applicationContext)
        // A revoked grant (or a folder removed from the system) sends the user back to the folder picker.
        store.treeUri?.let { t -> if (contentResolver.persistedUriPermissions.none { it.uri.toString() == t && it.isReadPermission }) store.setTree(null) }
        setContent {
            BooksTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Root(store, importing, refreshing, { trigger.trySend(true) }, { pickFolder.launch(initialFolder()) })
                }
            }
        }
        watchFolder()
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onStop() {
        super.onStop()
        store.flush()
    }

    private fun initialFolder(): Uri? = runCatching { DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Books") }.getOrNull()

    /** Scans on start and resume, whenever the provider reports a change, and every few seconds while visible (not every provider sends change events). */
    private fun watchFolder() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) { trigger.trySend(false) }
                }
                var watching: Uri? = null
                try {
                    while (true) {
                        val tree = store.treeUri?.toUri()
                        if (tree != watching) {
                            contentResolver.unregisterContentObserver(observer)
                            watching = tree
                            if (tree != null) runCatching { contentResolver.registerContentObserver(LibrarySync.childrenUri(tree), true, observer) }
                        }
                        if (tree != null) {
                            val manual = manualPending
                            refreshing = manual
                            val ok = runCatching { LibrarySync.sync(this@MainActivity, store, tree) }.getOrDefault(false)
                            refreshing = false
                            manualPending = false
                            if (!ok && contentResolver.persistedUriPermissions.none { it.uri == tree }) store.setTree(null)
                        }
                        val manual = withTimeoutOrNull(15_000) { trigger.receive() }
                        if (manual == true) manualPending = true else if (manual == false) delay(800)
                    }
                } finally {
                    contentResolver.unregisterContentObserver(observer)
                }
            }
        }
    }

    private var manualPending = false

    // "Open with Books" from a file manager.
    private fun handle(intent: Intent?) {
        val uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        importing = true
        lifecycleScope.launch {
            val book = withContext(Dispatchers.IO) { Importer.import(this@MainActivity, store, uri) }
            if (book != null) { store.upsert(book); delay(100); store.open(book.id) }
            importing = false
        }
    }
}
