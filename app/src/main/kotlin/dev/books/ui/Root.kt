package dev.books.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animate
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.books.data.Store
import kotlin.coroutines.cancellation.CancellationException

@Composable
fun Root(store: Store, importing: Boolean, refreshing: Boolean, onRefresh: () -> Unit, onPickFolder: () -> Unit) {
    val reading = store.openBook
    var back by remember { mutableFloatStateOf(0f) }
    PredictiveBack(reading != null && !store.panelOpen, { back = it }) { store.open(null) }

    AnimatedContent(
        reading, Modifier.fillMaxSize(), label = "root",
        transitionSpec = {
            if (targetState != null) (fadeIn() + scaleIn(initialScale = 0.92f)) togetherWith fadeOut()
            else fadeIn() togetherWith (fadeOut() + scaleOut(targetScale = 0.92f))
        },
    ) { id ->
        if (id == null) LibraryScreen(store, importing, refreshing, { store.open(it) }, onRefresh, onPickFolder)
        else ReaderScreen(store, id, Modifier.backLayer(back)) { store.open(null) }
    }
}

/** Drives [onProgress] (0..1) while the system back gesture is dragged, and commits or cancels it. */
@Composable
private fun PredictiveBack(enabled: Boolean, onProgress: (Float) -> Unit, onBack: () -> Unit) {
    PredictiveBackHandler(enabled) { events ->
        try {
            events.collect { onProgress(it.progress) }
            onBack()
        } catch (e: CancellationException) {
            animate(1f, 0f) { v, _ -> onProgress(v) }
            throw e
        }
    }
    LaunchedEffect(enabled) { if (enabled) onProgress(0f) }
}

private fun Modifier.backLayer(progress: Float): Modifier = graphicsLayer {
    val s = 1f - 0.1f * progress
    scaleX = s; scaleY = s
    clip = progress > 0f
    shape = RoundedCornerShape((progress * 36).dp)
}
