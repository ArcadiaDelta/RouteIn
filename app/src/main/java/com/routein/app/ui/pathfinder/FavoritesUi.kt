package com.routein.app.ui.pathfinder

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.routein.app.data.favorites.FavoriteRoute
import com.routein.app.data.favorites.FavoriteRoutes
import com.routein.app.ui.theme.AccentPrimary
import com.routein.app.ui.theme.BgCanvas
import com.routein.app.ui.theme.BorderStrong
import com.routein.app.ui.theme.BorderSubtle
import com.routein.app.ui.theme.SurfaceCard
import com.routein.app.ui.theme.SurfaceChip
import com.routein.app.ui.theme.SurfaceSheet
import com.routein.app.ui.theme.TextPrimary
import com.routein.app.ui.theme.TextSecondary

internal val FavoriteGold = Color(0xFFFBBF24)
private val DangerText = Color(0xFFFCA5A5)

/** Jumlah favorit yang tampil sebagai jalan pintas di Pathfinder kosong. */
internal const val FAVORITE_SHORTCUTS = 4

/**
 * Tombol ☆/★ kecil di kartu asal–tujuan.
 * ☆ = simpan; ★ = sudah favorit → menu terlihat (ganti nama / hapus).
 */
@Composable
internal fun FavoriteStarButton(
    favorite: FavoriteRoute?,
    onSave: () -> Unit,
    onRename: (FavoriteRoute) -> Unit,
    onDelete: (FavoriteRoute) -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (favorite != null) FavoriteGold.copy(alpha = 0.15f) else SurfaceChip)
                .clickable { if (favorite == null) onSave() else menuOpen = true },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (favorite != null) Icons.Filled.Star else Icons.Outlined.StarOutline,
                contentDescription = if (favorite != null) "Favorit: ${favorite.label}" else "Simpan ke favorit",
                tint = if (favorite != null) FavoriteGold else TextSecondary,
            )
        }
        if (favorite != null) {
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = SurfaceSheet) {
                Text(
                    "★ ${favorite.label}",
                    color = FavoriteGold,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                DropdownMenuItem(
                    text = { Text("Ganti nama", color = TextPrimary) },
                    leadingIcon = { Icon(Icons.Outlined.Edit, null, tint = TextSecondary) },
                    onClick = { menuOpen = false; onRename(favorite) },
                )
                DropdownMenuItem(
                    text = { Text("Hapus dari favorit", color = DangerText) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, null, tint = DangerText) },
                    onClick = { menuOpen = false; onDelete(favorite) },
                )
            }
        }
    }
}

/**
 * Jalan pintas favorit, hanya saat Pathfinder masih kosong (belum ada asal & tujuan),
 * supaya tidak mendorong hasil rute ke bawah. Ketuk = langsung cari rute.
 */
@Composable
internal fun FavoritesSection(
    favorites: List<FavoriteRoute>,
    onOpen: (FavoriteRoute) -> Unit,
    onSeeAll: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceCard)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Star, contentDescription = null, tint = FavoriteGold, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Rute favorit", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text(
                "Lihat semua (${favorites.size})",
                color = AccentPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onSeeAll).padding(10.dp),
            )
        }
        favorites.take(FAVORITE_SHORTCUTS).forEach { favorite ->
            FavoriteRow(favorite, onClick = { onOpen(favorite) })
        }
    }
}

/** Satu baris favorit: ikon, nama, asal → tujuan. */
@Composable
private fun FavoriteRow(favorite: FavoriteRoute, onClick: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(FavoriteGold.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) { Text(favoriteEmoji(favorite.label), fontSize = 18.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                favorite.label,
                color = TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${favorite.origin.name} → ${favorite.destination.name}",
                color = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
    }
}

/** Favorit di layar cari "Dari"/"Ke" sebelum mengetik: ketuk = isi asal & tujuan sekaligus. */
@Composable
internal fun PickerFavorites(favorites: List<FavoriteRoute>, onOpen: (FavoriteRoute) -> Unit, onManage: () -> Unit) {
    if (favorites.isEmpty()) return
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "RUTE FAVORIT • isi asal & tujuan sekaligus",
                color = TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp,
                modifier = Modifier.weight(1f).padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
            )
            Text(
                "Kelola",
                color = AccentPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onManage).padding(10.dp),
            )
        }
        favorites.forEach { favorite ->
            FavoriteRow(favorite, onClick = { onOpen(favorite) }) {
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextSecondary)
            }
        }
    }
}

