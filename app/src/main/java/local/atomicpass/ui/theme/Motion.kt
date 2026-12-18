package local.atomicpass.ui.theme

import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Preferencia de movimiento del sistema (fase 9).
 *
 * El plan exige respetar la opción «reducir animaciones» de accesibilidad.
 * El indicador estándar es el escalado de animador global
 * (`Settings.Global.ANIMATOR_DURATION_SCALE`): 0 significa que el usuario
 * pide sin animaciones.
 */
object MotionPreferences {

    const val NO_ANIMATIONS = 0

    /** Duración efectiva: 0 si el sistema pide reducir animaciones. */
    fun durationMs(baseMs: Int, animatorScale: Float): Int {
        return if (animatorScale <= 0f) NO_ANIMATIONS else (baseMs * animatorScale).toInt()
    }
}

/**
 * Escala de animador del sistema, recordada en composición.
 */
@Composable
fun rememberAnimatorScale(): Float {
    val context = LocalContext.current
    return remember {
        try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        } catch (e: Exception) {
            1f
        }
    }
}
