package com.routein.app.ui.alarm

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import com.routein.app.alarm.SleepAlarmConfig
import com.routein.app.alarm.SleepAlarmRules
import com.routein.app.alarm.SleepAlarmStatus
import com.routein.app.ui.state.AlarmMode
import com.routein.app.ui.theme.*
import kotlin.math.roundToInt

/** Layar 3: Sleep Alarm (Blueprint §6.6). */
@Composable
fun SleepAlarmScreen(
    modifier: Modifier = Modifier,
    viewModel: SleepAlarmViewModel = viewModel(),
) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsState()
    val status by viewModel.status.collectAsState()
    val picker by viewModel.picker.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    var dndGranted by remember { mutableStateOf(isDndGranted(context)) }

    // Cek ulang izin DND setiap kembali dari Pengaturan.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) dndGranted = isDndGranted(context) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val permissions = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray()
    }
    val requestForAlarm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val location = result[Manifest.permission.ACCESS_FINE_LOCATION] == true || result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (location) {
            message = null
            viewModel.turnOn()
        } else {
            message = "Izin lokasi diperlukan supaya alarm tahu kapan kamu mendekati halte tujuan."
        }
    }
    val requestForTest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        viewModel.testAlarm()
    }
    val ringtonePicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = result.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            viewModel.setRingtone(uri?.toString())
        }
    }

    Box(modifier.fillMaxSize().background(BgCanvas)) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column {
                Text("SLEEP ALARM", color = AccentPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                Text("Bangunkan sebelum turun", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Alarm berbunyi saat kamu masuk radius di sekitar halte tujuan, walau layar terkunci.",
                    color = TextSecondary,
                    fontSize = 13.sp,
                )
            }

            MasterCard(
                config = config,
                status = status,
                onToggle = { on ->
                    when {
                        !on -> viewModel.turnOff()
                        !config.hasTarget -> message = "Pilih halte tujuan dulu."
                        hasLocationPermission(context) && hasNotificationPermission(context) -> viewModel.turnOn()
                        else -> requestForAlarm.launch(permissions)
                    }
                },
                onStopRinging = viewModel::stopRinging,
            )
            message?.let { Notice(it) }

            SettingCard("Halte tujuan") {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = viewModel::openPicker).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (config.hasTarget) "🔔" else "📍", fontSize = 20.sp)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        config.targetName ?: "Pilih stasiun atau halte…",
                        color = if (config.hasTarget) TextPrimary else TextSecondary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("Ganti", color = AccentPrimaryText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            SettingCard("Radius pemicu", value = SleepAlarmRules.formatDistance(config.radiusMeters.toDouble())) {
                var radius by remember(config.radiusMeters) { mutableFloatStateOf(config.radiusMeters.toFloat()) }
                Slider(
                    value = radius,
                    onValueChange = { radius = it },
                    onValueChangeFinished = { viewModel.setRadius(radius.roundToInt()) },
                    valueRange = SleepAlarmRules.MIN_RADIUS_M.toFloat()..SleepAlarmRules.MAX_RADIUS_M.toFloat(),
                    steps = (SleepAlarmRules.MAX_RADIUS_M - SleepAlarmRules.MIN_RADIUS_M) / SleepAlarmRules.RADIUS_STEP_M - 1,
                    colors = sliderColors(),
                )
                Text("Semakin cepat kendaraannya, semakin besar radius yang aman (KRL ±750 m).", color = TextSecondary, fontSize = 12.sp)
            }

            SettingCard("Mode alarm") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AlarmMode.SOUND_ONLY to "🔊 Bunyi", AlarmMode.VIBRATE_ONLY to "📳 Getar", AlarmMode.BOTH to "🔊📳 Keduanya")
                        .forEach { (mode, label) -> ModeChip(label, mode == config.mode, Modifier.weight(1f)) { viewModel.setMode(mode) } }
                }
            }

            if (SleepAlarmRules.playsSound(config.mode)) {
                SettingCard("Volume alarm", value = "${config.volumePercent}%") {
                    var volume by remember(config.volumePercent) { mutableFloatStateOf(config.volumePercent.toFloat()) }
                    Slider(
                        value = volume,
                        onValueChange = { volume = it },
                        onValueChangeFinished = { viewModel.setVolume(volume.roundToInt()) },
                        valueRange = SleepAlarmRules.MIN_VOLUME_PERCENT.toFloat()..SleepAlarmRules.MAX_VOLUME_PERCENT.toFloat(),
                        colors = sliderColors(),
                    )
                }

                SettingCard("Nada alarm") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            ringtoneTitle(context, config.ringtoneUri),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "Ganti",
                            color = AccentPrimaryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable {
                                ringtonePicker.launch(
                                    Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Nada Sleep Alarm")
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                        .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, config.ringtoneUri?.let(Uri::parse)),
                                )
                            }.padding(8.dp),
                        )
                    }
                }

                SettingCard("Mode senyap & Jangan Ganggu") {
                    Text(
                        if (dndGranted) "✓ Diizinkan: alarm tetap berbunyi walau HP dalam mode senyap atau Jangan Ganggu."
                        else "Belum diizinkan: saat HP dalam mode Jangan Ganggu, alarm mungkin hanya bergetar.",
                        color = if (dndGranted) AccentSuccess else TextSecondary,
                        fontSize = 13.sp,
                    )
                    if (!dndGranted) {
                        Spacer(Modifier.height(8.dp))
                        PillButton("Beri izin") { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                    }
                }
            }

            PillButton(if (status.ringing) "Matikan alarm" else "▶ Tes alarm sekarang", filled = false, modifier = Modifier.fillMaxWidth()) {
                when {
                    status.ringing -> viewModel.stopRinging()
                    hasNotificationPermission(context) -> viewModel.testAlarm()
                    else -> requestForTest.launch(permissions)
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (picker.open) {
            TargetPicker(
                state = picker,
                onQuery = viewModel::updateQuery,
                onChoose = viewModel::choose,
                onClose = viewModel::closePicker,
            )
        }
    }
}

