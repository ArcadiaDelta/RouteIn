package com.routein.app.ui.pathfinder

import com.routein.app.ui.theme.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.routein.app.data.favorites.FavoriteRoute
import com.routein.app.routing.Dedupe
import com.routein.app.routing.Itinerary
import com.routein.app.routing.Leg
import com.routein.app.routing.Modes
import com.routein.app.routing.RouteInfo
import com.routein.app.ui.state.PlaceType
import com.routein.app.ui.state.RouteEndpoint
import com.routein.app.ui.theme.AccentPrimary
import com.routein.app.ui.theme.AccentSuccess
import com.routein.app.ui.theme.AccentWarning
import com.routein.app.ui.theme.BgCanvas
import com.routein.app.ui.theme.BorderStrong
import com.routein.app.ui.theme.BorderSubtle
import com.routein.app.ui.theme.SurfaceCard
import com.routein.app.ui.theme.SurfaceCardSelected
import com.routein.app.ui.theme.SurfaceChip
import com.routein.app.ui.theme.TextPrimary
import com.routein.app.ui.theme.TextSecondary
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch
import kotlin.math.abs

private val OriginDot = Color(0xFF3B82F6)
private val DestinationDot = Color(0xFFEF4444)
private const val MIN_VISIBLE_ACCESS_KM = 0.01

/** Layar 2: Smart Route Pathfinder (Blueprint §6.5). */
@Composable
fun PathfinderScreen(
    modifier: Modifier = Modifier,
    viewModel: PathfinderViewModel = viewModel(),
    onOpenRoute: (String) -> Unit = viewModel::openRoute,
    /** Saklar mode hujan/malam (disimpan di MainViewModel, sama dengan saklar di peta). */
    onToggleRain: (Boolean) -> Unit = {},
    onToggleNight: (Boolean) -> Unit = {},
) {
    val state by viewModel.state.collectAsState()

    Box(modifier = modifier.fillMaxSize().background(BgCanvas)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Header(state) }
            item {
                EndpointCard(
                    origin = state.origin,
                    destination = state.destination,
                    onEdit = viewModel::startEditing,
                    onSwap = viewModel::swap,
                    favoriteButton = {
                        if (state.origin != null && state.destination != null) {
                            FavoriteStarButton(
                                favorite = state.currentFavorite,
                                onSave = viewModel::requestSaveFavorite,
                                onRename = viewModel::requestRenameFavorite,
                                onDelete = viewModel::deleteFavorite,
                            )
                        }
                    },
                )
            }
            item {
                DepartureRow(
                    state,
                    onNow = viewModel::setDepartNow,
                    onPickTime = viewModel::setTime,
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("🌧️ Mode hujan", active = state.rainMode) { onToggleRain(!state.rainMode) }
                    Chip("🌙 Mode malam", active = state.nightMode) { onToggleNight(!state.nightMode) }
                }
            }
            // Jalan pintas favorit hanya saat belum ada asal & tujuan, supaya hasil rute
            // tidak terdorong ke bawah setelah pencarian.
            if (state.favorites.isNotEmpty() && (state.origin == null || state.destination == null)) {
                item {
                    FavoritesSection(
                        favorites = state.favorites,
                        onOpen = viewModel::openFavorite,
                        onSeeAll = viewModel::openFavoritesManager,
                    )
                }
            }

            when {
                state.networkError != null -> item {
                    InfoBox("Gagal memuat data transit: ${state.networkError}", AccentWarning)
                }
                state.isNetworkLoading -> item { LoadingBox("Memuat jaringan transit Jabodetabek…") }
                state.origin == null || state.destination == null -> item {
                    InfoBox(
                        "Pilih titik awal dan tujuan untuk melihat rute tercepat, termurah, " +
                            "paling sedikit transit, dan paling lengang.",
                        TextSecondary,
                    )
                }
                state.isSearching -> item { LoadingBox("Mencari rute terbaik…") }
                state.searchedOnce && state.routes.isEmpty() -> item {
                    InfoBox(
                        if (state.searchedNight) {
                            "🌙 Tidak ada layanan yang masih beroperasi pada jam ini di sekitar titik awal " +
                                "dan tujuan. Coba ubah jam berangkat atau matikan mode malam."
                        } else {
                            "Tidak ada rute. Pastikan titik awal dan tujuan berada dalam 2,5 km dari halte atau stasiun."
                        },
                        AccentWarning,
                    )
                }
                else -> {
                    smartModeNote(state.searchedRain, state.searchedNight)?.let { note ->
                        item { InfoBox(note, AccentPrimary) }
                    }
                    val alerts = state.routes.mapNotNull { it.itinerary.rerouteMessage }.distinct()
                    items(alerts) { InfoBox("⚠️ $it", AccentWarning) }
                    items(state.routes, key = { it.id }) { card ->
                        RouteCardView(
                            itinerary = card.itinerary,
                            selected = card.id == state.selectedRouteId,
                            routeInfo = { id -> viewModel.network?.routes?.get(id) },
                            stopName = viewModel::stopName,
                            onClick = { onOpenRoute(card.id) },
                        )
                    }
                }
            }
        }

        if (state.editing != null) {
            EndpointPicker(
                title = if (state.editing == EndpointSide.ORIGIN) "Titik awal" else "Tujuan",
                query = state.query,
                suggestions = state.suggestions,
                favorites = state.favorites,
                onQuery = viewModel::updateQuery,
                onChoose = viewModel::choose,
                onChooseFavorite = viewModel::openFavorite,
                onManageFavorites = viewModel::openFavoritesManager,
                onClose = viewModel::cancelEditing,
            )
        }

        if (state.isManagingFavorites) {
            FavoritesManageScreen(
                favorites = state.favorites,
                onOpen = viewModel::openFavorite,
                onRename = viewModel::requestRenameFavorite,
                onDelete = viewModel::deleteFavorite,
                onClose = viewModel::closeFavoritesManager,
            )
        }
    }
}

