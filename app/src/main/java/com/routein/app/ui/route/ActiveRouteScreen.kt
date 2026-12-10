package com.routein.app.ui.route

import com.routein.app.ui.theme.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.routein.app.routing.Dedupe
import com.routein.app.routing.RouteInfo
import com.routein.app.ui.pathfinder.BadgePill
import com.routein.app.ui.pathfinder.EndpointSide
import com.routein.app.ui.pathfinder.PathfinderUiState
import com.routein.app.ui.pathfinder.StepChain
import com.routein.app.ui.pathfinder.formatDuration
import com.routein.app.ui.pathfinder.formatRupiah
import com.routein.app.ui.theme.AccentPrimary
import com.routein.app.ui.theme.AccentSuccess
import com.routein.app.ui.theme.AccentWarning
import com.routein.app.ui.theme.BgCanvas
import com.routein.app.ui.theme.BorderStrong
import com.routein.app.ui.theme.BorderSubtle
import com.routein.app.ui.theme.SurfaceCard
import com.routein.app.ui.theme.SurfaceChip
import com.routein.app.ui.theme.SurfaceSheet
import com.routein.app.ui.theme.TextPrimary
import com.routein.app.ui.theme.TextSecondary
import java.io.File

private const val MIN_VISIBLE_ACCESS_KM = 0.01

/**
 * Layar 1B: Rute Aktif di peta (Blueprint §6.3). Dibuka saat kartu rute di Pathfinder diketuk.
 * - Atas: tombol kembali, asal/tujuan (ketuk untuk ubah di Pathfinder), tukar ⇅ di tempat.
 * - Peta: rute terpilih, alternatif redup yang bisa diketuk.
 * - Bawah: kartu rute; geser ke atas / ketuk "Langkah" untuk rincian di Pathfinder.
 */
@Composable
fun ActiveRouteScreen(
    state: PathfinderUiState,
    routeInfo: (String) -> RouteInfo?,
    isOfflineMode: Boolean,
    offlineMapFile: File?,
    onBack: () -> Unit,
    onEdit: (EndpointSide) -> Unit,
    onSwap: () -> Unit,
    onSelectRoute: (String) -> Unit,
    onOpenSteps: () -> Unit,
    onFavorite: () -> Unit,
    /** Pasang Sleep Alarm ke halte turun terakhir rute terpilih (id halte). */
    onSleepAlarm: (String) -> Unit = {},
    /** Saklar mode hujan/malam (sama dengan saklar di peta Explore & Pathfinder). */
    onToggleRain: (Boolean) -> Unit = {},
    onToggleNight: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onBack)

    val selected = state.routes.firstOrNull { it.id == state.selectedRouteId } ?: state.routes.firstOrNull()
    val display = selected?.let { state.displays[it.id] }
    val alternatives = remember(state.routes, state.displays, selected?.id) {
        state.routes.filter { it.id != selected?.id }.mapNotNull { card ->
            state.displays[card.id]?.let { d -> AlternativeRoute(card.id, d.lines.filterNot { it.isAccess }.map { it.coords }) }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(BgCanvas)) {
        ActiveRouteMap(
            display = display,
            alternatives = alternatives,
            isOfflineMode = isOfflineMode,
            offlineMapFile = offlineMapFile,
            topPadding = 170.dp,
            bottomPadding = 300.dp,
            onAlternativeTap = onSelectRoute,
            modifier = Modifier.fillMaxSize(),
        )

        androidx.compose.foundation.layout.Column(
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(10.dp),
        ) {
            TopEndpointCard(
                state = state,
                onBack = onBack,
                onEdit = onEdit,
                onSwap = onSwap,
                onFavorite = onFavorite,
            )
            androidx.compose.foundation.layout.Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                ModeChip("🌧️ Hujan", state.rainMode) { onToggleRain(!state.rainMode) }
                ModeChip("🌙 Malam", state.nightMode) { onToggleNight(!state.nightMode) }
            }
        }

        BottomRouteCard(
            state = state,
            selectedId = selected?.id,
            routeInfo = routeInfo,
            onSelectRoute = onSelectRoute,
            onOpenSteps = onOpenSteps,
            onSleepAlarm = onSleepAlarm,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

@Composable
private fun TopEndpointCard(
    state: PathfinderUiState,
    onBack: () -> Unit,
    onEdit: (EndpointSide) -> Unit,
    onSwap: () -> Unit,
    onFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFavorite = state.currentFavorite != null
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceSheet)
            .border(1.dp, BorderStrong, RoundedCornerShape(18.dp))
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RoundIcon(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali ke Explore", tint = TextPrimary)
        }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            EndpointLine(Color(0xFF3B82F6), state.origin?.name ?: "Titik awal") { onEdit(EndpointSide.ORIGIN) }
            Box(Modifier.padding(start = 4.dp).width(2.dp).height(6.dp).background(BorderStrong))
            EndpointLine(Color(0xFFEF4444), state.destination?.name ?: "Tujuan") { onEdit(EndpointSide.DESTINATION) }
        }
        RoundIcon(onClick = onFavorite) {
            Icon(
                if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarOutline,
                contentDescription = if (isFavorite) "Ubah favorit" else "Simpan ke favorit",
                tint = if (isFavorite) FavoriteGold else TextSecondary,
            )
        }
        Spacer(Modifier.width(6.dp))
        RoundIcon(onClick = onSwap) {
            Icon(Icons.Filled.SwapVert, contentDescription = "Tukar asal dan tujuan", tint = AccentPrimary)
        }
    }
}

