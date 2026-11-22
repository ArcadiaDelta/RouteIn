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
import androidx.compose.material.icons.filled.CreditCard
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
    modifier: Modifier = Modifier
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
                .background(Color(0xFF0D1321))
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
                                color = Color(0xFF020617)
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
                            .background(Color(0xFF162032))
                            .border(1.dp, Color(0xFF334155), CircleShape)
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
                                    .background(Color(0xFF0EA5E9).copy(alpha = 0.2f))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Search",
                                    tint = Color(0xFF38BDF8),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Search lines, stations, bus stops...",
                                fontSize = 13.5.sp,
                                color = Color(0xFFCBD5E1),
                                modifier = Modifier.weight(1f)
                            )

                            if (uiState.focusedRoute != null) {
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
                                    .background(Color(0xFF1E293B))
                                    .border(1.dp, Color(0xFF818CF8).copy(alpha = 0.5f), CircleShape)
                                    .clickable { onNfcClick() }
                                    .padding(horizontal = 11.dp, vertical = 6.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.CreditCard,
                                        contentDescription = "NFC",
                                        tint = Color(0xFFA5B4FC),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (uiState.nfcCardBalanceIdr != null) "${uiState.nfcCardBalanceIdr / 1000}k" else "NFC",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFA5B4FC)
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
                                .background(Color(0xFF162032))
                                .border(1.dp, if (isJabodetabek) Color(0xFF0EA5E9) else Color(0xFF334155), CircleShape)
                                .clickable { onRegionSelect(ProvinceRegion.JABODETABEK) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.LocationOn,
                                    contentDescription = null,
                                    tint = if (isJabodetabek) Color(0xFF38BDF8) else Color(0xFFCBD5E1),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Jabodetabek",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isJabodetabek) Color(0xFF38BDF8) else Color(0xFFCBD5E1)
                                )
                            }
                        }

                        val isYogya = uiState.provinceRegion == ProvinceRegion.YOGYA_SOLO
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFF162032))
                                .border(1.dp, if (isYogya) Color(0xFF0EA5E9) else Color(0xFF334155), CircleShape)
                                .clickable { onRegionSelect(ProvinceRegion.YOGYA_SOLO) }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Yogya–Solo",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isYogya) Color(0xFF38BDF8) else Color(0xFFCBD5E1)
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
                                .background(Color(0xFF121C2E))
                                .border(1.dp, Color(0xFF0EA5E9).copy(alpha = 0.6f), RoundedCornerShape(16.dp))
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
                        .background(Color(0xFF111927))
                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(16.dp))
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
                            color = Color(0xFF94A3B8)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color(0xFF1E293B))
                        )

                        SmartModeRow("🌧️", "Rain", uiState.smartModes.rainEnabled, Color(0xFF0EA5E9), onToggleSmartModeRain)
                        SmartModeRow("🌙", "Night", uiState.smartModes.nightAmariEnabled, Color(0xFF6366F1), onToggleSmartModeNight)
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
                                    .background(Color(0xFF162032))
                                    .border(1.dp, Color(0xFF475569), CircleShape)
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

                                    // South Diamond Half (Slate #94A3B8)
                                    val southPath = Path().apply {
                                        moveTo(w / 2f, h)
                                        lineTo(w, h / 2f)
                                        lineTo(0f, h / 2f)
                                        close()
                                    }
                                    drawPath(southPath, Color(0xFF94A3B8))

                                    // Center Pivot Dot (3.5dp)
                                    drawCircle(
                                        color = Color(0xFF162032),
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
                                .background(Color(0xFF162032))
                                .border(1.dp, Color(0xFF475569), CircleShape)
                                .clickable { /* Centering handled by map */ }
                        ) {
                            Icon(
                                imageVector = Icons.Default.MyLocation,
                                contentDescription = "GPS",
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // Solid Commuter Network Sheet
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                            .background(Color(0xFF0F172A))
                            .border(1.dp, Color(0xFF1E293B), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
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
                                        color = Color.White
                                    )
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = "Toggle active transit layers on the map",
                                        fontSize = 11.sp,
                                        color = Color(0xFF94A3B8)
                                    )
                                }

                                // Train Schedule Pill
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color(0xFF1E293B))
                                        .border(1.dp, Color(0xFF0EA5E9).copy(alpha = 0.4f), CircleShape)
                                        .clickable { onScheduleClick() }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Default.CalendarMonth,
                                            contentDescription = null,
                                            tint = Color(0xFF38BDF8),
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Train Schedule",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFF7DD3FC)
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
    onCheckedChange: (Boolean) -> Unit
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
            Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE2E8F0))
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
                .background(if (checked) activeColor else Color(0xFF334155))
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
            .background(Color(0xFF1E293B))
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
                    Text(title, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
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
            Text(sub, fontSize = 10.sp, color = Color(0xFFCBD5E1))
        }
    }
}