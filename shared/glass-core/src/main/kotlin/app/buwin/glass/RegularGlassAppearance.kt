package app.buwin.glass

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.delay

/** Use the host's themed context, not the application/system context. App adapters
 * may supply a stronger native theme-controller answer (Facebook and Messenger).
 */
object HostGlassTheme {
    @JvmStatic fun isDark(context: Context): Boolean {
        val attributes = context.obtainStyledAttributes(intArrayOf(android.R.attr.isLightTheme))
        return try {
            if (attributes.hasValue(0)) !attributes.getBoolean(0, true)
            else context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        } finally { attributes.recycle() }
    }
}

/** One palette driven exclusively by the app's light/dark answer. No manual mode
 * or backdrop readback can override it. The original pill motion stays independent.
 */
@Stable
class RegularGlassAppearance(initialDark: Boolean) {
    var targetDark by mutableStateOf(initialDark)
        private set
    var touching by mutableStateOf(false)
        private set
    val progress = Animatable(if (initialDark) 1f else 0f)
    private var blockedUntil = 0L
    val ink: Color get() = lerp(Color(0xFF24262A), Color(0xFFF1F3F5), progress.value)
    val surface: Color get() = lerp(Color(0xFFEFEFF4).copy(alpha = 0.48f),
        Color(0xFF2C2C2E).copy(alpha = 0.42f), progress.value)
    fun followAppTheme(dark: Boolean) { targetDark = dark }
    fun setTouching(value: Boolean, now: Long) {
        if (touching == value) return
        if (!value) blockedUntil = now + 700L
        touching = value
    }
    fun remainingHold(now: Long): Long = (blockedUntil - now).coerceAtLeast(0L)
}

@Composable
fun RegularGlassTransition(appearance: RegularGlassAppearance) {
    LaunchedEffect(appearance.targetDark, appearance.touching) {
        if (!appearance.touching) {
            delay(appearance.remainingHold(SystemClock.uptimeMillis()))
            appearance.progress.animateTo(if (appearance.targetDark) 1f else 0f,
                tween(250, easing = FastOutSlowInEasing))
        }
    }
}

/** Color updates run in the graphics layer, outside composition. */
@Composable
fun RegularGlassIcon(bitmap: Bitmap, appearance: RegularGlassAppearance, modifier: Modifier, accent: Color? = null) {
    Image(bitmap.asImageBitmap(), null,
        modifier.graphicsLayer { colorFilter = ColorFilter.tint(accent ?: appearance.ink) },
        contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(Color.White))
}
