package app.buwin.glass

import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** One producer per bar; both artwork passes and every tab share its color. */
@Stable
class AdaptiveIconInk {
    var targetArgb by mutableStateOf<Int?>(null)
        private set
    private var sampling = false
    private var sampledAt = Long.MIN_VALUE
    fun beginSample(now: Long): Boolean {
        if (sampling || (sampledAt != Long.MIN_VALUE && now - sampledAt < 100L)) return false
        sampling = true
        sampledAt = now
        return true
    }
    fun finishSample(argb: Int?) {
        if (argb != null && android.graphics.Color.alpha(argb) > 0) {
            val brightness = android.graphics.Color.red(argb) + android.graphics.Color.green(argb) + android.graphics.Color.blue(argb)
            targetArgb = if (brightness >= 384) android.graphics.Color.WHITE else android.graphics.Color.BLACK
        }
        sampling = false
    }
}

const val IconColorTransitionMillis = 300

/** GPU reduces the entire capsule's backdrop to one contrast answer. Only the
 * one-pixel result crosses to CPU, once per bar, never once per artwork/icon.
 * Hardware bitmap readback happens on a worker, not the scrolling UI thread.
 * This cadence only controls ink; it never limits video or lens rendering.
 */
@Composable
fun AdaptiveGlassBarInk(backdrop: Backdrop, modifier: Modifier, fallback: Color,
    knownInk: Color? = null, inkState: AdaptiveIconInk = remember { AdaptiveIconInk() }): State<Color> {
    val target = knownInk ?: inkState.targetArgb?.let { Color(it) } ?: fallback
    val ink = animateColorAsState(target, tween(IconColorTransitionMillis, easing = FastOutSlowInEasing), label = "glass bar ink")
    val exported = rememberLayerBackdrop()
    val pixel = rememberGraphicsLayer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current

    LaunchedEffect(backdrop, inkState, knownInk) {
        if (knownInk != null) return@LaunchedEffect
        while (isActive) {
            val source = exported.graphicsLayer
            if (source.size.width > 0 && source.size.height > 0 && inkState.beginSample(SystemClock.uptimeMillis())) {
                var argb: Int? = null
                try {
                    // Recording and Compose layer access remain on the UI thread.
                    pixel.record(density, direction, IntSize(1, 1)) {
                        scale(1f / source.size.width, 1f / source.size.height, pivot = Offset.Zero) { drawLayer(source) }
                    }
                    val frame = pixel.toImageBitmap().asAndroidBitmap()
                    // Return only the scalar. withContext waits for its child even on
                    // cancellation, so a released host cannot race bitmap disposal.
                    try {
                        withContext(Dispatchers.Default) {
                            val readable = if (frame.config == Bitmap.Config.HARDWARE) frame.copy(Bitmap.Config.ARGB_8888, false) else frame
                            try { argb = readable?.getPixel(0, 0) }
                            finally { if (readable !== frame) readable?.recycle() }
                        }
                    } finally { frame.recycle() }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: RuntimeException) {
                    // Retain the shared palette until the native layer is ready.
                } finally { inkState.finishSample(argb) }
            }
            delay(100L)
        }
    }
    if (knownInk == null) {
        Box(modifier.graphicsLayer { alpha = 0f }.drawPlainBackdrop(
            backdrop = backdrop, shape = { RectangleShape }, exportedBackdrop = exported,
            effects = {
                blur(6f.dp.toPx())
                if (Build.VERSION.SDK_INT >= 33) {
                    runtimeShaderEffect("buwin-adaptive-bar", BarLuminanceShader, "content") {
                        setFloatUniform("barSize", size.width, size.height)
                    }
                } else colorControls(brightness = -1f, contrast = -12f, saturation = 0f)
            }
        ))
    }
    return ink
}

/** The same animated state is read at draw time by all tabs, including inactive
 * outlines and the active filled pass. No independent sampler or animation. */
@Composable
fun AdaptiveGlassIcon(bitmap: Bitmap, ink: State<Color>, modifier: Modifier, accent: Color? = null,
    multitone: Boolean = false) {
    // The TikTok create glyph has an opaque white plate and a black plus. A flat
    // SrcIn tint would erase the plus. Adapt its neutral tones on GPU while
    // preserving the colored side rails and their antialiased alpha.
    val shader = remember(multitone) {
        if (multitone && Build.VERSION.SDK_INT >= 33) android.graphics.RuntimeShader(MultitoneInkShader) else null
    }
    Image(bitmap.asImageBitmap(), null,
        modifier.graphicsLayer {
            val color = accent ?: ink.value
            if (multitone && shader != null && Build.VERSION.SDK_INT >= 33) {
                shader.setFloatUniform("ink", color.red, color.green, color.blue)
                renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
            } else if (multitone) {
                val r = color.red; val g = color.green; val b = color.blue
                colorFilter = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
                    2*r-1,0f,0f,0f,255*(1-r), 0f,2*g-1,0f,0f,255*(1-g),
                    0f,0f,2*b-1,0f,255*(1-b), 0f,0f,0f,1f,0f)))
            } else colorFilter = ColorFilter.tint(color)
        },
        contentScale = ContentScale.Fit)
}

internal const val MultitoneInkShader = """
uniform shader content;
uniform float3 ink;
half4 main(float2 p) {
    half4 c = content.eval(p);
    if (c.a <= 0.0) return c;
    half3 rgb = c.rgb / c.a;
    if (max(rgb.r, max(rgb.g, rgb.b)) - min(rgb.r, min(rgb.g, rgb.b)) <= 0.063) {
        rgb = rgb * ink + (1.0 - rgb) * (1.0 - ink);
    }
    return half4(rgb * c.a, c.a);
}
"""

internal const val BarLuminanceShader = """
uniform shader content;
uniform float2 barSize;
half4 main(float2 p) {
    float y = barSize.y * 0.5;
    float whiteness = 0.0;
    for (int i = 0; i < 5; i++) {
        half3 rgb = content.eval(float2(barSize.x * (float(i) + 0.5) / 5.0, y)).rgb;
        // White or near-white background requires all channels to be bright, avoiding green/cyan triggers.
        whiteness += min(rgb.r, min(rgb.g, rgb.b)) / 5.0;
    }
    half ink = whiteness > 0.65 ? 0.0 : 1.0;
    return half4(ink, ink, ink, 1.0);
}
"""
