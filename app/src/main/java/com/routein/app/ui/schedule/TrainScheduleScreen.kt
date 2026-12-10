package com.routein.app.ui.schedule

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import com.routein.app.data.transit.TrainDeparture
import com.routein.app.data.transit.TrainSchedules
import com.routein.app.ui.theme.AccentPrimary
import com.routein.app.ui.theme.BgCanvas
import com.routein.app.ui.theme.JetBrainsMono
import com.routein.app.ui.theme.SurfaceCard
import com.routein.app.ui.theme.SurfaceChip
import com.routein.app.ui.theme.TextPrimary
import com.routein.app.ui.theme.TextSecondary

private val LastTrainRose = Color(0xFFF43F5E)

private fun parseColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Gray)

/** Layar jadwal kereta (Blueprint §6.8 SCREEN_SCHEDULE): KRL dari snapshot jadwal terbuka. */
@Composable
fun TrainScheduleScreen(
    state: TrainScheduleState,
    lines: List<ScheduleLine>,
    departures: List<TrainDeparture>,
    onClose: () -> Unit,
    onStation: (String) -> Unit,
    onLine: (String?) -> Unit,
) {
    val stationName = state.stations.firstOrNull { it.id == state.stationId }?.name ?: "Pilih stasiun"
    Column(Modifier.fillMaxSize().background(BgCanvas).statusBarsPadding().navigationBarsPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, end = 16.dp, top = 8.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose),
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = TextPrimary) }
            Column(Modifier.weight(1f)) {
                Text("JADWAL SNAPSHOT", color = AccentPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text("Jadwal Kereta", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            val clock = "%02d:%02d WIB".format(state.nowMinute / 60, state.nowMinute % 60)
            Text(
                clock,
                maxLines = 1,
                fontFamily = JetBrainsMono,
                color = TextPrimary,
                fontSize = 13.sp,
                modifier = Modifier.clip(CircleShape).background(SurfaceChip).padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }

        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            StationPicker(stationName, state.stations, onStation)
            Spacer(Modifier.size(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Semua KRL", state.lineId == null, AccentPrimary) { onLine(null) }
                lines.forEach { line ->
                    Chip(line.name.removePrefix("Commuter Line "), state.lineId == line.id, parseColor(line.colorHex)) { onLine(line.id) }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.data == null) {
                item { Text("Memuat jadwal…", color = TextSecondary) }
            } else if (departures.isEmpty()) {
                item { Text("Tidak ada kereta lagi malam ini dari stasiun ini.", color = TextSecondary) }
            }
            items(departures.take(MAX_ROWS), key = { "${it.trainNo}-${it.time}-${it.lineId}" }) { dep ->
                DepartureRow(dep, TrainSchedules.minutesUntil(dep, state.nowMinute))
            }
            item {
                val source = state.data?.source
                Text(
                    "Snapshot jadwal per ${source?.snapshotDate ?: "-"}, bukan info layanan KAI Commuter terkini; " +
                        "jadwal bisa sudah berubah. ${source?.attribution ?: ""}",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun StationPicker(name: String, stations: List<ScheduleStation>, onStation: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SurfaceCard)
                .clickable { open = true }.padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Stasiun", color = TextSecondary, fontSize = 11.sp)
                Text(name, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = TextPrimary)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.heightIn(max = 420.dp)) {
            stations.forEach { station ->
                DropdownMenuItem(text = { Text(station.name) }, onClick = {
                    open = false
                    onStation(station.id)
                })
            }
        }
    }
}

@Composable
private fun Chip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) Color.White else TextPrimary,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(CircleShape)
            .background(if (selected) color else SurfaceCard)
            .border(2.dp, color.copy(alpha = if (selected) 1f else 0.5f), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    )
}

@Composable
private fun DepartureRow(dep: TrainDeparture, minutesUntil: Int) {
    val accent = if (dep.isLastTrain) LastTrainRose else parseColor(dep.colorHex)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(if (dep.isLastTrain) LastTrainRose.copy(alpha = 0.08f) else SurfaceCard)
            .border(1.dp, accent.copy(alpha = if (dep.isLastTrain) 0.8f else 0.2f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Box(Modifier.size(width = 4.dp, height = 36.dp).clip(CircleShape).background(parseColor(dep.colorHex)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("→ ${dep.destination}", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "KA ${dep.trainNo} · ${dep.lineName.removePrefix("Commuter Line ")}" + if (dep.isLastTrain) " · KERETA TERAKHIR" else "",
                color = if (dep.isLastTrain) LastTrainRose else TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (dep.isLastTrain) FontWeight.Bold else FontWeight.Normal,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(dep.time, fontFamily = JetBrainsMono, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(if (minutesUntil <= 0) "sekarang" else "$minutesUntil mnt", color = TextSecondary, fontSize = 11.sp)
        }
    }
}

private const val MAX_ROWS = 60
