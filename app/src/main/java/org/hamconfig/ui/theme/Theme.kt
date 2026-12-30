package org.hamconfig.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFF175C50),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC4EBDD),
    onPrimaryContainer = Color(0xFF073D33),
    secondary = Color(0xFF47635C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCEBE4),
    onSecondaryContainer = Color(0xFF203D34),
    tertiary = Color(0xFF795A21),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEA3),
    onTertiaryContainer = Color(0xFF3D2A00),
    background = Color(0xFFF5F8F6),
    onBackground = Color(0xFF172420),
    surface = Color(0xFFF5F8F6),
    onSurface = Color(0xFF172420),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF0F5F1),
    surfaceContainer = Color(0xFFE8F0EA),
    surfaceContainerHigh = Color(0xFFE2EBE5),
    surfaceContainerHighest = Color(0xFFDCE6E1),
    surfaceVariant = Color(0xFFDCE6E1),
    onSurfaceVariant = Color(0xFF3F5149),
    outline = Color(0xFF6D8076),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9BD6C3),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF145B4D),
    onPrimaryContainer = Color(0xFFC4EBDD),
    secondary = Color(0xFFB8D2C8),
    onSecondary = Color(0xFF233D34),
    secondaryContainer = Color(0xFF344D44),
    onSecondaryContainer = Color(0xFFDCEBE4),
    tertiary = Color(0xFFE7C47F),
    onTertiary = Color(0xFF432D00),
    tertiaryContainer = Color(0xFF5D4511),
    onTertiaryContainer = Color(0xFFFFDEA3),
    background = Color(0xFF111B17),
    onBackground = Color(0xFFE3EEE8),
    surface = Color(0xFF111B17),
    onSurface = Color(0xFFE3EEE8),
    surfaceContainerLowest = Color(0xFF0C1410),
    surfaceContainerLow = Color(0xFF17211D),
    surfaceContainer = Color(0xFF1C2922),
    surfaceContainerHigh = Color(0xFF27352D),
    surfaceContainerHighest = Color(0xFF34443C),
    surfaceVariant = Color(0xFF34443C),
    onSurfaceVariant = Color(0xFFCADAD1),
    outline = Color(0xFF93A79B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val HamConfigShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
)
private val HamConfigTypography = Typography()

@Composable
fun HamConfigTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = HamConfigTypography,
        shapes = HamConfigShapes,
        content = content,
    )
}