@Composable
private fun Header(state: PathfinderUiState) {
    Column {
        Text("SMART ROUTE", color = AccentPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
        Text("Pathfinder", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        state.searchMillis?.takeIf { state.routes.isNotEmpty() && !state.isSearching }?.let {
            Text("${state.routes.size} rute • dihitung di HP dalam $it ms", color = TextSecondary, fontSize = 12.sp)
        }
    }
}

@Composable
private fun EndpointCard(
    origin: RouteEndpoint?,
    destination: RouteEndpoint?,
    onEdit: (EndpointSide) -> Unit,
    onSwap: () -> Unit,
    favoriteButton: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SurfaceCard).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            EndpointRow(OriginDot, "Dari", origin, "Pilih titik awal") { onEdit(EndpointSide.ORIGIN) }
            Box(Modifier.padding(start = 5.dp).width(2.dp).height(10.dp).background(BorderStrong))
            EndpointRow(DestinationDot, "Ke", destination, "Pilih tujuan") { onEdit(EndpointSide.DESTINATION) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            favoriteButton()
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).background(SurfaceChip).clickable(onClick = onSwap),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.SwapVert, contentDescription = "Tukar asal dan tujuan", tint = AccentPrimary)
            }
        }
    }
}

@Composable
private fun EndpointRow(dot: Color, label: String, endpoint: RouteEndpoint?, hint: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(label, color = TextSecondary, fontSize = 11.sp)
            Text(
                endpoint?.let { "${placeIcon(it.type)} ${it.name}" } ?: hint,
                color = if (endpoint == null) TextSecondary else TextPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Jam berangkat: ketuk jam untuk membuka roda pilihan jam & menit (format 24 jam). */
@Composable
private fun DepartureRow(
    state: PathfinderUiState,
    onNow: () -> Unit,
    onPickTime: (Int, Int) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(if (expanded) 180f else 0f, label = "timeArrow")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (expanded) SurfaceCard else Color.Transparent)
            .animateContentSize(),
    ) {
        Row(
            modifier = Modifier.padding(if (expanded) 10.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Chip("Berangkat sekarang", active = state.isDepartNow, onClick = onNow)
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (expanded) AccentPrimary.copy(alpha = 0.18f) else SurfaceChip)
                    .border(1.dp, if (expanded) AccentPrimary else BorderSubtle, RoundedCornerShape(999.dp))
                    .clickable { expanded = !expanded }
                    .padding(start = 14.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "%02d:%02d WIB".format(state.departureHour, state.departureMinute),
                    color = if (expanded) AccentPrimary else TextPrimary,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "Tutup pilihan waktu" else "Pilih waktu berangkat",
                    tint = if (expanded) AccentPrimary else TextSecondary,
                    modifier = Modifier.size(20.dp).rotate(arrowRotation),
                )
            }
        }

        if (expanded) {
            Column(
                Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Jam", color = TextSecondary, fontSize = 12.sp)
                        WheelColumn(
                            count = 24,
                            selected = state.departureHour,
                            onSelected = { onPickTime(it, state.departureMinute) },
                            modifier = Modifier.width(84.dp),
                        )
                    }
                    Text(
                        ":",
                        color = AccentPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 0.dp).padding(top = 16.dp),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Menit", color = TextSecondary, fontSize = 12.sp)
                        WheelColumn(
                            count = 60,
                            selected = state.departureMinute,
                            onSelected = { onPickTime(state.departureHour, it) },
                            modifier = Modifier.width(84.dp),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Selesai",
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AccentPrimary)
                        .clickable { expanded = false }
                        .padding(vertical = 10.dp),
                    color = BgCanvas,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private val WheelItemHeight = 40.dp
private const val WHEEL_VISIBLE_ITEMS = 5

/**
 * Satu kolom roda yang bisa di-scroll (00..count-1). Angka di tengah = pilihan;
 * dilaporkan lewat [onSelected] setelah pengguna selesai menggulir atau mengetuk angka.
 */
@Composable
private fun WheelColumn(
    count: Int,
    selected: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selected)
    val fling = rememberSnapFlingBehavior(lazyListState = listState, snapPosition = SnapPosition.Center)
    val scope = rememberCoroutineScope()
    val currentOnSelected by rememberUpdatedState(onSelected)
    val currentSelected by rememberUpdatedState(selected)

    // Item yang sedang berada di tengah roda.
    val centerIndex by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val center = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index ?: currentSelected
        }
    }

    // Laporkan pilihan hanya setelah pengguna benar-benar menggulir.
    LaunchedEffect(listState) {
        var scrolled = false
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) {
                scrolled = true
            } else if (scrolled) {
                scrolled = false
                if (centerIndex != currentSelected) currentOnSelected(centerIndex)
            }
        }
    }

    // Ikuti perubahan dari luar (mis. tombol "Berangkat sekarang").
    LaunchedEffect(selected) {
        if (!listState.isScrollInProgress && centerIndex != selected) listState.scrollToItem(selected)
    }

    Box(modifier.height(WheelItemHeight * WHEEL_VISIBLE_ITEMS)) {
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(WheelItemHeight)
                .clip(RoundedCornerShape(10.dp))
                .background(AccentPrimary.copy(alpha = 0.15f))
                .border(1.dp, AccentPrimary.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
        )
        LazyColumn(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = WheelItemHeight * (WHEEL_VISIBLE_ITEMS / 2)),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(count) { value ->
                val distance = abs(value - centerIndex)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(WheelItemHeight)
                        .clickable {
                            scope.launch { listState.animateScrollToItem(value) }
                            currentOnSelected(value)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "%02d".format(value),
                        color = if (distance == 0) AccentPrimary else TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (distance == 0) FontWeight.Bold else FontWeight.Normal,
                        fontSize = if (distance == 0) 24.sp else 18.sp,
                        modifier = Modifier.alpha(
                            when (distance) {
                                0 -> 1f
                                1 -> 0.6f
                                else -> 0.3f
                            },
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun Chip(text: String, active: Boolean, onClick: () -> Unit) {
    Text(
        text,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) AccentPrimary.copy(alpha = 0.18f) else SurfaceChip)
            .border(1.dp, if (active) AccentPrimary else BorderSubtle, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        color = if (active) AccentPrimary else TextPrimary,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

/** Catatan di atas hasil saat mode hujan/malam ikut menentukan rute. */
internal fun smartModeNote(rain: Boolean, night: Boolean): String? = when {
    rain && night -> "🌧️🌙 Mode hujan & malam aktif: jalan kaki terbuka dihindari dan hanya layanan " +
        "yang masih beroperasi yang dipakai."
    rain -> "🌧️ Mode hujan aktif: rute dengan jalan kaki terbuka lebih dari 150 m dihindari."
    night -> "🌙 Mode malam aktif: hanya layanan yang masih beroperasi pada jam berangkat."
    else -> null
}

@Composable
private fun InfoBox(text: String, accent: Color) {
    Text(
        text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceCard)
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .padding(14.dp),
        color = if (accent == TextSecondary) TextSecondary else TextPrimary,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    )
}

@Composable
private fun LoadingBox(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SurfaceCard).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), color = AccentPrimary, strokeWidth = 2.dp)
        Spacer(Modifier.width(12.dp))
        Text(text, color = TextSecondary, fontSize = 13.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RouteCardView(
    itinerary: Itinerary,
    selected: Boolean,
    routeInfo: (String) -> RouteInfo?,
    stopName: (String) -> String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) SurfaceCardSelected else SurfaceCard)
            .border(if (selected) 2.dp else 1.dp, if (selected) AccentPrimary else BorderSubtle, shape)
            .clickable(onClick = onClick)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itinerary.badges.forEach { BadgePill(it) }
            }
            if (selected) {
                Text(
                    "✓ Selected",
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(AccentPrimary)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    color = BgCanvas,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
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
        // Akses 0 m (titik awal/tujuan = halte itu sendiri) tidak perlu ditampilkan.
        val legs = itinerary.legs.filter { it.routeId != null || it.distanceKm >= MIN_VISIBLE_ACCESS_KM }
        Spacer(Modifier.height(10.dp))
        StepChain(legs, routeInfo)

        AnimatedVisibility(visible = selected) {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(BorderSubtle))
                legs.forEach { LegRow(it, routeInfo, stopName) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StepChain(legs: List<Leg>, routeInfo: (String) -> RouteInfo?) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        legs.forEachIndexed { index, leg ->
            if (index > 0) {
                Text("›", color = TextSecondary, fontSize = 14.sp, modifier = Modifier.align(Alignment.CenterVertically))
            }
            val route = leg.routeId?.let(routeInfo)
            if (route == null) {
                Text(
                    "${modeIcon(leg.mode)} ${leg.durationMin.roundToInt()}′",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterVertically),
                )
            } else {
                LineBadge(route, leg.mode)
            }
        }
    }
}

@Composable
internal fun LineBadge(route: RouteInfo, mode: String) {
    val color = parseColor(route.colorHex)
    Text(
        "${modeIcon(mode)} ${route.shortCode}",
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color).padding(horizontal = 8.dp, vertical = 3.dp),
        color = if (isLight(color)) Color(0xFF1C1612) else Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}

@Composable
private fun LegRow(leg: Leg, routeInfo: (String) -> RouteInfo?, stopName: (String) -> String) {
    val route = leg.routeId?.let(routeInfo)
    Row {
        Text(modeIcon(leg.mode), fontSize = 18.sp, modifier = Modifier.width(30.dp))
        Column(Modifier.weight(1f)) {
            if (route == null) {
                val verb = if (leg.mode == Modes.DRIVE) "Ojek/kendaraan" else "Jalan kaki"
                Text("$verb ke ${stopName(leg.toStop)}", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    "${formatDuration(leg.durationMin)} • ${formatDistance(leg.distanceKm)}",
                    color = TextSecondary,
                    fontSize = 12.sp,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineBadge(route, leg.mode)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "arah ${route.endTerminus}",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text("Naik di ${stopName(leg.fromStop)}", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                val stops = (leg.stopIds.size - 1).coerceAtLeast(1)
                Text(
                    "Tunggu ±${leg.waitMin.roundToInt()} mnt • $stops pemberhentian • ${formatDuration(leg.rideMin)}",
                    color = TextSecondary,
                    fontSize = 12.sp,
                )
                Text("Turun di ${stopName(leg.toStop)}", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun BadgePill(badge: String) {
    val (label, color) = when (badge) {
        Dedupe.FASTEST -> "⚡ Tercepat" to AccentPrimaryText
        Dedupe.CHEAPEST -> "💰 Termurah" to BadgeCheap
        Dedupe.FEWEST_TRANSFERS -> "🔁 Paling sedikit transit" to BadgeFewest
        Dedupe.LEAST_CROWDED -> "🧘 Paling lengang" to BadgeCrowd
        else -> badge to TextSecondary
    }
    Text(
        label,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun EndpointPicker(
    title: String,
    query: String,
    suggestions: List<RouteEndpoint>,
    favorites: List<FavoriteRoute>,
    onQuery: (String) -> Unit,
    onChoose: (RouteEndpoint) -> Unit,
    onChooseFavorite: (FavoriteRoute) -> Unit,
    onManageFavorites: () -> Unit,
    onClose: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(Modifier.fillMaxSize().background(BgCanvas).statusBarsPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Kembali",
                tint = TextPrimary,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(8.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(title, color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            placeholder = { Text("Cari stasiun atau halte…", color = TextSecondary) },
            singleLine = true,
            trailingIcon = {
                if (query.isNotEmpty()) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Hapus",
                        tint = TextSecondary,
                        modifier = Modifier.clickable { onQuery("") },
                    )
                }
            },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedBorderColor = AccentPrimary,
                unfocusedBorderColor = BorderStrong,
                cursorColor = AccentPrimary,
                focusedContainerColor = SurfaceCard,
                unfocusedContainerColor = SurfaceCard,
            ),
        )
        Spacer(Modifier.height(8.dp))
        if (query.trim().length >= 2 && suggestions.isEmpty()) {
            Text("Tidak ditemukan.", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
        }
        LazyColumn {
            // Sebelum mengetik: tampilkan rute favorit (isi asal & tujuan sekaligus).
            if (query.isBlank()) {
                item { PickerFavorites(favorites, onChooseFavorite, onManageFavorites) }
            }
            items(suggestions, key = { it.id }) { place ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onChoose(place) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(placeIcon(place.type), fontSize = 18.sp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(place.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (place.type == PlaceType.TRAIN_STATION) "Stasiun" else "Halte",
                            color = TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

private fun placeIcon(type: PlaceType): String = when (type) {
    PlaceType.TRAIN_STATION -> "🚉"
    PlaceType.BUS_STOP -> "🚏"
    PlaceType.RANDOM_POI -> "📍"
}

internal fun modeIcon(mode: String): String = when (mode) {
    Modes.KRL -> "🚆"
    Modes.MRT -> "🚇"
    Modes.LRT, Modes.LRT_JAKARTA -> "🚈"
    Modes.BRT, Modes.METROTRANS -> "🚌"
    Modes.MIKROTRANS -> "🚐"
    Modes.DRIVE -> "🛵"
    else -> "🚶"
}

internal fun formatDuration(minutes: Double): String {
    val total = minutes.roundToInt().coerceAtLeast(1)
    return if (total < 60) "$total mnt" else "${total / 60} j ${total % 60} mnt"
}

private fun formatDistance(km: Double): String =
    if (km < 1) "${(km * 1000).roundToInt()} m" else "%.1f km".format(km)

private val rupiah: NumberFormat = NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID"))

internal fun formatRupiah(idr: Int): String = if (idr == 0) "Gratis" else "Rp${rupiah.format(idr)}"

private fun parseColor(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(if (hex.startsWith("#")) hex else "#$hex"))
} catch (_: IllegalArgumentException) {
    AccentPrimary
}

private fun isLight(color: Color): Boolean = (0.299 * color.red + 0.587 * color.green + 0.114 * color.blue) > 0.7
