package com.routein.app.ui.alarm

import com.routein.app.ui.theme.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.routein.app.ui.theme.BgCanvas
import com.routein.app.ui.theme.TextPrimary
import com.routein.app.ui.theme.TextSecondary

@Composable
fun SleepAlarmScreen(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(BgCanvas)
            .padding(16.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("🔔 Sleep Alarm", fontSize = 24.sp, color = TextPrimary)
            Spacer(modifier = Modifier.height(8.dp))
            Text("Geofence Wake-Up Alarm coming in Phase 2", fontSize = 14.sp, color = TextSecondary)
        }
    }
}