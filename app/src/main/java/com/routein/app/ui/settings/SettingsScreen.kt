package com.routein.app.ui.settings

import com.routein.app.ui.theme.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.routein.app.ui.state.OfflineMapStatus
import com.routein.app.ui.state.RouteInUiState
import com.routein.app.ui.state.TransportGroup

@Composable
fun SettingsScreen(
    uiState: RouteInUiState,
    onToggleTransportGroup: (TransportGroup) -> Unit,
    onToggleShowPois: (Boolean) -> Unit,
    onUpdateParallelSpacing: (Float) -> Unit,
    onDownloadOfflineMap: () -> Unit,
    onDeleteOfflineMap: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit = {},
    modifier: Modifier = Modifier
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(BgCanvas)
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Header Block
            Column {
                Text(
                    text = "GENERAL SETTINGS",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = AccentPrimary
                )
                Text(
                    text = "Transit Layers & Display",
                    fontSize = 17.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = TextPrimary,
                    modifier = Modifier.padding(top = 2.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(SurfaceChip)
                )
            }

            // Kartu Tampilan — mode terang / gelap
            AppearanceCard(selected = ThemeState.mode, onSelect = onSetThemeMode)

            // Card 1 — Default Visible Categories
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceCard)
                    .border(1.dp, SurfaceChip, RoundedCornerShape(16.dp))
                    .padding(13.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Default Visible Categories",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )

                    CustomCheckboxRow(
                        label = "🚆 Train Lines (KRL, MRT, LRT)",
                        checked = uiState.visibleGroups.contains(TransportGroup.TRAIN),
                        accentColor = Color(0xFFF43F5E),
                        onToggle = { onToggleTransportGroup(TransportGroup.TRAIN) }
                    )
                    CustomCheckboxRow(
                        label = "🚌 Bus Corridors (Transjakarta, Metrotrans, Minitrans)",
                        checked = uiState.visibleGroups.contains(TransportGroup.BUS),
                        accentColor = Color(0xFF0EA5E9),
                        onToggle = { onToggleTransportGroup(TransportGroup.BUS) }
                    )
                    CustomCheckboxRow(
                        label = "🚐 Van Feeders (Mikrotrans / JakLingko)",
                        checked = uiState.visibleGroups.contains(TransportGroup.VAN),
                        accentColor = Color(0xFF10B981),
                        onToggle = { onToggleTransportGroup(TransportGroup.VAN) }
                    )
                    CustomCheckboxRow(
                        label = "📍 Non-Commuter POIs (Malls, Food, Campus)",
                        checked = uiState.showPois,
                        accentColor = Color(0xFFA855F7),
                        onToggle = { onToggleShowPois(!uiState.showPois) }
                    )
                }
            }

            // Card 2 — Shared Road Parallel Ribbon Spacing
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceCard)
                    .border(1.dp, SurfaceChip, RoundedCornerShape(16.dp))
                    .padding(13.dp)
            ) {
                Column {
                    Text(
                        text = "Shared Road Parallel Ribbon Spacing",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Adjusts side-by-side separation when multiple lines share the same road segment.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    // Value readout row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Current Offset",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(BgBar)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "${String.format("%.1f", uiState.parallelRibbonSpacingDp)} px (Parallel)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = AccentPrimaryText
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Pure Custom Zero-Padding Canvas Slider
                    CustomEmeraldSlider(
                        value = uiState.parallelRibbonSpacingDp,
                        onValueChange = onUpdateParallelSpacing,
                        valueRange = 0.0f..8.0f
                    )
                }
            }

            // Card 3 — Offline Vector Maps
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceCard)
                    .border(1.dp, SurfaceChip, RoundedCornerShape(16.dp))
                    .padding(13.dp)
            ) {
                Column {
                    Text(
                        text = "Offline Vector Maps",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Browse Jabodetabek streets & buildings with zero internet (works with Offline Smart Mode)",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    // Inner status box with 15dp padding on all 4 sides
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(BgBar)
                            .border(1.dp, SurfaceChip, RoundedCornerShape(12.dp))
                            .padding(15.dp)
                    ) {
                        Column {
                            Text(
                                text = "Jabodetabek (DKI, Jabar, Banten)",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))

                            when (val status = uiState.offlineMapStatus) {
                                is OfflineMapStatus.NotDownloaded -> {
                                    Text("Not downloaded • Uses OpenFreeMap online", fontSize = 11.5.sp, color = TextSecondary)
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Box(
                                        modifier = Modifier
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(AccentPrimary)
                                            .clickable { onDownloadOfflineMap() }
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("Download Offline Map", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = OnAccentPrimary)
                                    }
                                }
                                is OfflineMapStatus.Downloading -> {
                                    Text(
                                        text = "Downloading... ${String.format("%.1f", status.downloadedMb)} / ${String.format("%.1f", status.totalMb)} MB (${(status.progress * 100).toInt()}%)",
                                        fontSize = 11.5.sp,
                                        color = AccentPrimary
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    LinearProgressIndicator(
                                        progress = { status.progress },
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                                        color = AccentPrimary,
                                        trackColor = BorderStrong
                                    )
                                }
                                is OfflineMapStatus.Downloaded -> {
                                    Text(
                                        text = "✓ Ready Offline (${String.format("%.1f", status.sizeMb)} MB)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF34D399)
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Box(
                                            modifier = Modifier
                                                .height(38.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(SurfaceChip)
                                                .border(1.dp, BorderStrong, RoundedCornerShape(8.dp))
                                                .clickable { onDownloadOfflineMap() }
                                                .padding(horizontal = 14.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("Re-download", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .height(38.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(0xFFEF4444))
                                                .clickable { onDeleteOfflineMap() }
                                                .padding(horizontal = 14.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text("Delete", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                                        }
                                    }
                                }
                                is OfflineMapStatus.Error -> {
                                    Text("Error: ${status.message}", fontSize = 11.5.sp, color = Color(0xFFEF4444))
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Box(
                                        modifier = Modifier
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(AccentPrimary)
                                            .clickable { onDownloadOfflineMap() }
                                            .padding(horizontal = 14.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("Retry Download", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = OnAccentPrimary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomEmeraldSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>
) {
    val density = LocalDensity.current
    val thumbRadiusPx = remember(density) { with(density) { 8.dp.toPx() } }
    val trackWidthPx = remember(density) { with(density) { 5.dp.toPx() } }

    fun calculateValue(xPx: Float, totalWidthPx: Float): Float {
        val usableWidth = totalWidthPx - 2 * thumbRadiusPx
        if (usableWidth <= 0f) return valueRange.start
        val fraction = ((xPx - thumbRadiusPx) / usableWidth).coerceIn(0f, 1f)
        return valueRange.start + fraction * (valueRange.endInclusive - valueRange.start)
    }

    var componentWidthPx by remember { mutableFloatStateOf(1f) }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .onGloballyPositioned { componentWidthPx = it.size.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(valueRange) {
                detectTapGestures { offset ->
                    onValueChange(calculateValue(offset.x, componentWidthPx))
                }
            }
            .pointerInput(valueRange) {
                detectHorizontalDragGestures { change, _ ->
                    onValueChange(calculateValue(change.position.x, componentWidthPx))
                }
            }
    ) {
        val w = size.width
        val h = size.height
        val centerY = h / 2f

        val trackStart = thumbRadiusPx
        val trackEnd = (w - thumbRadiusPx).coerceAtLeast(trackStart)
        val usableWidth = trackEnd - trackStart

        val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
        val thumbX = trackStart + fraction * usableWidth

        // Inactive Track
        drawLine(
            color = BorderStrong,
            start = Offset(trackStart, centerY),
            end = Offset(trackEnd, centerY),
            strokeWidth = trackWidthPx,
            cap = StrokeCap.Round
        )

        // Active Track
        if (thumbX > trackStart) {
            drawLine(
                color = AccentPrimary,
                start = Offset(trackStart, centerY),
                end = Offset(thumbX, centerY),
                strokeWidth = trackWidthPx,
                cap = StrokeCap.Round
            )
        }

        // Thumb Circle
        drawCircle(
            color = AccentPrimary,
            radius = thumbRadiusPx,
            center = Offset(thumbX, centerY)
        )
    }
}

@Composable
private fun CustomCheckboxRow(
    label: String,
    checked: Boolean,
    accentColor: Color,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggle() },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            color = TextSoft,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )

        // Custom 18dp rounded checkbox on RIGHT
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(18.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (checked) accentColor else BorderStrong)
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

/** Pilihan tampilan: Ikuti sistem / Terang / Gelap. */
@Composable
private fun AppearanceCard(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceCard)
            .border(1.dp, SurfaceChip, RoundedCornerShape(16.dp))
            .padding(13.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(text = "Tampilan", fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = TextPrimary)
            Text(
                text = "Ikuti sistem memakai mode gelap/terang HP kamu.",
                fontSize = 11.5.sp,
                color = TextSecondary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ThemeMode.SYSTEM to "📱 Ikuti sistem",
                    ThemeMode.LIGHT to "☀️ Terang",
                    ThemeMode.DARK to "🌙 Gelap",
                ).forEach { (mode, label) ->
                    val active = mode == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) AccentPrimarySoft else SurfaceChip)
                            .border(1.dp, if (active) AccentPrimary else BorderSubtle, RoundedCornerShape(12.dp))
                            .clickable { onSelect(mode) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) AccentPrimaryText else TextPrimary,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
