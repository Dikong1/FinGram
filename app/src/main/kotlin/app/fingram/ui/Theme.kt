package app.fingram.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFF0B6B57),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFBDEBDC),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF4B635B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDE8DE),
    onSecondaryContainer = Color(0xFF072019),
    tertiary = Color(0xFF406376),
    background = Color(0xFFF7FAF8),
    onBackground = Color(0xFF181D1B),
    surface = Color(0xFFF7FAF8),
    onSurface = Color(0xFF181D1B),
    surfaceVariant = Color(0xFFDBE5E0),
    onSurfaceVariant = Color(0xFF3F4945),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F5F2),
    surfaceContainer = Color(0xFFEAEFEC),
    surfaceContainerHigh = Color(0xFFE5EAE7),
    surfaceContainerHighest = Color(0xFFDFE4E1),
    outline = Color(0xFF6F7975),
    outlineVariant = Color(0xFFBFC9C4),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF84D6C0),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF005142),
    onPrimaryContainer = Color(0xFFA0F2DB),
    secondary = Color(0xFFB2CCC2),
    onSecondary = Color(0xFF1D352D),
    secondaryContainer = Color(0xFF344C43),
    onSecondaryContainer = Color(0xFFCDE8DE),
    tertiary = Color(0xFFA8CBE1),
    background = Color(0xFF101412),
    onBackground = Color(0xFFDFE4E1),
    surface = Color(0xFF101412),
    onSurface = Color(0xFFDFE4E1),
    surfaceVariant = Color(0xFF3F4945),
    onSurfaceVariant = Color(0xFFBFC9C4),
    surfaceContainerLowest = Color(0xFF0B0F0D),
    surfaceContainerLow = Color(0xFF181D1B),
    surfaceContainer = Color(0xFF1C211F),
    surfaceContainerHigh = Color(0xFF262B29),
    surfaceContainerHighest = Color(0xFF313633),
    outline = Color(0xFF89938E),
    outlineVariant = Color(0xFF3F4945),
)

/** The dark theme for OLED screens, where black pixels are switched off. */
private val Amoled = Dark.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A0D0C),
    surfaceContainer = Color(0xFF0E1210),
    surfaceContainerHigh = Color(0xFF141816),
    surfaceContainerHighest = Color(0xFF191E1B),
)

/** Income is green. Expenses use the normal text colour, so that a long list stays calm. */
val incomeColor: Color
    @Composable @ReadOnlyComposable
    get() = MaterialTheme.colorScheme.primary

@Composable
fun FinGramTheme(dark: Boolean, amoled: Boolean, content: @Composable () -> Unit) {
    val colors = when {
        !dark -> Light
        amoled -> Amoled
        else -> Dark
    }
    MaterialTheme(colorScheme = colors, content = content)
}
