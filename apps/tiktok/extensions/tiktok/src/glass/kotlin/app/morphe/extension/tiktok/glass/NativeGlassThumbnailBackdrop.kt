/* Copyright 2026 Buwin contributors. Apache-2.0. */
package app.morphe.extension.tiktok.glass

import android.graphics.*
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.TextureView
import android.view.View
import app.morphe.extension.tiktok.interaction.NativeVideoAmbient
import app.morphe.extension.tiktok.interaction.NativeLivePreview
import app.morphe.extension.shared.ResourceIdCache
import app.morphe.extension.tiktok.feed.SeeThroughStatusBar
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.min

/** Same Gaussian/mask graph as live, flattened once to a small bitmap on a worker.
 * Native views/drawables are recorded on UI; the worker owns only that immutable node.
 */
internal class CachedGlassThumbnail(private val changed: Runnable) {
    private val main = Handler(Looper.getMainLooper())
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val destination = RectF()
    private val visible = Rect()
    private val ids = ResourceIdCache()
    private var key: Bitmap? = null
    private val keyGeometry = Rect()
    private val keyTexture = Matrix()
    private var keyWidth = 0
    private var keyHeight = 0
    private var sourceWidth = 0
    private var sourceHeight = 0
    private var renderedKey: Bitmap? = null
    private var current: Bitmap? = null
    private var previous: Bitmap? = null
    private var width = 0
    private var height = 0
    private var padding = 0f
    private var rise = 0f
    private var started = 0L
    private var missingSince = 0L
    @Volatile private var generation = 0

    fun ready() = current != null
    fun matches(bitmap: Bitmap?) = renderedKey != null && renderedKey === bitmap
    fun discardFade() { previous = null }
    fun animating() = previous != null && SystemClock.uptimeMillis() - started < 180L

    fun update(bar: View, player: View?, enabled: Boolean): Boolean {
        if (!enabled || player == null || NativeLivePreview.isFeedSurface(player)) return clear()
        val now = SystemClock.uptimeMillis()
        if (!NativeVideoAmbient.settledPictureBounds(bar, player, visible)) {
            if (missingSince == 0L) missingSince = now
            return if (now - missingSince >= 300L) clear() else false
        }
        missingSince = 0L
        val bitmap = NativeVideoAmbient.thumbnail(player) ?: return false
        if (bitmap.isRecycled || bar.width <= 0 || bar.height <= 0) return false
        val texture = if (player is TextureView) player.getTransform(Matrix()) else Matrix()
        if (key === bitmap && kotlin.math.abs(keyGeometry.left-visible.left)<=2 && kotlin.math.abs(keyGeometry.top-visible.top)<=2
            && kotlin.math.abs(keyGeometry.right-visible.right)<=2 && kotlin.math.abs(keyGeometry.bottom-visible.bottom)<=2 && keyTexture == texture && keyWidth == bar.width && keyHeight == bar.height
            && sourceWidth == player.width && sourceHeight == player.height) return false
        keyGeometry.set(visible); keyTexture.set(texture)
        key = bitmap; keyWidth = bar.width; keyHeight = bar.height
        sourceWidth = player.width; sourceHeight = player.height
        width = bar.width; height = bar.height
        val density = bar.resources.displayMetrics.density
        rise = 8f * density; padding = ceil(24f * density)
        val scale = min(1f, 384f / width)
        val w = ceil(width * scale).toInt(); val h = ceil((height + padding) * scale).toInt()
        val raw = record(bar, player, bitmap, w, h, scale)
        val ticket = ++generation
        val seam = padding * scale; val start = (padding - rise) * scale
        val end = (padding + (height * 0.85f).coerceAtLeast(rise * 4f)) * scale
        val rowHeight = height.toFloat(); val pad = padding
        worker.execute {
            if (ticket != generation) { raw.discardDisplayList(); return@execute }
            var result: Bitmap? = null
            try {
                KyantProgressiveBlur().configure(raw, density * scale, start, seam, end)
                result = flatten(raw, w, h, scale, pad, rowHeight)
            } catch (error: RuntimeException) {
                android.util.Log.w("morphe: NativeGlass", "Thumbnail blur unavailable", error)
            } finally { raw.discardDisplayList() }
            val finished = result
            main.post {
                if (ticket != generation) finished?.recycle()
                else if (finished != null) {
                    previous = current; current = finished; renderedKey = bitmap; started = SystemClock.uptimeMillis()
                    changed.run()
                }
            }
        }
        return true
    }

