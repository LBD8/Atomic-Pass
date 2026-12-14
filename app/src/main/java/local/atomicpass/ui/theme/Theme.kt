package local.atomicpass.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Dirección visual "Atómica":
 * - Base oscura grafito con acentos cian y violeta.
 * - Tema claro con la misma identidad.
 * - El color dinámico Material You queda como opción futura; por defecto se
 *   usa la paleta propia para identidad fija.
 */
private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF22D3EE),            // cian
    onPrimary = Color(0xFF00323E),
    primaryContainer = Color(0xFF0E3A46),
    onPrimaryContainer = Color(0xFFB8F1FF),
    secondary = Color(0xFFA78BFA),          // violeta
    onSecondary = Color(0xFF241A52),
    secondaryContainer = Color(0xFF37296B),
    onSecondaryContainer = Color(0xFFE4DCFF),
    tertiary = Color(0xFF7DD3FC),
    onTertiary = Color(0xFF00344E),
    background = Color(0xFF0B0F14),         // grafito profundo
    onBackground = Color(0xFFE2E8F0),
    surface = Color(0xFF11161D),
    onSurface = Color(0xFFE2E8F0),
    surfaceVariant = Color(0xFF1C242E),
    onSurfaceVariant = Color(0xFF9CA8B5),
    outline = Color(0xFF3B4653),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF4A1418),
    onErrorContainer = Color(0xFFFCDAD8)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0E7490),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCFF4FE),
    onPrimaryContainer = Color(0xFF062E38),
    secondary = Color(0xFF7C3AED),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFEDE4FF),
    onSecondaryContainer = Color(0xFF2A0A5B),
    tertiary = Color(0xFF0369A1),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE8EEF4),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFF94A3B8),
    error = Color(0xFFB91C1C),
    onError = Color(0xFFFFF1F1),
    errorContainer = Color(0xFFFDE3E1),
    onErrorContainer = Color(0xFF4A0609)
)

@Composable
fun AtomicPassTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
