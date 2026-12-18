package dev.books.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.books.data.Epub
import dev.books.data.ReadFonts
import dev.books.data.ReadMode
import dev.books.data.ReadThemes
import dev.books.data.Store
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentsSheet(epub: Epub, ch: Int, onDismiss: () -> Unit, onGo: (Int, Float, String?) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismiss, sheetState = state) { ContentsList(epub, ch, onGo) }
}

@Composable
private fun ContentsList(epub: Epub, ch: Int, onGo: (Int, Float, String?) -> Unit) {
    val entries = epub.toc
    val current = entries.indexOfLast { epub.indexOf(it.path) <= ch }.coerceAtLeast(0)
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (current - 2).coerceAtLeast(0))
    Text("Contents", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
    if (entries.isEmpty()) {
        // No table of contents: fall back to the reading order.
        LazyColumn(Modifier.navigationBarsPadding()) {
            itemsIndexed(epub.spine) { i, _ ->
                Row(Modifier.fillMaxWidth().clickable { onGo(i, 0f, null) }.padding(horizontal = 24.dp, vertical = 16.dp)) {
                    Text("Part ${i + 1}", color = if (i == ch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        return
    }
    LazyColumn(Modifier.navigationBarsPadding(), state = list) {
        itemsIndexed(entries) { i, e ->
            val on = i == current
            Row(
                Modifier.fillMaxWidth().clickable { onGo(epub.indexOf(e.path), 0f, e.fragment) }.padding(start = (24 + e.level.coerceAtLeast(0) * 20).dp, end = 24.dp, top = 14.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(e.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Bottom panel without a scrim, so the book above it stays visible and reflows live. */
@Composable
fun AppearancePanel(store: Store, height: Dp, onClose: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().height(height), shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 16.dp,
    ) { AppearanceContent(store, onClose) }
}

@Composable
private fun AppearanceContent(store: Store, onClose: () -> Unit) {
    val s = store.settings
    Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).size(width = 36.dp, height = 4.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant))
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Appearance", style = MaterialTheme.typography.titleLarge)
            IconButton(onClose) { Icon(Icons.Filled.Close, "Close") }
        }

        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            ReadThemes.forEach { t ->
                val selected = s.theme == t.name
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(MaterialTheme.shapes.large).clickable { store.updateSettings(s.copy(theme = t.name)) }.padding(4.dp)) {
                    Box(
                        Modifier.size(56.dp).clip(CircleShape).background(Color(t.bg))
                            .border(BorderStroke(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant), CircleShape),
                        Alignment.Center,
                    ) { Text("Aa", color = Color(t.fg), style = MaterialTheme.typography.titleMedium) }
                    Text(t.name, style = MaterialTheme.typography.labelSmall, color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        Label("Reading mode")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            val labels = mapOf(ReadMode.Pages to "Pages ↔", ReadMode.VPages to "Pages ↕", ReadMode.Scroll to "Scroll")
            ReadMode.entries.forEachIndexed { i, m ->
                SegmentedButton(s.mode == m, { store.updateSettings(s.copy(mode = m)) }, SegmentedButtonDefaults.itemShape(i, ReadMode.entries.size)) { Text(labels.getValue(m)) }
            }
        }

        Label("Font")
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ReadFonts.forEach { f ->
                FilterChip(s.font == f.name, { store.updateSettings(s.copy(font = f.name)) }, { Text(f.name) },
                    leadingIcon = if (s.font == f.name) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null)
            }
        }

        Slide("Text size", "${s.size}", s.size.toFloat(), 12f..40f, 0) { store.updateSettings(s.copy(size = it.roundToInt())) }
        Slide("Boldness", "${s.weight}", s.weight.toFloat(), 300f..800f, 4) { store.updateSettings(s.copy(weight = (it / 100).roundToInt() * 100)) }
        Slide("Line spacing", "%.2f".format(s.line), s.line, 1.0f..2.4f, 0) { store.updateSettings(s.copy(line = (it * 20).roundToInt() / 20f)) }
        Slide("Paragraph spacing", "%.1f".format(s.para), s.para, 0f..2f, 0) { store.updateSettings(s.copy(para = (it * 10).roundToInt() / 10f)) }
        Slide("Side margins", "${s.hMargin}", s.hMargin.toFloat(), 0f..80f, 0) { store.updateSettings(s.copy(hMargin = it.roundToInt())) }
        Slide("Top & bottom margins", "${s.vMargin}", s.vMargin.toFloat(), 0f..96f, 0) { store.updateSettings(s.copy(vMargin = it.roundToInt())) }

        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Justify text", style = MaterialTheme.typography.bodyLarge)
            Switch(s.justify, { store.updateSettings(s.copy(justify = it)) })
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Split words across lines", style = MaterialTheme.typography.bodyLarge)
            Switch(s.hyphenate, { store.updateSettings(s.copy(hyphenate = it)) })
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Slide(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Label(label)
            Text(value, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge)
        }
        Slider(v.coerceIn(range), onChange, valueRange = range, steps = steps)
    }
}
