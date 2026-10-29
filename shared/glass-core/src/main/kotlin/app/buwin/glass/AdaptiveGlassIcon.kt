package app.buwin.glass

import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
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

/** Share one color target between the normal and active artwork passes of a tab. */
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

/** Sample only ONE processed GPU pixel, at most ten times/second per tab. The
 * backdrop/video itself stays at its original resolution and display cadence.
 * Compose animates the resulting ink, so even an abrupt scene change fades smoothly.
 */
@Composable
fun AdaptiveGlassIcon(bitmap: Bitmap, backdrop: Backdrop, modifier: Modifier,
    accent: Color? = null, inkState: AdaptiveIconInk = remember { AdaptiveIconInk() }) {
    val fallback = if (isSystemInDarkTheme()) Color.White else Color.Black
    val target = accent ?: inkState.targetArgb?.let { Color(it) } ?: fallback
    val ink by animateColorAsState(target, tween(IconColorTransitionMillis, easing = FastOutSlowInEasing), label = "glass icon ink")
    val exported = rememberLayerBackdrop()
    val pixel = rememberGraphicsLayer()
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current

    LaunchedEffect(backdrop, inkState, accent) {
        if (accent != null) return@LaunchedEffect
        while (isActive) {
            val source = exported.graphicsLayer
            if (source.size.width > 0 && source.size.height > 0 && inkState.beginSample(SystemClock.uptimeMillis())) {
                var argb: Int? = null
                try {
                    pixel.record(density, direction, IntSize(1, 1)) {
                        scale(1f / source.size.width, 1f / source.size.height, pivot = Offset.Zero) {
                            drawLayer(source)
                        }
                    }
                    val frame = pixel.toImageBitmap().asAndroidBitmap()
                    val readable = if (frame.config == Bitmap.Config.HARDWARE) frame.copy(Bitmap.Config.ARGB_8888, false) else frame
                    argb = readable.getPixel(0, 0)
                    if (readable !== frame) readable.recycle()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: RuntimeException) {
                    // Retain readable ink if a layer is not ready or has detached.
                } finally {
                    inkState.finishSample(argb)
                }
            }
            delay(80L)
        }
    }

    Box(modifier) {
        if (accent == null) {
            // Export the unmasked luminance result. Keep this private sampler layer
            // invisible; the visible glyph below always uses the animated color.
            Box(Modifier.matchParentSize().graphicsLayer { alpha = 0f }.drawPlainBackdrop(
                backdrop = backdrop,
                shape = { RectangleShape },
                exportedBackdrop = exported,
                effects = {
                    blur(6f.dp.toPx())
                    if (Build.VERSION.SDK_INT >= 33) {
                        runtimeShaderEffect("buwin-adaptive-icon", IconLuminanceShader, "content") {
                            setFloatUniform("iconSize", size.width, size.height)
                        }
                    } else {
                        colorControls(brightness = -1f, contrast = -12f, saturation = 0f)
                    }
                }
            ))
        }
        Image(bitmap.asImageBitmap(), null, Modifier.matchParentSize(),
            contentScale = ContentScale.Fit, colorFilter = ColorFilter.tint(ink))
    }
}

internal const val IconLuminanceShader = """
uniform shader content;
uniform float2 iconSize;
half4 main(float2 p) {
    float2 c = iconSize * 0.5;
    float2 d = iconSize * 0.2;
    half3 rgb = (content.eval(c).rgb + content.eval(c + d).rgb +
        content.eval(c - d).rgb + content.eval(c + float2(d.x,-d.y)).rgb +
        content.eval(c + float2(-d.x,d.y)).rgb) / 5.0;
    float luminance = dot(toLinearSrgb(rgb), float3(0.2126, 0.7152, 0.0722));
    // Black/white contrast crossover. One color for the whole glyph prevents
    // text or photos behind it from cutting the icon into light/dark fragments.
    half ink = luminance > 0.179 ? 0.0 : 1.0;
    return half4(ink, ink, ink, 1.0);
}
"""
