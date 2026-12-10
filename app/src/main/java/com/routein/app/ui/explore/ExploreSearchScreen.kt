package com.routein.app.ui.explore

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.routein.app.search.SearchEntry
import com.routein.app.search.SearchEntryType
import com.routein.app.ui.theme.AccentPrimary
import com.routein.app.ui.theme.BgCanvas
import com.routein.app.ui.theme.BorderStrong
import com.routein.app.ui.theme.BorderSubtle
import com.routein.app.ui.theme.SurfaceCard
import com.routein.app.ui.theme.SurfaceChip
import com.routein.app.ui.theme.TextPrimary
import com.routein.app.ui.theme.TextSecondary
import com.routein.app.ui.theme.TextSoft

/** Layar pencarian penuh: kolom ketik, saringan jenis, lalu daftar hasil. */
@Composable
fun ExploreSearchScreen(
    state: ExploreSearchState,
    servingLines: (SearchEntry) -> List<SearchEntry>,
    onQuery: (String) -> Unit,
    onFilter: (SearchFilter) -> Unit,
    onSelect: (SearchEntry) -> Unit,
    onClose: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(
        Modifier
            .fillMaxSize()
            .background(BgCanvas)
            .statusBarsPadding()
            .imePadding(),
    ) {
        // Kolom pencarian
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = TextPrimary)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(SurfaceCard)
                    .border(1.dp, AccentPrimary, CircleShape)
                    .padding(start = 16.dp, end = 6.dp),
            ) {
                BasicTextField(
                    value = state.query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(color = TextPrimary, fontSize = 15.sp),
                    cursorBrush = SolidColor(AccentPrimary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        keyboard?.hide()
                        state.results.firstOrNull()?.let(onSelect)
                    }),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                    decorationBox = { inner ->
                        if (state.query.isEmpty()) {
                            Text("Stasiun, halte, atau jalur…", color = TextSoft, fontSize = 15.sp)
                        }
                        inner()
                    },
                )
                if (state.query.isNotEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(36.dp).clip(CircleShape).clickable { onQuery("") },
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Hapus", tint = TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // Saringan jenis
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            SearchFilter.entries.forEach { filter ->
                val selected = filter == state.filter
                Text(
                    text = filter.label,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selected) Color.White else TextSecondary,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) AccentPrimary else SurfaceCard)
                        .border(1.dp, if (selected) AccentPrimary else BorderStrong, CircleShape)
                        .clickable { onFilter(filter) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        when {
            state.isLoading -> Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = AccentPrimary, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
            }
            state.loadError != null -> Hint("Indeks pencarian gagal dimuat: ${state.loadError}")
            state.query.isBlank() -> RecentList(state.recent, servingLines, onSelect)
            state.results.isEmpty() -> Hint("Tidak ada yang cocok dengan “${state.query.trim()}”. Coba nama lain atau periksa ejaannya.")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(state.results, key = { it.type.name + it.id }) { entry ->
                    SearchResultRow(entry, servingLines(entry), onClick = {
                        keyboard?.hide()
                        onSelect(entry)
                    })
                }
            }
        }
    }
}

@Composable
private fun RecentList(
    recent: List<SearchEntry>,
    servingLines: (SearchEntry) -> List<SearchEntry>,
    onSelect: (SearchEntry) -> Unit,
) {
    if (recent.isEmpty()) {
        Hint("Cari nama stasiun, halte, atau kode jalur seperti “Koridor 1” dan “JAK.01”. Salah ketik sedikit tetap ketemu.")
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 4.dp)) {
                Icon(Icons.Filled.History, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(6.dp))
                Text("Terakhir dicari", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        items(recent, key = { "recent-" + it.type.name + it.id }) { entry ->
            SearchResultRow(entry, servingLines(entry), onClick = { onSelect(entry) })
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, color = TextSecondary, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))
}

@Composable
private fun SearchResultRow(entry: SearchEntry, lines: List<SearchEntry>, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        EntryIcon(entry)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                entry.name,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(entrySubtitle(entry, lines.size), color = TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (lines.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LineChips(lines, max = 5)
            }
        }
    }
}

/** Ikon bulat: kereta/bus untuk tempat, lencana berwarna berisi kode untuk jalur. */
@Composable
fun EntryIcon(entry: SearchEntry, size: Int = 40) {
    if (entry.type == SearchEntryType.LINE) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(entryColor(entry)),
        ) {
            Text(lineCode(entry), color = onColor(entryColor(entry)), fontSize = if (lineCode(entry).length > 3) 10.sp else 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
        return
    }
    // Stasiun: lingkaran aksen; halte: lingkaran netral, supaya mudah dibedakan sekilas.
    val isStation = entry.type == SearchEntryType.TRAIN_STATION
    val icon: ImageVector = if (isStation) Icons.Filled.Train else Icons.Filled.DirectionsBus
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(if (isStation) AccentPrimary else SurfaceChip),
    ) {
        Icon(
            icon,
            contentDescription = if (isStation) "Stasiun" else "Halte",
            tint = if (isStation) Color.White else TextSecondary,
            modifier = Modifier.size((size * 0.5f).dp),
        )
    }
}

/** Deretan lencana kode jalur, dipotong dengan “+n”. */
@Composable
fun LineChips(lines: List<SearchEntry>, max: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        lines.take(max).forEach { line ->
            Text(
                lineCode(line),
                color = onColor(entryColor(line)),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .widthIn(min = 22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(entryColor(line))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        if (lines.size > max) {
            Text(
                "+${lines.size - max}",
                color = TextSecondary,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(SurfaceChip)
                    .border(1.dp, BorderSubtle, RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

/** Kode singkat jalur ("1", "JAK.01", "C"); alias pertama adalah nama pendeknya. */
fun lineCode(entry: SearchEntry): String = entry.aliases.firstOrNull()?.takeIf { it.isNotBlank() } ?: entry.id

fun modeLabel(mode: String?): String = when (mode) {
    "krl" -> "KRL Commuter Line"
    "mrt" -> "MRT Jakarta"
    "lrt" -> "LRT Jabodebek"
    "lrt_jakarta" -> "LRT Jakarta"
    "brt" -> "Transjakarta BRT"
    "metrotrans" -> "Transjakarta Non-BRT"
    "mikrotrans" -> "Mikrotrans"
    else -> "Bus"
}

fun entrySubtitle(entry: SearchEntry, lineCount: Int): String = when (entry.type) {
    SearchEntryType.TRAIN_STATION -> "Stasiun ${modeLabel(entry.mode).substringBefore(" Commuter")}"
    SearchEntryType.BUS_STOP -> if (lineCount > 0) "Halte · $lineCount jalur" else "Halte"
    SearchEntryType.LINE -> "${modeLabel(entry.mode)} · ${lineCode(entry)}"
}

fun entryColor(entry: SearchEntry): Color = parseHex(entry.colorHex) ?: when (entry.group) {
    "TRAIN" -> Color(0xFFE11D48)
    "VAN" -> Color(0xFF059669)
    else -> Color(0xFF0284C7)
}

/** Teks hitam di atas warna terang (mis. kuning), putih di atas warna gelap. */
fun onColor(background: Color): Color = if (background.luminance() > 0.55f) Color(0xFF1A1410) else Color.White

private fun parseHex(hex: String?): Color? {
    if (hex.isNullOrBlank()) return null
    return try {
        Color(android.graphics.Color.parseColor(if (hex.startsWith("#")) hex else "#$hex"))
    } catch (_: IllegalArgumentException) {
        null
    }
}
