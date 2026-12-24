package app.friendly.ui.theme

import android.content.res.Configuration
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.friendly.data.preferences.ThemeMode

private val Orange = Color(0xFFFF6A00)
private val OrangeLight = Color(0xFFFF8A33)

private val LightColors = lightColorScheme(
    primary = Orange,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE8D6),
    onPrimaryContainer = Color(0xFF5A2500),
    secondary = OrangeLight,
    onSecondary = Color(0xFF3D1B00),
    secondaryContainer = Color(0xFFFFE0C2),
    background = Color(0xFFFFFBF7),
    onBackground = Color(0xFF201A16),
    surface = Color.White,
    onSurface = Color(0xFF201A16),
    surfaceVariant = Color(0xFFF4EEE8),
    onSurfaceVariant = Color(0xFF65584F),
    outline = Color(0xFFD8C9BC),
    error = Color(0xFFBA1A1A)
)

private val DarkColors = darkColorScheme(
    primary = OrangeLight,
    onPrimary = Color(0xFF2B1200),
    primaryContainer = Color(0xFF583000),
    onPrimaryContainer = Color(0xFFFFD7B5),
    secondary = Orange,
    onSecondary = Color(0xFF2B1200),
    secondaryContainer = Color(0xFF472500),
    background = Color(0xFF121212),
    onBackground = Color(0xFFF5EEE8),
    surface = Color(0xFF171717),
    onSurface = Color(0xFFF5EEE8),
    surfaceVariant = Color(0xFF292524),
    onSurfaceVariant = Color(0xFFC9BBAF),
    outline = Color(0xFF5C514A),
    error = Color(0xFFFFB4AB)
)

private val FriendlyTypography = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 40.sp, lineHeight = 44.sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 23.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp)
)

private val FriendlyShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun FriendlyTheme(themeMode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val systemDark = (LocalConfiguration.current.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        typography = FriendlyTypography,
        shapes = FriendlyShapes,
        content = content
    )
}
