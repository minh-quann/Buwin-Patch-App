/* Live, bounded video-edge extension inside the original bottom-tabs component. */
package app.morphe.extension.tiktok.glass

import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.SurfaceHolder
import android.view.Surface
import android.view.TextureView
import android.view.View
import java.lang.ref.WeakReference

/** Replays only the player's texture, never the controls, into a mirrored lower edge.
 * TextureView stays on the GPU. SurfaceView copies the displayed strip at screen
 * resolution, with one asynchronous request in flight. A whole-surface retry keeps
 * the producer's full resolution. Blur belongs to the selected footer background.
 */
class NativeGlassVideoBackdrop(private val changed: Runnable) {
    private val raw = RenderNode("MorpheLiveVideoEdge")
    private val blurred = RenderNode("MorpheBlurredVideoEdge")
    private var source = WeakReference<View>(null)
    private val visible = Rect()
    private val sourceAt = IntArray(2)
    private val barAt = IntArray(2)
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val deepEffects by lazy { KyantProgressiveBlur() }
    private val nativeShadeMask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val shade = Paint()
    private val handler = Handler(Looper.getMainLooper())
    private var generation = 0
    private var pending = false
    private var pendingAt = 0L
    private var wholeSurface = false
    private var failures = 0
    private var lastStatus = ""
    private var copiedSurface = WeakReference<Surface>(null)
    private var surfaceHolder: SurfaceHolder? = null
    private val surfaceEvents = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) = resetSurface()
        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = resetSurface()
        override fun surfaceDestroyed(holder: SurfaceHolder) = resetSurface()
    }
    private var enabled = false
    private var active = false
    private var width = 0
    private var height = 0
    private var rise = 0f
    private var padding = 0
    private var textureStamp = Long.MIN_VALUE
    private var surfaceAt = Long.MIN_VALUE
    private var started = 0L
    private var sampled: Bitmap? = null
    private var edgeBottom = -1
    private var edgeMirrored = true
    private var textureIdentity = WeakReference<SurfaceTexture>(null)
    private val replay = ReplayTransform()
    private val shadeReplay = ReplayTransform()
    private var nativeShade = WeakReference<View>(null)
    private var shadeId = 0
    private val shadeBounds = Rect()
    private val lastReplay = Matrix()

    fun wantsFrames(): Boolean = enabled && source.get()?.isShown == true && (active || pending)
    fun animating(): Boolean = active && SystemClock.uptimeMillis() - started < 180L

    fun update(bar: View, player: View?, useVideo: Boolean): Boolean {
        if (!useVideo) {
            if (!enabled) return false
            close()
            return true
        }
        enabled = true
        if (source.get() !== player) {
            generation++; pending = false; active = false
            sampled = null; textureStamp = Long.MIN_VALUE; surfaceAt = Long.MIN_VALUE
            failures = 0
            surfaceHolder?.removeCallback(surfaceEvents)
            surfaceHolder = (player as? SurfaceView)?.holder
            surfaceHolder?.addCallback(surfaceEvents)
            copiedSurface.clear()
            source = WeakReference(player)
            nativeShade.clear()
            status("source=${player?.javaClass?.name ?: "none"}")
        }
        if (player == null || !eligibleEdge(bar, player, visible, barAt)) {
            val wasActive = active
            active = false
            return wasActive
        }
        if (bar.width <= 0 || bar.height <= 0 || player.width <= 0 || player.height <= 0) return false
        player.getLocationOnScreen(sourceAt)
        bar.getLocationOnScreen(barAt)
        if (nativeShade.get()?.isAttachedToWindow != true) {
            if (shadeId == 0) {
                val resources = player.resources
                val pkg = try { resources.getResourcePackageName(player.id) }
                    catch (_: android.content.res.Resources.NotFoundException) { player.context.packageName }
                shadeId = resources.getIdentifier("gradual_bottom", "id", pkg)
            }
            if (shadeId != 0) nativeShade = WeakReference(
                app.morphe.extension.tiktok.feed.SeeThroughStatusBar.findCellRoot(player)?.findViewById(shadeId))
        }
        val mirrored = visible.bottom < barAt[1] + bar.height
        val bottom = ((if (mirrored) visible.bottom else barAt[1] + bar.height) - sourceAt[1]).coerceIn(1, player.height)
        val resized = width != bar.width || height != bar.height
        if (resized) {
            width = bar.width; height = bar.height
            val density = bar.resources.displayMetrics.density
            rise = 8f * density
            val radius = 16f * density
            // Extra source pixels feed the filter; only 8dp above the seam is painted.
            padding = kotlin.math.ceil(radius + rise).toInt()
            raw.setPosition(0, -padding, width, height)
            blurred.setPosition(0, -padding, width, height)
            // Crossfade actual blur radii, rather than covering the whole row with
            // a fixed blur whose opacity changes. Keep native Gaussian quality.
            val blurEnd = (height * 0.85f).coerceAtLeast(rise * 4f)
            deepEffects.configure(blurred, density, padding - rise, padding.toFloat(), padding + blurEnd)
            shade.shader = LinearGradient(0f, 0f, 0f, height.toFloat(),
                Color.TRANSPARENT, 0x55000000, Shader.TileMode.CLAMP)
            nativeShadeMask.shader = LinearGradient(0f, 0f, 0f, (height * 0.65f).coerceAtLeast(rise * 3f),
                Color.WHITE, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        }
        if (player is TextureView) {
            val texture = player.surfaceTexture ?: return false
            if (!player.isAvailable) return false
            // Some native TextureView paths keep reporting timestamp=0. Availability,
            // not a positive timestamp, determines whether a texture can be replayed.
            val stamp = texture.timestamp
            val transform = replay.update(bar, player, visible.bottom, mirrored) ?: return false
            val canvas = raw.beginRecording(width, height + padding)
            try {
                canvas.translate(0f, padding.toFloat())
                // Preserve the native crop/translation. Fitting the entire wider
                // player into the bar compressed the reflected edge at the seam.
                if (mirrored) {
                    // Above the seam keep the REAL video orientation. Reflect only
                    // its continuation below the seam, never the transition band.
                    val upper = canvas.save()
                    canvas.clipRect(0f, -padding.toFloat(), width.toFloat(), 0f)
                    canvas.concat(replay.update(bar, player, visible.bottom, false))
                    player.draw(canvas)
                    canvas.restoreToCount(upper)
                    replay.update(bar, player, visible.bottom, true)
                }
                val lower = canvas.save()
                if (mirrored) canvas.clipRect(0, 0, width, height)
                canvas.concat(transform); player.draw(canvas)
                canvas.restoreToCount(lower)
                recordNativeShade(bar, canvas)
            } finally { raw.endRecording() }
            lastReplay.set(transform)
            textureIdentity = WeakReference(texture)
            textureStamp = stamp; edgeBottom = bottom; edgeMirrored = mirrored
            finishRecording()
            return true
        }
        if (player is SurfaceView) {
            val surface = decoderSurface(player)
            if (surface == null || !surface.isValid) { status("surface-not-ready"); return resized }
            if (copiedSurface.get() !== surface) {
                resetSurface(); copiedSurface = WeakReference(surface)
            }
            val now = SystemClock.uptimeMillis()
            if (pending && now - pendingAt >= 1000L) {
                generation++; pending = false
                wholeSurface = true
                status("surface-copy-timeout; retry-full-resolution")
            }
            if (pending) return false
            val buffer = player.holder.surfaceFrame
            val displayHeight = ((height + padding).toFloat() * player.width / width).toInt().coerceAtLeast(1)
            val strip = bufferStrip(buffer, player.height, bottom, displayHeight)
            if (strip == null) wholeSurface = true
            val fullCopy = wholeSurface
            val copySize = surfaceCopySize(buffer, width, height + padding, fullCopy) ?: return resized
            val bitmap = Bitmap.createBitmap(copySize.width, copySize.height, Bitmap.Config.ARGB_8888)
            val bitmapStrip = if (fullCopy) bufferStrip(Rect(0, 0, copySize.width, copySize.height), player.height, bottom, displayHeight) else null
            val ticket = generation
            val requestWidth = width; val requestHeight = height
            pending = true; pendingAt = now; surfaceAt = now
            try {
                // SimKit can hand its decoder a different Surface than SurfaceView's
                // holder. Copy that actual producer surface when it is available.
                val finished = PixelCopy.OnPixelCopyFinishedListener { result ->
                    if (ticket == generation) pending = false
                    if (result == PixelCopy.SUCCESS && enabled && ticket == generation && source.get() === player
                        && copiedSurface.get() === surface
                        && width == requestWidth && height == requestHeight
                        && eligibleEdge(bar, player, visible, barAt)) {
                        sampled = bitmap
                        failures = 0
                        val canvas = raw.beginRecording(width, height + padding)
                        try {
                            canvas.translate(0f, padding.toFloat())
                            val picture = canvas.save()
                            if (mirrored) {
                                val edge = visible.bottom - barAt[1]
                                val upper = canvas.save()
                                canvas.clipRect(0, -padding, width, 0)
                                canvas.drawBitmap(bitmap, bitmapStrip, Rect(0, edge - height - padding, width, edge), image)
                                canvas.restoreToCount(upper)
                                canvas.clipRect(0, 0, width, height)
                                canvas.translate(0f, (height + padding).toFloat()); canvas.scale(1f, -1f)
                            }
                            canvas.drawBitmap(bitmap, bitmapStrip,
                                if (mirrored) Rect(0, 0, width, height + padding) else Rect(0, -padding, width, height), image)
                            // The bitmap's reflection must not reflect the native scrim.
                            canvas.restoreToCount(picture)
                            recordNativeShade(bar, canvas)
                        } finally { raw.endRecording() }
                        finishRecording()
                        status("live=surface; wholeSurface=$fullCopy; decoder=${surface !== player.holder.surface}; buffer=$buffer; strip=$strip")
                        changed.run()
                    } else {
                        bitmap.recycle()
                        if (enabled && ticket == generation) {
                            // SOURCE_NO_DATA has no queued buffer regardless of crop.
                            // Retry on the next display pulse, with only one copy in flight.
                            if (result != PixelCopy.ERROR_SOURCE_NO_DATA) wholeSurface = true
                            failures++
                            status("surface-copy-result=$result; wholeSurface=$fullCopy; buffer=$buffer; strip=$strip")
                        }
                    }
                }
                if (fullCopy) PixelCopy.request(surface, bitmap, finished, handler)
                else PixelCopy.request(surface, strip!!, bitmap, finished, handler)
            } catch (_: IllegalArgumentException) {
                pending = false; wholeSurface = true; bitmap.recycle()
                status("surface-copy-unavailable; wholeSurface=$fullCopy; buffer=$buffer; strip=$strip")
            }
        }
        return resized
    }

    private fun resetSurface() {
        generation++; pending = false; active = false
        surfaceAt = Long.MIN_VALUE; wholeSurface = false
        failures = 0
        changed.run()
    }

    private fun status(message: String) {
        if (message == lastStatus) return
        lastStatus = message
        android.util.Log.i("morphe: NativeGlassLive", message)
    }

    private fun finishRecording() {
        val canvas = blurred.beginRecording(width, height + padding)
        try { canvas.translate(0f, padding.toFloat()); canvas.drawRenderNode(raw) } finally { blurred.endRecording() }
        if (!active) started = SystemClock.uptimeMillis()
        active = true
    }

    private fun recordNativeShade(bar: View, canvas: Canvas) {
        val view = nativeShade.get() ?: return
        val background = view.background ?: return
        if (!view.isShown || view.alpha <= 0f || view.width <= 0 || view.height <= 0) return
        val transform = shadeReplay.update(bar, view, 0, false) ?: return
        val save = canvas.saveLayer(0f, -padding.toFloat(), width.toFloat(), height.toFloat(), null)
        try {
            val placement = canvas.save()
            try {
                canvas.concat(transform)
                canvas.clipRect(0, 0, view.width, view.height)
                if (view.alpha < 1f) canvas.saveLayerAlpha(0f, 0f, view.width.toFloat(), view.height.toFloat(),
                    (view.alpha * 255).toInt())
                // Copy only the native background drawable, never captions or controls.
                // Native video already has this scrim; omitting it from the extension
                // makes the row abruptly brighter even with a continuous blur mask.
                background.copyBounds(shadeBounds)
                try {
                    background.setBounds(0, 0, view.width, view.height)
                    background.draw(canvas)
                } finally { background.bounds = shadeBounds }
            } finally { canvas.restoreToCount(placement) }
            // Match the native shading at the join, then relinquish it smoothly to
            // the existing glass shade instead of darkening the entire lower row twice.
            canvas.drawRect(0f, -padding.toFloat(), width.toFloat(), height.toFloat(), nativeShadeMask)
        } finally { canvas.restoreToCount(save) }
    }

    fun draw(canvas: Canvas) {
        drawRegion(canvas, false)
    }

    /** Called by the original mask after native content, before tabs and seek controls. */
    fun drawTransition(canvas: Canvas) {
        drawRegion(canvas, true)
    }

    fun invalidateTransition(bar: View) {
        val left = kotlin.math.floor(bar.x).toInt()
        val top = kotlin.math.floor(bar.y).toInt()
        (bar.parent as? View)?.invalidate(left, top - kotlin.math.ceil(rise).toInt(), left + bar.width, top)
    }

    private fun drawRegion(canvas: Canvas, above: Boolean) {
        if (!active || !canvas.isHardwareAccelerated || !raw.hasDisplayList()) return
        val clip = canvas.save()
        canvas.clipRect(0f, if (above) -rise else 0f, width.toFloat(), if (above) 0f else height.toFloat())
        val alpha = ((SystemClock.uptimeMillis() - started) * 255L / 180L).coerceIn(0L, 255L).toInt()
        val save = canvas.saveLayerAlpha(0f, -rise, width.toFloat(), height.toFloat(), alpha)
        // Preserve an opaque picture below the seam while blur strength ramps up.
        canvas.drawRenderNode(blurred)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), shade)
        canvas.restoreToCount(save)
        canvas.restoreToCount(clip)
    }

    fun close() {
        generation++; pending = false; enabled = false; active = false
        surfaceHolder?.removeCallback(surfaceEvents); surfaceHolder = null; copiedSurface.clear()
        source.clear(); textureIdentity.clear(); sampled = null; textureStamp = Long.MIN_VALUE; surfaceAt = Long.MIN_VALUE
        nativeShade.clear()
        raw.discardDisplayList(); blurred.discardDisplayList()
    }

    /** Reusable matrices: map the native picture into bar coordinates, preserving
     * its crop and parent transforms, then reflect only its actual visible edge.
     */
    class ReplayTransform {
        private val playerGlobal = Matrix()
        private val barGlobal = Matrix()
        private val inverse = Matrix()
        private val relative = Matrix()
        private val reflection = Matrix()
        private val result = Matrix()
        private val at = IntArray(2)
        fun update(bar: View, player: View, bottomOnScreen: Int, mirrored: Boolean): Matrix? {
            playerGlobal.reset(); player.transformMatrixToGlobal(playerGlobal)
            barGlobal.reset(); bar.transformMatrixToGlobal(barGlobal)
            if (!barGlobal.invert(inverse)) return null
            relative.setConcat(inverse, playerGlobal)
            if (mirrored) {
                bar.getLocationOnScreen(at)
                reflection.setScale(1f, -1f)
                reflection.postTranslate(0f, (bottomOnScreen - at[1]).toFloat())
                result.setConcat(reflection, relative)
            } else result.set(relative)
            return result
        }
    }

    companion object {
        /** Dynamic glass samples on display pulses without an artificial FPS cap.
         * At most one asynchronous copy is in flight.
         */
        @Suppress("UNUSED_PARAMETER")
        @JvmStatic fun capsuleCopyIntervalMs(detailed: Boolean, failures: Int): Long = 0L

        /** No thumbnail cap: regional copies match screen pixels; full copies match the producer. */
        @JvmStatic fun surfaceCopySize(buffer: Rect, displayWidth: Int, displayHeight: Int,
            wholeSurface: Boolean): android.util.Size? {
            if (buffer.isEmpty || displayWidth <= 0 || displayHeight <= 0) return null
            return if (wholeSurface) android.util.Size(buffer.width(), buffer.height())
                else android.util.Size(displayWidth, displayHeight)
        }

        /** PixelCopy takes producer-buffer pixels, not the displayed/cropped View pixels. */
        @JvmStatic fun surfaceRegion(region: Rect, viewWidth: Int, viewHeight: Int, buffer: Rect): Rect? {
            if (viewWidth <= 0 || viewHeight <= 0 || buffer.isEmpty || region.isEmpty) return null
            val clipped = Rect(region)
            if (!clipped.intersect(0,0,viewWidth,viewHeight)) return null
            return Rect(buffer.left + (clipped.left.toLong()*buffer.width()/viewWidth).toInt(),
                buffer.top + (clipped.top.toLong()*buffer.height()/viewHeight).toInt(),
                buffer.left + ((clipped.right.toLong()*buffer.width()+viewWidth-1)/viewWidth).toInt(),
                buffer.top + ((clipped.bottom.toLong()*buffer.height()+viewHeight-1)/viewHeight).toInt())
        }
        private val directSurfaceGetters = java.util.WeakHashMap<Class<*>, java.lang.reflect.Method?>()
        private val relatedGetters = java.util.WeakHashMap<Class<*>, java.lang.reflect.Method?>()
        private val surfaceGetters = java.util.WeakHashMap<Class<*>, java.lang.reflect.Method?>()

        /** Prefer the public SimKit holder's decoder surface over the display holder.
         * Legacy/native SurfaceView implementations still use the ordinary holder.
         */
        @JvmStatic fun decoderSurface(player: SurfaceView): Surface? {
            try {
                val type = player.javaClass
                // LIVE SurfaceRenderV2 exposes its producer directly, unlike SimKit.
                if (!directSurfaceGetters.containsKey(type)) directSurfaceGetters[type] =
                    try { type.getMethod("getSurface").takeIf { Surface::class.java.isAssignableFrom(it.returnType) } }
                    catch (_: NoSuchMethodException) { null }
                val direct = directSurfaceGetters[type]?.invoke(player) as? Surface
                if (direct?.isValid == true) return direct
                if (!relatedGetters.containsKey(type)) relatedGetters[type] =
                    try { type.getMethod("getRelatedSurfaceHolder") } catch (_: NoSuchMethodException) { null }
                val holder = relatedGetters[type]?.invoke(player)
                if (holder != null) {
                    val holderType = holder.javaClass
                    if (!surfaceGetters.containsKey(holderType)) surfaceGetters[holderType] =
                        try { holderType.getMethod("getSurface") } catch (_: NoSuchMethodException) { null }
                    val surface = surfaceGetters[holderType]?.invoke(holder) as? Surface
                    if (surface?.isValid == true) return surface
                }
            } catch (_: ReflectiveOperationException) { } catch (_: RuntimeException) { }
            return player.holder.surface
        }
        /** Live glass is independent of the saved status-bar fill/shift mode. */
        @JvmStatic fun eligibleEdge(bar: View, player: View, visible: Rect): Boolean {
            return eligibleEdge(bar, player, visible, IntArray(2))
        }
        private fun eligibleEdge(bar: View, player: View, visible: Rect, at: IntArray): Boolean {
            if (!app.morphe.extension.tiktok.interaction.NativeVideoAmbient.reachesBar(bar, player)) return false
            bar.getLocationOnScreen(at)
            return app.morphe.extension.tiktok.interaction.NativeVideoAmbient.pictureBounds(player, visible)
        }
        /** Surface buffer pixels differ from the cropped/measured SurfaceView bounds. */
        @JvmStatic fun bufferStrip(buffer: Rect, viewHeight: Int, visibleBottom: Int, displayHeight: Int): Rect? {
            if (buffer.isEmpty || viewHeight <= 0 || visibleBottom <= 0 || displayHeight <= 0) return null
            val bottom = (buffer.top + visibleBottom.toLong() * buffer.height() / viewHeight)
                .coerceIn((buffer.top + 1).toLong(), buffer.bottom.toLong()).toInt()
            val height = (displayHeight.toLong() * buffer.height() / viewHeight).coerceAtLeast(1L).toInt()
            return Rect(buffer.left, (bottom - height).coerceAtLeast(buffer.top), buffer.right, bottom)
        }
    }
}
