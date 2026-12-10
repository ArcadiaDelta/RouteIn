package com.routein.app.ui.explore

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.routein.app.search.SearchEntry
import com.routein.app.search.SearchEntryType
import com.routein.app.ui.state.*
import com.routein.app.ui.theme.*
import java.io.File
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExploreMapScreen(
    uiState: RouteInUiState,
    offlineMapFile: File?,
    onSearchClick: () -> Unit,
    onNfcClick: () -> Unit,
    onScheduleClick: () -> Unit,
    onRegionSelect: (ProvinceRegion) -> Unit,
    onToggleSmartModeRain: (Boolean) -> Unit,
    onToggleSmartModeNight: (Boolean) -> Unit,
    onToggleSmartModeOffline: (Boolean) -> Unit,
    onToggleGroup: (TransportGroup) -> Unit,
    onResetFocus: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier,
    searchSelection: SearchEntry? = null,
    selectionLines: List<SearchEntry> = emptyList(),
    selectionDetail: String? = null,
    mapFocus: MapFocus? = null,
    onClearSelection: () -> Unit = {},
    onRouteFrom: (SearchEntry) -> Unit = {},
    onRouteTo: (SearchEntry) -> Unit = {},
) {
    val isIsolateBarVisible = uiState.focusedRoute != null
    val smartModesTopPosition by animateDpAsState(
        targetValue = if (isIsolateBarVisible) 184.dp else 102.dp,
        label = "smartModesTop"
    )

    var cameraBearing by remember { mutableFloatStateOf(0f) }
    var resetBearingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(BgCanvas)
                .statusBarsPadding()
        ) {
            // 1. Offline Banner
            if (uiState.smartModes.offlineModeEnabled) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF451A03))
                        .border(1.dp, Color(0xFFF59E0B))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.WifiOff,
                                contentDescription = "Offline",
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Offline Cache: Room DB routes & schedules active",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFDE68A)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFFBBF24))
                                .clickable { onScheduleClick() }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Schedule",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF120E0B)
                            )
                        }
                    }
                }
            }

            // 2. Map Viewport Box
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                ExploreMapContainer(
                    modifier = Modifier.fillMaxSize(),
                    isOfflineMode = uiState.smartModes.offlineModeEnabled,
                    offlineMapFile = offlineMapFile,
                    parallelRibbonSpacingDp = uiState.parallelRibbonSpacingDp,
                    focus = mapFocus,
                    bottomInsetDp = if (searchSelection != null) 190f else 0f,
                    onCameraMove = { bearing -> cameraBearing = bearing },
                    onMapReady = { _, resetAction -> resetBearingAction = resetAction }
                )

                // Top Floating Controls Stack
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Search Bar Pill (50dp tall)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(CircleShape)
                            .background(SurfaceCard)
                            .border(1.dp, BorderStrong, CircleShape)
                            .clickable { onSearchClick() }
                            .padding(horizontal = 13.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(AccentPrimary.copy(alpha = 0.2f))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search",
                                    tint = AccentPrimary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = searchSelection?.name ?: "Cari stasiun, halte, atau jalur",
                                fontSize = 13.5.sp,
                                fontWeight = if (searchSelection != null) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (searchSelection != null) TextPrimary else TextSoft,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )

                            if (searchSelection != null) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .clickable { onClearSelection() }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Hapus pilihan",
                                        tint = TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))
                            } else if (uiState.focusedRoute != null) {
                                Text(
                                    text = "Reset",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentDanger,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(AccentDanger.copy(alpha = 0.15f))
                                        .clickable { onResetFocus() }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }

                            // Slim NFC Card Pill
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(SurfaceChip)
                                    .border(1.dp, AccentPrimaryText.copy(alpha = 0.5f), CircleShape)
                                    .clickable { onNfcClick() }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.CreditCard,
                                        contentDescription = "NFC",
                                        tint = AccentPrimaryText,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (uiState.nfcCardBalanceIdr != null) "${uiState.nfcCardBalanceIdr / 1000}k" else "NFC",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = AccentPrimaryText
                                    )
                                }
                            }
                        }
                    }

                    // Region Pills Row (~28dp tall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val isJabodetabek = uiState.provinceRegion == ProvinceRegion.JABODETABEK
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(SurfaceCard)
                                .border(1.dp, if (isJabodetabek) AccentPrimary else BorderStrong, CircleShape)
                                .clickable { onRegionSelect(ProvinceRegion.JABODETABEK) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = null,
                                    tint = if (isJabodetabek) AccentPrimary else TextSoft,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Jabodetabek",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isJabodetabek) AccentPrimary else TextSoft
                                )
                            }
                        }

                        val isYogya = uiState.provinceRegion == ProvinceRegion.YOGYA_SOLO
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(SurfaceCard)
                                .border(1.dp, if (isYogya) AccentPrimary else BorderStrong, CircleShape)
                                .clickable { onRegionSelect(ProvinceRegion.YOGYA_SOLO) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Yogya–Solo",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isYogya) AccentPrimary else TextSoft
                            )
                        }
                    }

                    // Isolate Highlight Bar
                    if (uiState.focusedRoute != null) {
                        val route = uiState.focusedRoute
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(SurfaceCard)
                                .border(1.dp, AccentPrimary.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .background(Color(android.graphics.Color.parseColor(route.colorHex)), CircleShape)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(route.name, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                    Text("${route.subType} • ${route.startTerminus} ↔ ${route.endTerminus}", fontSize = 10.5.sp, color = TextSecondary)
                                    Text("${route.operatingHours} • ${route.fareLabel}", fontSize = 10.5.sp, color = AccentSuccess)
                                }
                                Text(
                                    text = "Show All",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = AccentPrimary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(SurfaceChip)
                                        .clickable { onResetFocus() }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Right SMART MODES Dock (width 112dp, padding 9dp/11dp, spacedBy 6dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = smartModesTopPosition, end = 8.dp)
                        .width(112.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceSheet)
                        .border(1.dp, BorderStrong, RoundedCornerShape(16.dp))
                        .padding(horizontal = 9.dp, vertical = 11.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "SMART MODES",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.8.sp,
                            color = TextSecondary
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(SurfaceChip)
                        )

                        SmartModeRow(
                            "🌧️", "Rain", uiState.smartModes.rainEnabled, Color(0xFF0EA5E9), onToggleSmartModeRain,
                            auto = uiState.smartModes.rainAutoDetected,
                        )
                        SmartModeRow(
                            "🌙", "Night", uiState.smartModes.nightAmariEnabled, Color(0xFF6366F1), onToggleSmartModeNight,
                            auto = uiState.smartModes.nightAutoDetected,
                        )
                        SmartModeRow("📵", "Offline", uiState.smartModes.offlineModeEnabled, Color(0xFFF59E0B), onToggleSmartModeOffline)
                    }
                }

                // Bottom Stack
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    // FAB Stack (Compass FAB + GPS FAB)
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(end = 14.dp, bottom = 12.dp)
                    ) {
                        // Custom Bold Diamond Compass / Reset-North FAB
                        AnimatedVisibility(
                            visible = abs(cameraBearing) > 1f,
                            enter = fadeIn() + scaleIn(),
                            exit = fadeOut() + scaleOut()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(SurfaceCard)
                                    .border(1.dp, BorderStrong, CircleShape)
                                    .clickable { resetBearingAction?.invoke() }
                            ) {
                                Canvas(
                                    modifier = Modifier
                                        .size(width = 12.dp, height = 24.dp)
                                        .graphicsLayer { rotationZ = -cameraBearing }
                                ) {
                                    val w = size.width
                                    val h = size.height

                                    // North Diamond Half (Rose #F43F5E)
                                    val northPath = Path().apply {
                                        moveTo(w / 2f, 0f)
                                        lineTo(w, h / 2f)
                                        lineTo(0f, h / 2f)
                                        close()
                                    }
                                    drawPath(northPath, Color(0xFFF43F5E))

                                    // South Diamond Half (Slate #B5A99F)
                                    val southPath = Path().apply {
                                        moveTo(w / 2f, h)
                                        lineTo(w, h / 2f)
                                        lineTo(0f, h / 2f)
                                        close()
                                    }
                                    drawPath(southPath, TextSecondary)

                                    // Center Pivot Dot (3.5dp)
                                    drawCircle(
                                        color = SurfaceCard,
                                        radius = 1.75.dp.toPx(),
                                        center = Offset(w / 2f, h / 2f)
                                    )
                                }
                            }
                        }

                        // GPS Locator FAB
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(SurfaceCard)
                                .border(1.dp, BorderStrong, CircleShape)
                                .clickable { /* Centering handled by map */ }
                        ) {
                            Icon(
                                imageVector = Icons.Default.MyLocation,
                                contentDescription = "GPS",
                                tint = AccentPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    if (searchSelection != null) {
                        SearchSelectionCard(
                            entry = searchSelection,
                            lines = selectionLines,
                            detail = selectionDetail,
                            onClose = onClearSelection,
                            onRouteFrom = { onRouteFrom(searchSelection) },
                            onRouteTo = { onRouteTo(searchSelection) },
                        )
                    } else
                    // Solid Commuter Network Sheet
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                            .background(SurfaceSheet)
                            .border(1.dp, SurfaceChip, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 18.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Commuter Network",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = TextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "Toggle active transit layers on the map",
                                        fontSize = 11.sp,
                                        color = TextSecondary
                                    )
                                }

                                // Train Schedule Pill
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(SurfaceChip)
                                        .border(1.dp, AccentPrimary.copy(alpha = 0.4f), CircleShape)
                                        .clickable { onScheduleClick() }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.CalendarMonth,
                                            contentDescription = null,
                                            tint = AccentPrimary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Train Schedule",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = AccentPrimaryText
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(14.dp))

                            // 3 Category Cards
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CategoryCard(
                                    emoji = "🚆",
                                    title = "Train",
                                    sub = "KRL • MRT • LRT",
                                    accentColor = Color(0xFFF43F5E),
                                    isSelected = uiState.visibleGroups.contains(TransportGroup.TRAIN),
                                    onToggle = { onToggleGroup(TransportGroup.TRAIN) },
                                    modifier = Modifier.weight(1f)
                                )
                                CategoryCard(
                                    emoji = "🚌",
                                    title = "Bus",
                                    sub = "TJ • Metro • Mini",
                                    accentColor = Color(0xFF0EA5E9),
                                    isSelected = uiState.visibleGroups.contains(TransportGroup.BUS),
                                    onToggle = { onToggleGroup(TransportGroup.BUS) },
                                    modifier = Modifier.weight(1f)
                                )
                                CategoryCard(
                                    emoji = "🚐",
                                    title = "Van",
                                    sub = "Mikrotrans",
                                    accentColor = Color(0xFF10B981),
                                    isSelected = uiState.visibleGroups.contains(TransportGroup.VAN),
                                    onToggle = { onToggleGroup(TransportGroup.VAN) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartModeRow(
    emoji: String,
    label: String,
    checked: Boolean,
    activeColor: Color,
    onCheckedChange: (Boolean) -> Unit,
    /** Deteksi otomatis sedang menyarankan mode ini (hujan terdeteksi / jam malam). */
    auto: Boolean = false,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(emoji, fontSize = 12.sp)
            Spacer(modifier = Modifier.width(3.dp))
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            if (auto) {
                Spacer(modifier = Modifier.width(3.dp))
                Text("auto", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = activeColor)
            }
        }

        // Custom Mini Toggle Switch (30dp x 17dp)
        val thumbOffset by animateDpAsState(
            targetValue = if (checked) 13.dp else 0.dp,
            label = "thumbOffset"
        )
        Box(
            modifier = Modifier
                .width(30.dp)
                .height(17.dp)
                .clip(CircleShape)
                .background(if (checked) activeColor else BorderStrong)
                .clickable { onCheckedChange(!checked) }
                .padding(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun CategoryCard(
    emoji: String,
    title: String,
    sub: String,
    accentColor: Color,
    isSelected: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .alpha(if (isSelected) 1.0f else 0.4f)
            .background(SurfaceChip)
            .border(1.5.dp, accentColor, RoundedCornerShape(16.dp))
            .clickable { onToggle() }
            .padding(horizontal = 11.dp, vertical = 12.dp)
    ) {
        Column(horizontalAlignment = Alignment.Start) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(emoji, fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(title, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = TextPrimary)
                }
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .alpha(if (isSelected) 1.0f else 0.2f)
                        .background(accentColor)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(sub, fontSize = 10.sp, color = TextSoft)
        }
    }
}

/** Kartu hasil pencarian terpilih, menggantikan lembar "Commuter Network" sementara. */
@Composable
private fun SearchSelectionCard(
    entry: SearchEntry,
    lines: List<SearchEntry>,
    detail: String?,
    onClose: () -> Unit,
    onRouteFrom: () -> Unit,
    onRouteTo: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(SurfaceSheet)
            .border(1.dp, SurfaceChip, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .padding(start = 16.dp, end = 12.dp, top = 16.dp, bottom = 18.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            EntryIcon(entry, size = 44)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = entrySubtitle(entry, lines.size), fontSize = 12.sp, color = TextSecondary)
                if (detail != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(text = detail, fontSize = 12.sp, color = AccentSuccess, maxLines = 2)
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { onClose() }
            ) {
                Icon(Icons.Default.Close, contentDescription = "Tutup", tint = TextSecondary, modifier = Modifier.size(20.dp))
            }
        }
        if (lines.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Text("Dilewati", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = TextSecondary)
            Spacer(modifier = Modifier.height(6.dp))
            LineChips(lines, max = 8)
        }
        if (entry.type != SearchEntryType.LINE) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(end = 4.dp)) {
                SelectionButton("Rute dari sini", Icons.Default.NearMe, filled = false, onClick = onRouteFrom, modifier = Modifier.weight(1f))
                SelectionButton("Rute ke sini", Icons.Default.Place, filled = true, onClick = onRouteTo, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SelectionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    filled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(if (filled) AccentPrimary else SurfaceCard)
            .border(1.dp, if (filled) AccentPrimary else BorderStrong, CircleShape)
            .clickable(onClick = onClick)
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) Color.White else AccentPrimary, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (filled) Color.White else TextPrimary)
    }
}