/** Halaman kelola favorit: daftar lengkap dengan tombol ganti nama & hapus yang terlihat. */
@Composable
internal fun FavoritesManageScreen(
    favorites: List<FavoriteRoute>,
    onOpen: (FavoriteRoute) -> Unit,
    onRename: (FavoriteRoute) -> Unit,
    onDelete: (FavoriteRoute) -> Unit,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    var pendingDelete by remember { mutableStateOf<FavoriteRoute?>(null) }

    Column(Modifier.fillMaxSize().background(BgCanvas).statusBarsPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Kembali",
                tint = TextPrimary,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(8.dp),
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text("Rute favorit", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${favorites.size} dari ${FavoriteRoutes.MAX_FAVORITES} • terakhir dipakai di atas",
                    color = TextSecondary,
                    fontSize = 12.sp,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        if (favorites.isEmpty()) {
            Text(
                "Belum ada rute favorit. Pilih asal dan tujuan di Pathfinder, lalu ketuk ☆ untuk menyimpannya.",
                color = TextSecondary,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(8.dp),
            )
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(favorites, key = { it.id }) { favorite ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceCard)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    FavoriteRow(favorite, onClick = { onOpen(favorite) }) {
                        IconAction(Icons.Outlined.Edit, "Ganti nama ${favorite.label}", TextSecondary) { onRename(favorite) }
                        IconAction(Icons.Outlined.Delete, "Hapus ${favorite.label}", DangerText) { pendingDelete = favorite }
                    }
                }
            }
        }
    }

    pendingDelete?.let { favorite ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = SurfaceSheet,
            title = { Text("Hapus \"${favorite.label}\"?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("${favorite.origin.name} → ${favorite.destination.name}", color = TextSecondary) },
            confirmButton = {
                TextButton(onClick = { onDelete(favorite); pendingDelete = null }) {
                    Text("Hapus", color = DangerText, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Batal", color = TextSecondary) } },
        )
    }
}

@Composable
private fun IconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(20.dp)) }
}

private val QUICK_LABELS = listOf("🏠 Rumah", "🏢 Kantor", "🎓 Kampus", "🏫 Sekolah")

/** Ikon kecil dari nama (Rumah → 🏠, Kantor → 🏢, …), selain itu ⭐. */
internal fun favoriteEmoji(label: String): String {
    val lower = label.lowercase()
    return when {
        "rumah" in lower || "pulang" in lower -> "🏠"
        "kantor" in lower || "kerja" in lower -> "🏢"
        "kampus" in lower || "kuliah" in lower -> "🎓"
        "sekolah" in lower -> "🏫"
        else -> "⭐"
    }
}

/** Dialog simpan / ganti nama favorit (dipakai di Pathfinder dan Rute Aktif). */
@Composable
fun FavoriteDialogView(dialog: FavoriteDialog, onConfirm: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember(dialog) { mutableStateOf(dialog.suggestedLabel) }
    val valid = FavoriteRoutes.cleanLabel(text) != null

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceSheet,
        title = {
            Text(
                if (dialog is FavoriteDialog.Save) "Simpan rute favorit" else "Ganti nama favorit",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= FavoriteRoutes.MAX_LABEL_LENGTH) text = it },
                    singleLine = true,
                    label = { Text("Nama") },
                    supportingText = { Text("${text.trim().length}/${FavoriteRoutes.MAX_LABEL_LENGTH}") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedBorderColor = AccentPrimary,
                        unfocusedBorderColor = BorderStrong,
                        focusedLabelColor = AccentPrimary,
                        unfocusedLabelColor = TextSecondary,
                        cursorColor = AccentPrimary,
                        focusedSupportingTextColor = TextSecondary,
                        unfocusedSupportingTextColor = TextSecondary,
                    ),
                )
                Spacer(Modifier.height(6.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QUICK_LABELS.forEach { quick ->
                        val label = quick.substringAfter(' ')
                        Text(
                            quick,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (text == label) AccentPrimary.copy(alpha = 0.2f) else SurfaceChip)
                                .clickable { text = label }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            color = TextPrimary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = valid) {
                Text("Simpan", color = if (valid) AccentPrimary else TextSecondary, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = TextSecondary) }
        },
    )
}
