package com.routein.app.nfc

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.routein.app.ui.theme.AccentDanger
import com.routein.app.ui.theme.AccentPrimary
import com.routein.app.ui.theme.AccentSuccess
import com.routein.app.ui.theme.AccentWarning
import com.routein.app.ui.theme.BgCanvas
import com.routein.app.ui.theme.JetBrainsMono
import com.routein.app.ui.theme.SurfaceCard
import com.routein.app.ui.theme.TextPrimary
import com.routein.app.ui.theme.TextSecondary
import java.text.NumberFormat
import java.util.Locale

private val rupiah = NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID"))

internal fun formatBalance(idr: Long): String = "Rp${rupiah.format(idr)}"

/** Warna kartu (perkiraan warna merek, hanya untuk membedakan). */
private fun cardColors(type: CardType?): List<Color> = when (type) {
    CardType.MANDIRI_EMONEY -> listOf(Color(0xFF003D79), Color(0xFF0A66C2))
    CardType.BNI_TAPCASH -> listOf(Color(0xFFD9560F), Color(0xFF00757A))
    CardType.BRI_BRIZZI -> listOf(Color(0xFF00529C), Color(0xFF2E86DE))
    CardType.BCA_FLAZZ -> listOf(Color(0xFF0060AF), Color(0xFF34A0E8))
    CardType.DKI_JAKCARD -> listOf(Color(0xFFB71C1C), Color(0xFFE65100))
    CardType.KAI_KMT -> listOf(Color(0xFFC62828), Color(0xFF424242))
    null -> listOf(Color(0xFF6B7280), Color(0xFF9CA3AF))
}

/** Layar cek saldo kartu (Blueprint §6.8 SCREEN_NFC). Hanya membaca, tanpa top-up. */
@Composable
fun NfcBalanceScreen(
    state: NfcUiState,
    routeFareIdr: Int?,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onScanAgain: () -> Unit,
) {
    val reading = (state.status as? NfcStatus.Done)?.reading
    Column(
        Modifier
            .fillMaxSize()
            .background(BgCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 6.dp, end = 16.dp, top = 8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClose),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = TextPrimary)
            }
            Text("Cek Saldo Kartu", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }

        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            CardVisual(reading, state.status)
            StatusPanel(state.status, routeFareIdr, onOpenSettings, onScanAgain)
            RulesPanel()
        }
    }
}

@Composable
private fun CardVisual(reading: CardReading?, status: NfcStatus) {
    Column(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1.586f) // rasio kartu ISO ID-1
            .clip(RoundedCornerShape(18.dp))
            .background(Brush.linearGradient(cardColors(reading?.type)))
            .padding(20.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(reading?.type?.displayName ?: "Kartu transit", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(reading?.type?.issuer ?: "e-Money · TapCash · Brizzi · Flazz · JakCard · KMT", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
            }
            Icon(Icons.Filled.Contactless, contentDescription = null, tint = Color.White, modifier = Modifier.size(32.dp))
        }
        Column {
            Text("Saldo", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
            Text(
                text = when {
                    reading?.balanceIdr != null -> formatBalance(reading.balanceIdr)
                    reading != null -> "Tidak terbaca"
                    status is NfcStatus.Reading -> "Membaca…"
                    else -> "Rp —"
                },
                color = Color.White,
                fontSize = 32.sp,
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun StatusPanel(
    status: NfcStatus,
    routeFareIdr: Int?,
    onOpenSettings: () -> Unit,
    onScanAgain: () -> Unit,
) {
    when (status) {
        NfcStatus.Unsupported -> Banner("HP ini tidak punya NFC, jadi saldo kartu tidak bisa dibaca di sini.", AccentWarning)
        NfcStatus.Disabled -> Banner("NFC sedang mati. Nyalakan NFC untuk membaca kartu.", AccentWarning, "Buka pengaturan NFC", onOpenSettings)
        NfcStatus.Waiting -> Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SurfaceCard).padding(16.dp),
        ) {
            Icon(Icons.Filled.Contactless, contentDescription = null, tint = AccentPrimary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.size(12.dp))
            Text(
                "Tempelkan kartu di bagian belakang HP dan tahan sampai saldo muncul.",
                color = TextPrimary,
                fontSize = 14.sp,
            )
        }
        NfcStatus.Reading -> Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SurfaceCard).padding(16.dp),
        ) {
            CircularProgressIndicator(color = AccentPrimary, strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
            Spacer(Modifier.size(12.dp))
            Text("Membaca kartu… jangan dilepas.", color = TextPrimary, fontSize = 14.sp)
        }
        is NfcStatus.Failed -> Banner(status.message, AccentDanger, "Coba lagi", onScanAgain)
        is NfcStatus.Done -> {
            val reading = status.reading
            val (text, color) = when (GateCheck.status(reading.balanceIdr, routeFareIdr)) {
                GateStatus.OK -> (
                    if (routeFareIdr != null) "Saldo cukup untuk rute yang dipilih (${formatBalance(routeFareIdr.toLong())})."
                    else "Saldo cukup untuk masuk gerbang (minimal Rp5.000)."
                    ) to AccentSuccess
                GateStatus.BELOW_MINIMUM -> "Saldo di bawah Rp5.000: gerbang KRL/Transjakarta akan menolak. Isi ulang dulu." to AccentDanger
                GateStatus.NOT_ENOUGH_FOR_ROUTE ->
                    "Saldo kurang untuk tarif rute yang dipilih (${formatBalance(routeFareIdr!!.toLong())}). Isi ulang dulu." to AccentDanger
                GateStatus.UNKNOWN -> (reading.note ?: "Jenis kartu dikenali, tetapi saldonya tidak bisa dibaca.") to AccentWarning
            }
            Banner(text, color, "Baca kartu lain", onScanAgain)
        }
    }
}

@Composable
private fun Banner(text: String, accent: Color, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceCard)
            .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
            .padding(16.dp),
    ) {
        Text(text, color = TextPrimary, fontSize = 14.sp, lineHeight = 20.sp)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                action,
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun RulesPanel() {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SurfaceCard).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Aturan gerbang", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        listOf(
            "Saldo minimal Rp5.000 untuk tap-in di gerbang.",
            "Transjakarta: tarif tetap, dipotong saat tap-in.",
            "KRL, MRT, dan LRT: tarif sesuai jarak, dipotong saat tap-out.",
            "RouteIn hanya membaca saldo; isi ulang lewat aplikasi bank atau loket.",
        ).forEach { Text("• $it", color = TextSecondary, fontSize = 13.sp, lineHeight = 18.sp) }
    }
}
