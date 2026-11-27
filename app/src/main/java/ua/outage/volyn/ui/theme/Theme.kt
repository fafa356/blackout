package ua.outage.volyn.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

/** Dark-first: true black OLED background, high-contrast accents. */
private val DarkColors = darkColorScheme(
    primary = AccentColor,
    onPrimary = Bg,
    secondary = SoonColor,
    onSecondary = Bg,
    error = OffColor,
    onError = Bg,
    background = Bg,
    onBackground = TextPrimary,
    surface = Surface,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceRaised,
    onSurfaceVariant = TextSecondary,
    outline = LineColor,
)

private val LightColors = lightColorScheme(
    primary = AccentColor,
    onPrimary = LightBg,
    secondary = SoonColor,
    onSecondary = LightBg,
    error = OffColor,
    onError = LightBg,
    background = LightBg,
    onBackground = LightText,
    surface = LightSurface,
    onSurface = LightText,
    surfaceVariant = LightSurface,
    onSurfaceVariant = LightTextSecondary,
    outline = LightLine,
)

@Composable
fun OutageTheme(darkTheme: Boolean = true, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        content = content,
    )
}