@Composable
private fun MasterCard(config: SleepAlarmConfig, status: SleepAlarmStatus, onToggle: (Boolean) -> Unit, onStopRinging: () -> Unit) {
    val active = status.monitoring || status.ringing
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (active) AccentPrimarySoft else SurfaceCard)
            .border(if (active) 2.dp else 1.dp, if (active) AccentPrimary else BorderSubtle, shape)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Sleep Alarm", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    when {
                        status.ringing -> "Berbunyi! Sebentar lagi sampai di ${status.targetName ?: config.targetName}"
                        status.monitoring && status.distanceMeters != null ->
                            "Memantau GPS · ${SleepAlarmRules.formatDistance(status.distanceMeters)} lagi ke ${config.targetName}"
                        status.monitoring -> "Memantau GPS · menunggu posisi…"
                        !config.hasTarget -> "Pilih halte tujuan untuk menyalakan alarm"
                        else -> "Mati"
                    },
                    color = if (active) AccentPrimaryText else TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Switch(
                checked = config.enabled && active,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = OnAccentPrimary,
                    checkedTrackColor = AccentPrimary,
                    uncheckedThumbColor = TextSecondary,
                    uncheckedTrackColor = SurfaceChip,
                    uncheckedBorderColor = BorderStrong,
                ),
            )
        }
        if (active && config.hasTarget) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Tujuan", config.targetName ?: "-", Modifier.weight(1.4f))
                Stat("Radius", SleepAlarmRules.formatDistance(config.radiusMeters.toDouble()), Modifier.weight(1f))
                Stat("Jarak", status.distanceMeters?.let(SleepAlarmRules::formatDistance) ?: "…", Modifier.weight(1f))
            }
        }
        if (status.ringing) {
            Spacer(Modifier.height(12.dp))
            PillButton("Matikan alarm", modifier = Modifier.fillMaxWidth(), onClick = onStopRinging)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(SurfaceCard).padding(10.dp)) {
        Text(label, color = TextSecondary, fontSize = 11.sp)
        Text(value, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SettingCard(title: String, value: String? = null, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(SurfaceCard)
            .border(1.dp, BorderSubtle, RoundedCornerShape(16.dp)).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            value?.let { Text(it, color = AccentPrimaryText, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun ModeChip(label: String, active: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(12.dp))
            .background(if (active) AccentPrimarySoft else SurfaceChip)
            .border(1.dp, if (active) AccentPrimary else BorderSubtle, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (active) AccentPrimaryText else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun PillButton(label: String, filled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        label,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (filled) AccentPrimary else AccentPrimarySoft)
            .border(1.dp, AccentPrimary, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        color = if (filled) OnAccentPrimary else AccentPrimaryText,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(SurfaceCard)
            .border(1.dp, AccentWarning.copy(alpha = 0.6f), RoundedCornerShape(12.dp)).padding(12.dp),
        color = TextPrimary,
        fontSize = 13.sp,
    )
}

@Composable
private fun sliderColors() = SliderDefaults.colors(
    thumbColor = AccentPrimary,
    activeTrackColor = AccentPrimary,
    inactiveTrackColor = SurfaceChip,
    activeTickColor = Color.Transparent,
    inactiveTickColor = Color.Transparent,
)

/** Pilih halte tujuan dari data transit (stasiun dulu, lalu halte). */
@Composable
private fun TargetPicker(state: AlarmPickerState, onQuery: (String) -> Unit, onChoose: (AlarmPlace) -> Unit, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize().background(BgCanvas).statusBarsPadding().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = TextPrimary,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(8.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text("Halte tujuan alarm", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = state.query,
            onValueChange = onQuery,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            placeholder = { Text("Cari stasiun atau halte…", color = TextSecondary) },
            singleLine = true,
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    Icon(Icons.Filled.Close, contentDescription = "Hapus", tint = TextSecondary, modifier = Modifier.clickable { onQuery("") })
                }
            },
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary,
                focusedBorderColor = AccentPrimary, unfocusedBorderColor = BorderStrong, cursorColor = AccentPrimary,
                focusedContainerColor = SurfaceCard, unfocusedContainerColor = SurfaceCard,
            ),
        )
        if (state.loading) Text("Memuat data halte…", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
        if (state.query.trim().length >= 2 && state.suggestions.isEmpty() && !state.loading) {
            Text("Tidak ditemukan.", color = TextSecondary, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
        }
        LazyColumn {
            items(state.suggestions, key = { it.id }) { place ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onChoose(place) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (place.isStation) "🚉" else "🚏", fontSize = 18.sp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(place.name, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(if (place.isStation) "Stasiun" else "Halte", color = TextSecondary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

private fun hasLocationPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

private fun hasNotificationPermission(context: Context) =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun isDndGranted(context: Context) =
    context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted

private fun ringtoneTitle(context: Context, uri: String?): String {
    val parsed = uri?.let(Uri::parse) ?: RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
    val title = parsed?.let { runCatching { RingtoneManager.getRingtone(context, it)?.getTitle(context) }.getOrNull() }
    return if (uri == null) "Bawaan HP${title?.let { " · $it" } ?: ""}" else title ?: "Nada pilihan"
}