    private fun record(bar: View, player: View, bitmap: Bitmap, w: Int, h: Int, scale: Float): RenderNode {
        val raw = RenderNode("MorpheThumbnailInput"); raw.setPosition(0,0,w,h)
        val canvas = raw.beginRecording(w,h)
        try {
            canvas.scale(scale,scale); canvas.translate(0f,padding)
            val replay = NativeGlassVideoBackdrop.ReplayTransform()
            val offset = NativeVideoAmbient.pageOffset(player)
            fun placement(view: View): Matrix? {
                val matrix = replay.update(bar,view,visible.bottom + offset,false) ?: return null
                matrix.postTranslate(0f,-offset.toFloat())
                return matrix
            }
            val at = IntArray(2); bar.getLocationOnScreen(at)
            val mirrored = visible.bottom < at[1] + height
            fun picture(reflect: Boolean) {
                val transform = placement(player) ?: return
                if (reflect) {
                    // Reflect around the settled bottom, independent of pager translation.
                    val reflection = Matrix().apply { setScale(1f,-1f); postTranslate(0f,(visible.bottom-at[1]).toFloat()) }
                    transform.setConcat(reflection,Matrix(transform))
                }
                canvas.concat(transform)
                if (player is TextureView) canvas.concat(player.getTransform(Matrix()))
                canvas.drawBitmap(bitmap,null,Rect(0,0,player.width,player.height),image)
            }
            val upper = canvas.save(); canvas.clipRect(0f,-padding,width.toFloat(),0f)
            picture(false); canvas.restoreToCount(upper)
            val lower = canvas.save(); canvas.clipRect(0,0,width,height)
            picture(mirrored); canvas.restoreToCount(lower)
            // Match the native bottom scrim just as the live input does.
            val pkg = try { player.resources.getResourcePackageName(player.id) }
                catch (_: android.content.res.Resources.NotFoundException) { player.context.packageName }
            val id = ids.resolve(player.resources,pkg,"gradual_bottom",false)
            val shade = if (id == 0) null else SeeThroughStatusBar.findCellRoot(player)?.findViewById<View>(id)
            val background = shade?.background
            if (shade != null && background != null && shade.isShown && shade.alpha > 0f) {
                val layer = canvas.saveLayer(0f,-padding,width.toFloat(),height.toFloat(),null)
                val placement = canvas.save()
                canvas.concat(placement(shade) ?: Matrix())
                val bounds = background.copyBounds()
                try { background.setBounds(0,0,shade.width,shade.height);background.draw(canvas) }
                finally { background.bounds = bounds;canvas.restoreToCount(placement) }
                val mask = Paint().apply {
                    shader = LinearGradient(0f,0f,0f,(height*0.65f).coerceAtLeast(rise*3f),Color.WHITE,Color.TRANSPARENT,Shader.TileMode.CLAMP)
                    blendMode = BlendMode.DST_IN
                }
                canvas.drawRect(0f,-padding,width.toFloat(),height.toFloat(),mask)
                canvas.restoreToCount(layer)
            }
        } finally { raw.endRecording() }
        return raw
    }

    fun draw(canvas: Canvas, above: Boolean = false) {
        val bitmap = current ?: return
        val save = canvas.save()
        canvas.clipRect(0f,if (above) -rise else 0f,width.toFloat(),if (above) 0f else height.toFloat())
        destination.set(0f,-padding,width.toFloat(),height.toFloat())
        val progress = ((SystemClock.uptimeMillis()-started)/180f).coerceIn(0f,1f)
        if (previous != null) {
            // Preserve the upper mask's alpha while mixing two cached images.
            val layer=canvas.saveLayer(destination,null)
            image.alpha=(255*(1f-progress)).toInt()
            canvas.drawBitmap(previous!!,null,destination,image)
            image.alpha=(255*progress).toInt();image.blendMode=BlendMode.PLUS
            canvas.drawBitmap(bitmap,null,destination,image)
            image.alpha=255;image.blendMode=BlendMode.SRC_OVER
            canvas.restoreToCount(layer)
        } else canvas.drawBitmap(bitmap,null,destination,image)
        if (progress >= 1f) previous=null
        canvas.restoreToCount(save)
    }

    fun invalidateTransition(bar: View) {
        (bar.parent as? View)?.invalidate(bar.left,bar.top-ceil(rise).toInt(),bar.right,bar.top)
    }
    fun clear(): Boolean {
        if (key == null && current == null && previous == null) return false
        val hadImage = current != null
        generation++;key=null;renderedKey=null;current=null;previous=null;missingSince=0L
        return hadImage
    }

    companion object {
        private val worker = Executors.newSingleThreadExecutor { task ->
            Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);task.run() },"MorpheThumbnailBlur").apply { isDaemon=true }
        }
        private fun flatten(raw: RenderNode, w: Int, h: Int, scale: Float, padding: Float, rowHeight: Float): Bitmap {
            val reader = ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
            val renderer = HardwareRenderer(); val root = RenderNode("MorpheThumbnailOutput")
            try {
                root.setPosition(0,0,w,h)
                val canvas = root.beginRecording(w,h)
                try {
                    canvas.drawRenderNode(raw)
                    canvas.scale(scale,scale);canvas.translate(0f,padding)
                    val shade = Paint().apply { shader=LinearGradient(0f,0f,0f,rowHeight,
                        Color.TRANSPARENT,0x55000000,Shader.TileMode.CLAMP) }
                    canvas.drawRect(0f,0f,w/scale,rowHeight,shade)
                } finally { root.endRecording() }
                renderer.setOpaque(false);renderer.setSurface(reader.surface);renderer.setContentRoot(root)
                renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
                val image = checkNotNull(reader.acquireLatestImage())
                try {
                    val buffer = checkNotNull(image.hardwareBuffer)
                    try {
                        val bitmap = checkNotNull(Bitmap.wrapHardwareBuffer(buffer,null))
                        try { return checkNotNull(bitmap.copy(Bitmap.Config.ARGB_8888,false)) }
                        finally { bitmap.recycle() }
                    } finally { buffer.close() }
                } finally { image.close() }
            } finally { renderer.destroy();root.discardDisplayList();reader.close() }
        }
    }
}
