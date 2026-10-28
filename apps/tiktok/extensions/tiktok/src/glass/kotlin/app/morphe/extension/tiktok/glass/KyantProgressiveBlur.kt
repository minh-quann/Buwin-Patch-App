/* Copyright 2026 Buwin contributors. Apache-2.0.
 * Alpha-mask pattern from Kyant0's Backdrop catalog, ProgressiveBlurContent.kt:
 * https://github.com/Kyant0/AndroidLiquidGlass/blob/kmp/app/src/commonMain/kotlin/com/kyant/backdrop/catalog/destinations/ProgressiveBlurContent.kt
 */
package app.morphe.extension.tiktok.glass

import android.graphics.RenderNode
import android.graphics.RenderEffect
import android.graphics.BlendMode
import android.graphics.Shader
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asAndroidRuntimeShader

/** Uses the bundled Kyant effects on the native video display list, without another Compose host. */
internal class KyantProgressiveBlur {
    private val shaders = Array(6) { RuntimeShader(ALPHA_MASK).asAndroidRuntimeShader() }

    fun configure(node: RenderNode, density: Float, start: Float, seam: Float, end: Float) {
        val stops = floatArrayOf(start, seam, seam + 16f*density, seam + 32f*density,
            seam + 48f*density, end.coerceAtLeast(seam + 56f*density))
        val radii = floatArrayOf(0f, 1f, 2f, 4f, 8f, 16f)
        var result: RenderEffect? = null
        for (index in shaders.indices) {
            val shader = shaders[index]
            shader.setFloatUniform("band", stops[(index-1).coerceAtLeast(0)], stops[index],
                stops[(index+1).coerceAtMost(stops.lastIndex)],
                if (index == 0) -1f else if (index == shaders.lastIndex) 1f else 0f)
            shader.setFloatUniform("fade", start, seam)
            val mask = RenderEffect.createRuntimeShaderEffect(shader, "content")
            val effect = if (index == 0) mask else RenderEffect.createChainEffect(mask,
                RenderEffect.createBlurEffect(radii[index]*density, radii[index]*density, Shader.TileMode.CLAMP))
            // Partition-of-unity weights + PLUS keep brightness continuous. Source-over
            // alpha blending would retain sharp pixels and darken overlaps between levels.
            result = if (result == null) effect else RenderEffect.createBlendModeEffect(result, effect, BlendMode.PLUS)
        }
        node.setRenderEffect(result)
    }

    companion object {
        // The catalog uses the same alpha mask in the opposite vertical direction.
        const val ALPHA_MASK = """
            uniform shader content;
            uniform float4 band;
            uniform float2 fade;
            half4 main(float2 coord) {
                float a = band.w < 0.0 ? 1.0 : smoothstep(band.x, band.y, coord.y);
                float b = band.w > 0.0 ? 0.0 : smoothstep(band.y, band.z, coord.y);
                return content.eval(coord) * max(0.0, a - b) * smoothstep(fade.x, fade.y, coord.y);
            }
        """
    }
}
