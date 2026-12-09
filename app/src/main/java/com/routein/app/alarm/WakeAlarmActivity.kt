package com.routein.app.alarm

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.routein.app.ui.theme.AccentPrimary
import com.routein.app.ui.theme.BgCanvas
import com.routein.app.ui.theme.OnAccentPrimary
import com.routein.app.ui.theme.RouteInTheme
import com.routein.app.ui.theme.TextPrimary
import com.routein.app.ui.theme.TextSecondary

/**
 * Layar "Bangun!" yang muncul di atas layar kunci saat Sleep Alarm berbunyi
 * (Blueprint §8.3A `WakeAlarmOverlayActivity`). Satu tombol besar untuk mematikan.
 */
class WakeAlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            RouteInTheme {
                val status by SleepAlarmRuntime.status.collectAsState()
                // Alarm sudah dimatikan (dari notifikasi atau aplikasi): tutup layar ini.
                LaunchedEffect(status.ringing) { if (!status.ringing) finish() }

                Box(Modifier.fillMaxSize().background(BgCanvas).padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("⏰", fontSize = 72.sp)
                        Text("Bangun!", color = TextPrimary, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "Sebentar lagi sampai di\n${status.targetName ?: "halte tujuan"}",
                            color = TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                            lineHeight = 30.sp,
                        )
                        status.distanceMeters?.let {
                            Text("${SleepAlarmRules.formatDistance(it)} lagi", color = TextSecondary, fontSize = 16.sp)
                        }
                        Spacer(Modifier.height(36.dp))
                        Text(
                            "Matikan alarm",
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(20.dp))
                                .background(AccentPrimary)
                                .clickable {
                                    SleepAlarmService.stop(this@WakeAlarmActivity)
                                    finish()
                                }
                                .padding(vertical = 22.dp),
                            color = OnAccentPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}
