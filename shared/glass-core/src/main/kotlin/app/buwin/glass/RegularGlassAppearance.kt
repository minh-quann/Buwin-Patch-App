package app.buwin.glass

import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.runtimeShaderEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** One decision and one animation for the complete navigation surface.
 * Sampling/appearance changes pause during input and the original spring's settling.
 */
@Stable
class RegularGlassAppearance @JvmOverloads constructor(initialDark: Boolean,
    initialMode: GlassThemeMode = GlassThemeMode.AUTO) {
    private val startingDark = when (initialMode) {
        GlassThemeMode.LIGHT -> false
        GlassThemeMode.DARK -> true
        GlassThemeMode.AUTO -> initialDark
    }
    var mode by mutableStateOf(initialMode)
        private set
    var targetDark by mutableStateOf(startingDark)
        private set
    var touching by mutableStateOf(false)
        private set
    val progress = Animatable(if (startingDark) 1f else 0f)
    private var candidate: Boolean? = null
    private var candidateSince = 0L
    private var sampledAt = Long.MIN_VALUE
    private var busy = false
    private var blockedUntil = 0L

    val ink: Color get() = lerp(Color(0xFF24262A), Color(0xFFF1F3F5), progress.value)
    val surface: Color get() = lerp(Color(0xFFFAFAFA).copy(alpha = 0.32f),
        Color(0xFF141619).copy(alpha = 0.34f), progress.value)

    fun updateMode(value: GlassThemeMode) {
        if (mode == value) return
        mode = value
        candidate = null
        if (value != GlassThemeMode.AUTO) targetDark = value == GlassThemeMode.DARK
    }

    fun setTouching(value: Boolean, now: Long) {
        if (touching == value) return
        candidate = null
        if (!value) blockedUntil = now + 700L
        touching = value
    }
    fun remainingHold(now: Long): Long = (blockedUntil - now).coerceAtLeast(0L)
    fun beginSample(now: Long): Boolean {
        if (mode != GlassThemeMode.AUTO || busy || touching || now < blockedUntil
            || (sampledAt != Long.MIN_VALUE && now - sampledAt < 220L)) return false
        sampledAt = now
        busy = true
        return true
    }
    fun finishSample(luminance: Float?, now: Long) {
        busy = false
        if (mode != GlassThemeMode.AUTO || touching || now < blockedUntil || luminance == null || !luminance.isFinite()) return
        // The dead band prevents a row/photo near middle brightness from oscillating.
        val next = if (targetDark) {
            if (luminance > 0.30f) false else true
        } else {
            if (luminance < 0.12f) true else false
        }
        if (next == targetDark) { candidate = null; return }
        if (candidate != next) { candidate = next; candidateSince = now; return }
        if (now - candidateSince >= 220L) {
            targetDark = next
            candidate = null
        }
    }
}

/** This is the sole readback producer in a bar, never in an icon or active pass. */
@Composable
fun RegularGlassProbe(backdrop: Backdrop, appearance: RegularGlassAppearance, modifier: Modifier) {
    val exported = rememberLayerBackdrop()
    val pixel = rememberGraphicsLayer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    LaunchedEffect(appearance.targetDark, appearance.touching) {
        if (!appearance.touching) {
            delay(appearance.remainingHold(SystemClock.uptimeMillis()))
            appearance.progress.animateTo(if (appearance.targetDark) 1f else 0f,
                tween(250, easing = FastOutSlowInEasing))
        }
    }
    LaunchedEffect(backdrop, appearance) {
        while (isActive) {
            val source = exported.graphicsLayer
            if (source.size.width > 0 && source.size.height > 0
                && appearance.beginSample(SystemClock.uptimeMillis())) {
                var luminance: Float? = null
                try {
                    pixel.record(density, direction, IntSize(1, 1)) {
                        scale(1f/source.size.width, 1f/source.size.height, pivot = Offset.Zero) { drawLayer(source) }
                    }
                    val frame = pixel.toImageBitmap().asAndroidBitmap()
                    val readable = if (frame.config == Bitmap.Config.HARDWARE) frame.copy(Bitmap.Config.ARGB_8888, false) else frame
                    val color = readable.getPixel(0, 0)
                    if (android.graphics.Color.alpha(color) > 0) luminance = android.graphics.Color.red(color)/255f
                    if (readable !== frame) readable.recycle()
                } catch (cancelled: CancellationException) { throw cancelled
                } catch (_: RuntimeException) {
                    // A missing frame never replaces the previous stable surface appearance.
                } finally { appearance.finishSample(luminance, SystemClock.uptimeMillis()) }
            }
            delay(240L)
        }
    }
    if (appearance.mode == GlassThemeMode.AUTO) Box(modifier.graphicsLayer { alpha = 0f }.drawPlainBackdrop(
        backdrop = backdrop, shape = { RectangleShape }, exportedBackdrop = exported,
        effects = {
            blur(12f.dp.toPx())
            if (Build.VERSION.SDK_INT >= 33) {
                runtimeShaderEffect("buwin-regular-surface", RegularSurfaceShader, "content") {
                    setFloatUniform("surfaceSize", size.width, size.height)
                }
            } else {
                colorControls(saturation = 0f)
            }
        }
    ))
}

/** A plain native mask. Color updates run in the graphics layer, outside composition. */
@Composable
fun RegularGlassIcon(bitmap: Bitmap, appearance: RegularGlassAppearance, modifier: Modifier, accent: Color? = null) {
    Image(bitmap.asImageBitmap(), null,
        modifier.graphicsLayer { colorFilter = ColorFilter.tint(accent ?: appearance.ink) },
        contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(Color.White))
}

internal const val RegularSurfaceShader = """
uniform shader content;
uniform float2 surfaceSize;
half4 main(float2 p) {
    float luminance = 0.0;
    for (int y=0; y<3; y++) {
        for (int x=0; x<5; x++) {
            float2 at = surfaceSize * float2(0.10 + float(x)*0.20, 0.30 + float(y)*0.20);
            luminance += dot(toLinearSrgb(content.eval(at).rgb), float3(0.2126,0.7152,0.0722));
        }
    }
    half gray = half(luminance / 15.0);
    return half4(gray,gray,gray,1.0);
}
"""
