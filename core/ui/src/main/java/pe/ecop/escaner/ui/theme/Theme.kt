package pe.ecop.escaner.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

// Identidad propia: azul petróleo con acento ámbar (no se usan colores ni recursos de CamScanner).
private val Petroleo = Color(0xFF0F5C6E)
private val PetroleoClaro = Color(0xFF7FCFE0)
private val Ambar = Color(0xFFE39B26)

private val LightColors = lightColorScheme(
    primary = Petroleo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBF2),
    onPrimaryContainer = Color(0xFF00222A),
    secondary = Color(0xFF4B6268),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCEE7EE),
    onSecondaryContainer = Color(0xFF061F24),
    tertiary = Ambar,
    onTertiary = Color(0xFF2A1800),
    background = Color(0xFFF6FAFB),
    onBackground = Color(0xFF171C1E),
    surface = Color(0xFFF6FAFB),
    onSurface = Color(0xFF171C1E),
    surfaceVariant = Color(0xFFDBE4E7),
    onSurfaceVariant = Color(0xFF3F484B),
    outline = Color(0xFF6F797C),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = PetroleoClaro,
    onPrimary = Color(0xFF003641),
    primaryContainer = Color(0xFF004E5D),
    onPrimaryContainer = Color(0xFFCDEBF2),
    secondary = Color(0xFFB2CBD2),
    onSecondary = Color(0xFF1D3439),
    secondaryContainer = Color(0xFF344A50),
    onSecondaryContainer = Color(0xFFCEE7EE),
    tertiary = Color(0xFFFFB955),
    onTertiary = Color(0xFF452B00),
    background = Color(0xFF0F1415),
    onBackground = Color(0xFFDEE3E5),
    surface = Color(0xFF0F1415),
    onSurface = Color(0xFFDEE3E5),
    surfaceVariant = Color(0xFF3F484B),
    onSurfaceVariant = Color(0xFFBFC8CB),
    outline = Color(0xFF899295),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
)

@Composable
fun EscanerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(),
        shapes = AppShapes,
        content = content,
    )
}
