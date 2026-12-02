package com.routein.app.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** Pilihan tampilan pengguna: ikuti sistem, selalu terang, atau selalu gelap. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Satu set warna antarmuka RouteIn v2 (oranye hangat). */
data class RouteInPalette(
    val bgCanvas: Color,
    val bgBar: Color,
    val surfaceSheet: Color,
    val surfaceCard: Color,
    val surfaceCardSelected: Color,
    val surfaceChip: Color,
    val borderSubtle: Color,
    val borderStrong: Color,
    val accentPrimary: Color,
    val accentPrimaryText: Color,
    val accentPrimarySoft: Color,
    val onAccentPrimary: Color,
    val accentSuccess: Color,
    val accentWarning: Color,
    val accentDanger: Color,
    val textPrimary: Color,
    val textSoft: Color,
    val textSecondary: Color,
    val favoriteGold: Color,
    val badgeCheap: Color,
    val badgeFewest: Color,
    val badgeCrowd: Color,
)

/** Gelap: coklat tua + oranye (sama dengan [data-theme="dark"] di web v2). */
val DarkPalette = RouteInPalette(
    bgCanvas = Color(0xFF120E0B),
    bgBar = Color(0xFF0F0B08),
    surfaceSheet = Color(0xFF1C1612),
    surfaceCard = Color(0xFF231B15),
    surfaceCardSelected = Color(0xFF30231A),
    surfaceChip = Color(0xFF2A211A),
    borderSubtle = Color(0xFF33291F),
    borderStrong = Color(0xFF4A3B31),
    accentPrimary = Color(0xFFFF7A2E),
    accentPrimaryText = Color(0xFFFF9A55),
    accentPrimarySoft = Color(0xFF3A2316),
    onAccentPrimary = Color(0xFF2A1205),
    accentSuccess = Color(0xFF5FC792),
    accentWarning = Color(0xFFF0B45A),
    accentDanger = Color(0xFFF2877D),
    textPrimary = Color(0xFFF6EEE8),
    textSoft = Color(0xFFE3D7CD),
    textSecondary = Color(0xFFB5A99F),
    favoriteGold = Color(0xFFFBBF24),
    badgeCheap = Color(0xFF34D399),
    badgeFewest = Color(0xFFA78BFA),
    badgeCrowd = Color(0xFFFBBF24),
)

/** Terang: krem + oranye (sama dengan :root di web v2). Teks oranye memakai #C2410C agar kontras ≥ 4,5. */
val LightPalette = RouteInPalette(
    bgCanvas = Color(0xFFFBF8F6),
    bgBar = Color(0xFFFFFFFF),
    surfaceSheet = Color(0xFFFFFFFF),
    surfaceCard = Color(0xFFFFFFFF),
    surfaceCardSelected = Color(0xFFFFF0E6),
    surfaceChip = Color(0xFFF4F2F0),
    borderSubtle = Color(0xFFEDE7E2),
    borderStrong = Color(0xFFD9CEC5),
    accentPrimary = Color(0xFFEA5B0C),
    accentPrimaryText = Color(0xFFC2410C),
    accentPrimarySoft = Color(0xFFFFF0E6),
    onAccentPrimary = Color(0xFFFFFFFF),
    accentSuccess = Color(0xFF17794A),
    accentWarning = Color(0xFFA15C00),
    accentDanger = Color(0xFFC81E1E),
    textPrimary = Color(0xFF1C1917),
    textSoft = Color(0xFF3B3430),
    textSecondary = Color(0xFF6B625B),
    favoriteGold = Color(0xFFB45309),
    badgeCheap = Color(0xFF15803D),
    badgeFewest = Color(0xFF6D28D9),
    badgeCrowd = Color(0xFFB45309),
)

/**
 * Status tema aplikasi. Disimpan sebagai snapshot state Compose, jadi setiap layar yang
 * membaca token di bawah otomatis digambar ulang saat mode berganti.
 */
object ThemeState {
    var mode by mutableStateOf(ThemeMode.SYSTEM)
    var systemDark by mutableStateOf(true)

    val isDark: Boolean
        get() = when (mode) {
            ThemeMode.SYSTEM -> systemDark
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }

    val palette: RouteInPalette get() = if (isDark) DarkPalette else LightPalette
}

private val p: RouteInPalette get() = ThemeState.palette

// Permukaan & latar
val BgCanvas: Color get() = p.bgCanvas
val BgBar: Color get() = p.bgBar
val SurfaceSheet: Color get() = p.surfaceSheet
val SurfaceCard: Color get() = p.surfaceCard
val SurfaceCardSelected: Color get() = p.surfaceCardSelected
val SurfaceChip: Color get() = p.surfaceChip
val BorderSubtle: Color get() = p.borderSubtle
val BorderStrong: Color get() = p.borderStrong

// Aksen
val AccentPrimary: Color get() = p.accentPrimary
val AccentSuccess: Color get() = p.accentSuccess
val AccentWarning: Color get() = p.accentWarning
val AccentDanger: Color get() = p.accentDanger

/** Teks/tautan oranye di atas permukaan (lebih terang di gelap, lebih tua di terang). */
val AccentPrimaryText: Color get() = p.accentPrimaryText
val AccentPrimarySoft: Color get() = p.accentPrimarySoft

/** Teks/ikon di atas isian oranye. */
val OnAccentPrimary: Color get() = p.onAccentPrimary

// Teks
val TextPrimary: Color get() = p.textPrimary
val TextSoft: Color get() = p.textSoft
val TextSecondary: Color get() = p.textSecondary

// Favorit & badge kategori rute
val FavoriteGold: Color get() = p.favoriteGold
val BadgeCheap: Color get() = p.badgeCheap
val BadgeFewest: Color get() = p.badgeFewest
val BadgeCrowd: Color get() = p.badgeCrowd

// Transport Groups (sama di kedua tema: warna kategori punya arti)
val GroupTrain = Color(0xFFF43F5E)
val GroupBus = Color(0xFF0EA5E9)
val GroupVan = Color(0xFF10B981)

// Official Operator Brand Colors
val KrlBogor = Color(0xFFEC2329)
val KrlCikarang = Color(0xFF26BAED)
val KrlRangkasbitung = Color(0xFF99CA3E)
val KrlTangerang = Color(0xFFC25F28)
val KrlTanjungPriok = Color(0xFFEF509A)

val MrtNorthSouth = Color(0xFF0072BC)
val LrtCibubur = Color(0xFFE11D48)
val LrtBekasi = Color(0xFF10B981)
val LrtJakarta = Color(0xFFF59E0B)

val TransjakartaMetro = Color(0xFFE77721)
val TransjakartaMini = Color(0xFF38BDF8)
val TransjakartaMikro = Color(0xFF10B981)

// Traffic Density Flow
val TrafficSmooth = Color(0xFF38BDF8)
val TrafficMinorJam = Color(0xFFF97316)
val TrafficSevereJam = Color(0xFFEF4444)
