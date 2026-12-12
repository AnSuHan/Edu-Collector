package com.glorygem.educollector.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * 브랜드 색: 파랑(주색) · 호박(마감 임박·주의, [Amber]) · 초록(신청 완료). 기기 배경화면 색(dynamic color)은 쓰지 않는다 —
 * 상태 색(완료·주의·필요)이 기기마다 달라지면 알아보기 어렵기 때문.
 */
private val Light = lightColorScheme(
    primary = Color(0xFF2F4FD8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE3FF),
    onPrimaryContainer = Color(0xFF0A1A66),
    secondary = Color(0xFF4F5B92),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDEE1F9),
    onSecondaryContainer = Color(0xFF0B154B),
    tertiary = Color(0xFF0F7B5A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCDF3E2),
    onTertiaryContainer = Color(0xFF00382A),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF7F8FC),
    onBackground = Color(0xFF1A1C24),
    surface = Color(0xFFF7F8FC),
    onSurface = Color(0xFF1A1C24),
    surfaceVariant = Color(0xFFE2E5F0),
    onSurfaceVariant = Color(0xFF5A5F70),
    outline = Color(0xFF8A8FA0),
    outlineVariant = Color(0xFFD9DCE6),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEFF1F7),
    surfaceContainerHigh = Color(0xFFE8EAF2),
    surfaceContainerHighest = Color(0xFFE1E4ED),
    inverseSurface = Color(0xFF2E3039),
    inverseOnSurface = Color(0xFFF0F0F8),
    inversePrimary = Color(0xFFB8C4FF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB8C4FF),
    onPrimary = Color(0xFF0F2384),
    primaryContainer = Color(0xFF2A3DA8),
    onPrimaryContainer = Color(0xFFDDE3FF),
    secondary = Color(0xFFC0C6E8),
    onSecondary = Color(0xFF212B5F),
    secondaryContainer = Color(0xFF3A4372),
    onSecondaryContainer = Color(0xFFDEE1F9),
    tertiary = Color(0xFF7FD9B4),
    onTertiary = Color(0xFF003827),
    tertiaryContainer = Color(0xFF00513A),
    onTertiaryContainer = Color(0xFFCDF3E2),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF11131A),
    onBackground = Color(0xFFE3E4EC),
    surface = Color(0xFF11131A),
    onSurface = Color(0xFFE3E4EC),
    surfaceVariant = Color(0xFF43475A),
    onSurfaceVariant = Color(0xFFC3C6D4),
    outline = Color(0xFF8D90A0),
    outlineVariant = Color(0xFF363A4A),
    surfaceContainerLowest = Color(0xFF0C0E14),
    surfaceContainerLow = Color(0xFF1A1C24),
    surfaceContainer = Color(0xFF1E2029),
    surfaceContainerHigh = Color(0xFF282A34),
    surfaceContainerHighest = Color(0xFF33353F),
    inverseSurface = Color(0xFFE3E4EC),
    inverseOnSurface = Color(0xFF2E3039),
    inversePrimary = Color(0xFF2F4FD8),
)

private val Base = Typography()
private val AppTypography = Typography(
    headlineSmall = Base.headlineSmall.copy(fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = Base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = Base.titleMedium.copy(fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    titleSmall = Base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = Base.bodyLarge.copy(lineHeight = 24.sp),
    bodyMedium = Base.bodyMedium.copy(lineHeight = 20.sp),
    bodySmall = Base.bodySmall.copy(lineHeight = 18.sp),
    labelLarge = Base.labelLarge.copy(fontWeight = FontWeight.SemiBold),
    labelMedium = Base.labelMedium.copy(fontWeight = FontWeight.SemiBold),
    labelSmall = Base.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun EduTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}

/** 주의(마감 임박·직접 신청 필요) 색. Material 의 secondary 는 선택 표시에 쓰이므로 따로 둔다. */
object Amber {
    val accent @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFB86B) else Color(0xFFB45309)
    val container @Composable get() = if (isSystemInDarkTheme()) Color(0xFF6B3A00) else Color(0xFFFFE8C7)
    val onContainer @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFFE8C7) else Color(0xFF4A2500)
}
