/* Copyright 2026 Buwin contributors. Apache-2.0. */
// The pinned Kyant artifact exposes this JVM base but marks it internal in Kotlin.
// Keep its effect scope/cache semantics rather than duplicating the author's shader.
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package app.morphe.extension.tiktok.glass

import android.graphics.Color
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Build
import android.os.Process
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import com.kyant.backdrop.BackdropEffectScopeImpl
import com.kyant.backdrop.effects.lens
import com.kyant.capsule.ContinuousCapsule
import java.util.concurrent.atomic.AtomicBoolean

/** Best-effort GPU program warmup, once per process, never in a pointer/draw callback.
 * At rest the original pill's lens is zero and Kyant skips its dispersion shader.
 * Merely constructing RuntimeShader does not exercise its first GPU draw. Submit a
 * tiny real draw to a private surface instead; no tab actions or video readback.
 */
internal object NativeGlassWarmup {
    private val started = AtomicBoolean()

    fun request(density: Float) {
        if (Build.VERSION.SDK_INT < 33 || !started.compareAndSet(false, true)) return
        Thread({
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                render(density)
            }
            catch (error: RuntimeException) {
                // Unsupported offscreen rendering must never prevent the real tabs.
                android.util.Log.w("morphe: NativeGlass", "Lens warmup unavailable", error)
            }
        }, "MorpheGlassWarmup").start()
    }

    private class LensScope(scale: Float) : BackdropEffectScopeImpl() {
        override val shape = ContinuousCapsule
        init { density = scale; fontScale = 1f; size = Size(192f, 96f); layoutDirection = LayoutDirection.Ltr }
    }

    private fun render(density: Float) {
        val scope = LensScope(density)
        // Call the bundled author's effect, so its program matches the real pill.
        with(scope) { lens(8.5f * density, 12f * density, chromaticAberration = true) }
        val effect = scope.renderEffect ?: return
        val node = RenderNode("MorpheLensWarmup")
        var reader: ImageReader? = null
        var renderer: HardwareRenderer? = null
        try {
            reader = ImageReader.newInstance(192, 96, PixelFormat.RGBA_8888, 2,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
            renderer = HardwareRenderer()
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            node.setPosition(0, 0, 192, 96)
            node.setRenderEffect(effect.asAndroidRenderEffect())
            val canvas = node.beginRecording(192, 96)
            try {
                canvas.drawColor(Color.DKGRAY)
                val paint = Paint().apply { color = Color.CYAN }
                canvas.drawRect(0f, 0f, 96f, 96f, paint)
                paint.color = Color.WHITE
                canvas.drawCircle(120f, 48f, 24f, paint)
            } finally { node.endRecording() }
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            checkNotNull(reader.acquireLatestImage()) { "Lens warmup produced no GPU frame" }.close()
        } finally {
            renderer?.destroy()
            node.discardDisplayList()
            reader?.close()
        }
    }
}
