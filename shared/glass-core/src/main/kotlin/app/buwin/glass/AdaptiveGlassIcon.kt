package app.buwin.glass

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.runtimeShaderEffect
import kotlin.math.roundToInt

/** Luminance comes from the existing GPU backdrop, including TextureView/PixelCopy video.
 * Mask only the glyph; no extra plate, window screenshot, or per-frame CPU readback.
 * Explicit accent always bypasses adaptive coloring.
 */
@Composable
fun AdaptiveGlassIcon(bitmap: Bitmap, backdrop: Backdrop, modifier: Modifier,
    accent: Color? = null) {
    val image = bitmap.asImageBitmap()
    if (accent != null) {
        Image(image, null, modifier, contentScale = ContentScale.Fit,
            colorFilter = ColorFilter.tint(accent))
        return
    }
    Box(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawPlainBackdrop(
        backdrop = backdrop,
        shape = { RectangleShape },
        effects = {
            blur(6f.dp.toPx())
            if (Build.VERSION.SDK_INT >= 33) {
                runtimeShaderEffect("buwin-adaptive-icon", IconLuminanceShader, "content") {
                    setFloatUniform("iconSize", size.width, size.height)
                }
            } else {
                // Android 12 supports RenderEffect but not AGSL RuntimeShader.
                colorControls(brightness = -1f, contrast = -12f, saturation = 0f)
            }
        },
        onDrawFront = {
            val scale = minOf(size.width / image.width, size.height / image.height)
            val width = (image.width * scale).roundToInt().coerceAtLeast(1)
            val height = (image.height * scale).roundToInt().coerceAtLeast(1)
            val left = ((size.width-width)/2).roundToInt()
            val top = ((size.height-height)/2).roundToInt()
            // DstIn keeps the backdrop-derived ink only where the icon has alpha.
            drawImage(image, dstOffset = IntOffset(left,top), dstSize = IntSize(width,height),
                blendMode = BlendMode.DstIn)
            // The fitted image may be narrower than the box. Clear letterboxing too.
            if (width < size.width) {
                drawRect(Color.Transparent, size = androidx.compose.ui.geometry.Size(left.toFloat(),size.height), blendMode = BlendMode.Clear)
                drawRect(Color.Transparent, topLeft = androidx.compose.ui.geometry.Offset((left+width).toFloat(),0f),
                    size = androidx.compose.ui.geometry.Size(size.width-left-width,size.height), blendMode = BlendMode.Clear)
            }
            if (height < size.height) {
                drawRect(Color.Transparent, size = androidx.compose.ui.geometry.Size(size.width,top.toFloat()), blendMode = BlendMode.Clear)
                drawRect(Color.Transparent, topLeft = androidx.compose.ui.geometry.Offset(0f,(top+height).toFloat()),
                    size = androidx.compose.ui.geometry.Size(size.width,size.height-top-height), blendMode = BlendMode.Clear)
            }
        }
    ))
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