@Composable
private fun EndpointLine(dot: Color, text: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(10.dp))
        Text(text, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RoundIcon(onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.size(42.dp).clip(CircleShape).background(SurfaceChip).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BottomRouteCard(
    state: PathfinderUiState,
    selectedId: String?,
    routeInfo: (String) -> RouteInfo?,
    onSelectRoute: (String) -> Unit,
    onOpenSteps: () -> Unit,
    onSleepAlarm: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val swipeThresholdPx = with(LocalDensity.current) { 35.dp.toPx() }
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SurfaceSheet)
            .border(1.dp, BorderSubtle, shape)
            .pointerInput(Unit) {
                var dragged = 0f
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (dragged < -swipeThresholdPx) onOpenSteps() },
                ) { _, amount -> dragged += amount }
            }
            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
    ) {
        // Pegangan geser (tap juga membuka rincian langkah).
        Box(
            Modifier.fillMaxWidth().clickable(onClick = onOpenSteps).padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.width(44.dp).height(5.dp).clip(CircleShape).background(BorderStrong))
        }

        val card = state.routes.firstOrNull { it.id == selectedId }
        when {
            state.isSearching -> Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 12.dp)) {
                CircularProgressIndicator(Modifier.size(18.dp), color = AccentPrimary, strokeWidth = 2.dp)
                Spacer(Modifier.width(12.dp))
                Text("Mencari rute terbaik…", color = TextSecondary, fontSize = 13.sp)
            }
            card == null -> Text(
                "Tidak ada rute untuk asal dan tujuan ini.",
                color = TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            else -> {
                val itinerary = card.itinerary
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    itinerary.badges.forEach { BadgePill(it) }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(formatDuration(itinerary.totalMin), color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                    Spacer(Modifier.width(10.dp))
                    Text(formatRupiah(itinerary.totalFareIdr), color = AccentSuccess, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (itinerary.transfers == 0) "Tanpa transit" else "${itinerary.transfers}× transit",
                        color = TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                Spacer(Modifier.height(8.dp))
                StepChain(itinerary.legs.filter { it.routeId != null || it.distanceKm >= MIN_VISIBLE_ACCESS_KM }, routeInfo)
                itinerary.rerouteMessage?.let {
                    Spacer(Modifier.height(8.dp))
                    Text("⚠️ $it", color = AccentWarning, fontSize = 12.sp, lineHeight = 16.sp)
                }

                val others = state.routes.filter { it.id != card.id }
                if (others.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("Rute lain (ketuk garis abu-abu di peta atau pilih di sini)", color = TextSecondary, fontSize = 11.sp)
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        others.forEach { other ->
                            Column(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SurfaceCard)
                                    .border(1.dp, BorderSubtle, RoundedCornerShape(12.dp))
                                    .clickable { onSelectRoute(other.id) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    "${formatDuration(other.itinerary.totalMin)} • ${formatRupiah(other.itinerary.totalFareIdr)}",
                                    color = TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    other.itinerary.badges.joinToString(" · ") { badgeShort(it) },
                                    color = TextSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                // Halte turun terakhir = tujuan Sleep Alarm.
                val alightStop = itinerary.legs.lastOrNull { it.routeId != null }?.toStop
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AccentPrimary.copy(alpha = 0.15f))
                            .clickable(onClick = onOpenSteps)
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null, tint = AccentPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Langkah & detail", color = AccentPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    if (alightStop != null) {
                        Text(
                            "🔔 Sleep Alarm",
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(AccentPrimary)
                                .clickable { onSleepAlarm(alightStop) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            color = OnAccentPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

private fun badgeShort(badge: String) = when (badge) {
    Dedupe.FASTEST -> "Tercepat"
    Dedupe.CHEAPEST -> "Termurah"
    Dedupe.FEWEST_TRANSFERS -> "Sedikit transit"
    Dedupe.LEAST_CROWDED -> "Lengang"
    else -> badge
}


/** Saklar kecil mode hujan/malam di atas peta rute. */
@Composable
private fun ModeChip(text: String, active: Boolean, onClick: () -> Unit) {
    androidx.compose.material3.Text(
        text,
        color = if (active) androidx.compose.ui.graphics.Color.White else com.routein.app.ui.theme.TextPrimary,
        fontSize = 13.sp,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        modifier = Modifier
            .shadow(3.dp, androidx.compose.foundation.shape.CircleShape)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(if (active) com.routein.app.ui.theme.AccentPrimary else com.routein.app.ui.theme.SurfaceCard)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
    )
}
