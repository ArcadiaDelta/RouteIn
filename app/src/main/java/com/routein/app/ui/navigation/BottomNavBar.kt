package com.routein.app.ui.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.routein.app.ui.state.MainTab

val IconMapOutline: ImageVector = ImageVector.Builder(
    name = "MapOutline",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).path(
    stroke = androidx.compose.ui.graphics.SolidColor(Color.White),
    strokeLineWidth = 1.75f,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round
) {
    moveTo(3f, 6f)
    lineTo(9f, 3f)
    lineTo(15f, 6f)
    lineTo(21f, 3f)
    lineTo(21f, 18f)
    lineTo(15f, 21f)
    lineTo(9f, 18f)
    lineTo(3f, 21f)
    close()
    moveTo(9f, 3f)
    lineTo(9f, 18f)
    moveTo(15f, 6f)
    lineTo(15f, 21f)
}.build()

val IconNavigationOutline: ImageVector = ImageVector.Builder(
    name = "NavigationOutline",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).path(
    stroke = androidx.compose.ui.graphics.SolidColor(Color.White),
    strokeLineWidth = 1.75f,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round
) {
    moveTo(3f, 11f)
    lineTo(22f, 2f)
    lineTo(13f, 21f)
    lineTo(11f, 13f)
    close()
}.build()

val IconBellOutline: ImageVector = ImageVector.Builder(
    name = "BellOutline",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).path(
    stroke = androidx.compose.ui.graphics.SolidColor(Color.White),
    strokeLineWidth = 1.75f,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round
) {
    moveTo(18f, 8f)
    curveTo(18f, 4.686f, 15.314f, 2f, 12f, 2f)
    curveTo(8.686f, 2f, 6f, 4.686f, 6f, 8f)
    curveTo(6f, 15f, 3f, 17f, 3f, 17f)
    horizontalLineTo(21f)
    curveTo(21f, 17f, 18f, 15f, 18f, 8f)
    close()
    moveTo(13.73f, 21f)
    curveTo(13.3f, 21.6f, 12.68f, 22f, 12f, 22f)
    curveTo(11.32f, 22f, 10.7f, 21.6f, 10.27f, 21f)
}.build()

val IconSlidersOutline: ImageVector = ImageVector.Builder(
    name = "SlidersOutline",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).path(
    stroke = androidx.compose.ui.graphics.SolidColor(Color.White),
    strokeLineWidth = 1.75f,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round
) {
    // Column 1
    moveTo(4f, 21f)
    lineTo(4f, 14f)
    moveTo(4f, 10f)
    lineTo(4f, 3f)
    moveTo(1f, 14f)
    horizontalLineTo(7f)

    // Column 2
    moveTo(12f, 21f)
    lineTo(12f, 12f)
    moveTo(12f, 8f)
    lineTo(12f, 3f)
    moveTo(9f, 8f)
    horizontalLineTo(15f)

    // Column 3
    moveTo(20f, 21f)
    lineTo(20f, 16f)
    moveTo(20f, 12f)
    lineTo(20f, 3f)
    moveTo(17f, 16f)
    horizontalLineTo(23f)
}.build()

@Composable
fun BottomNavBar(
    activeTab: MainTab,
    isSleepAlarmActive: Boolean = false,
    onTabSelected: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(0xFF0B1120))
            .navigationBarsPadding()
    ) {
        // Top 1dp divider
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFF1E293B))
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NavItem(
                label = "Explore",
                icon = IconMapOutline,
                isSelected = activeTab == MainTab.EXPLORE,
                onClick = { onTabSelected(MainTab.EXPLORE) },
                modifier = Modifier.weight(1f)
            )
            NavItem(
                label = "Pathfinder",
                icon = IconNavigationOutline,
                isSelected = activeTab == MainTab.PATHFINDER,
                onClick = { onTabSelected(MainTab.PATHFINDER) },
                modifier = Modifier.weight(1f)
            )
            NavItem(
                label = "Sleep Alarm",
                icon = IconBellOutline,
                isSelected = activeTab == MainTab.SLEEP_ALARM,
                showBadge = isSleepAlarmActive,
                onClick = { onTabSelected(MainTab.SLEEP_ALARM) },
                modifier = Modifier.weight(1f)
            )
            NavItem(
                label = "Settings",
                icon = IconSlidersOutline,
                isSelected = activeTab == MainTab.SETTINGS,
                onClick = { onTabSelected(MainTab.SETTINGS) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun NavItem(
    label: String,
    icon: ImageVector,
    isSelected: Boolean,
    showBadge: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val iconColor = if (isSelected) Color(0xFF38BDF8) else Color(0xFF94A3B8)
    val textColor = if (isSelected) Color(0xFF38BDF8) else Color(0xFF94A3B8)
    val fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .clickable { onClick() }
    ) {
        Box {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconColor,
                modifier = Modifier.size(22.dp)
            )
            if (showBadge) {
                Box(
                    modifier = Modifier
                        .offset(x = 2.dp, y = (-2).dp)
                        .size(7.5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF34D399))
                        .align(Alignment.TopEnd)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = fontWeight,
            color = textColor
        )
    }
}