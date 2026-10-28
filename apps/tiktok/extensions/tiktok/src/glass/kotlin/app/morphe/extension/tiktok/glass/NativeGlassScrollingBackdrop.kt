/* Copyright 2026 Buwin contributors. Apache-2.0. */
package app.morphe.extension.tiktok.glass

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.BlendMode
import android.view.View
import app.morphe.extension.tiktok.interaction.NativeVideoAmbient
import app.morphe.extension.tiktok.interaction.NativeLivePreview
import app.morphe.extension.tiktok.settings.Settings
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.abs

/** Prepare bounded posters for adjacent native pages once; scrolling only mixes cached pixels. */
internal class NativeGlassThumbnailBackdrop(private val changed: Runnable) {
    private val entries = WeakHashMap<View,CachedGlassThumbnail>()
    private val offsets = WeakHashMap<View,Int>()
    private val weights = ArrayList<Pair<CachedGlassThumbnail,Float>>()
    private val visible = Rect()
    private val mix = android.graphics.Paint().apply { blendMode=BlendMode.PLUS }
    private var moving = false
    fun ready() = weights.isNotEmpty()
    fun scrolling() = moving
    fun animating() = false // Position, not a clock, owns the page transition.
    fun geometryChanged(): Boolean = offsets.any { (view,offset) -> NativeVideoAmbient.pageOffset(view) != offset }

    fun update(bar: View, players: List<View>, enabled: Boolean): Boolean {
        if (!enabled) return clear()
        val before=weights.toList(); val wasMoving=moving
        var newImage=false
        weights.clear(); offsets.clear(); moving=false
        val candidates = players.asSequence().filter { it.isAttachedToWindow && it.isShown && it.width>=bar.width/2
                && NativeVideoAmbient.feedCell(it)!=null && !NativeLivePreview.isFeedSurface(it) }
            .sortedBy { abs(NativeVideoAmbient.pageOffset(it)) }.distinctBy { NativeVideoAmbient.feedCell(it) }.take(4).toList()
        val stale=entries.keys.filter { it !in candidates }
        for (view in stale) { entries.remove(view)?.clear() }
        for (player in candidates) {
            val cell=NativeVideoAmbient.feedCell(player) ?: continue
            val offset=NativeVideoAmbient.pageOffset(player); offsets[player]=offset
            val weight=pageWeight(offset,cell.height)
            if (weight>0f && abs(offset)>1) moving=true
            if (!NativeVideoAmbient.settledPictureBounds(bar,player,visible)) { footers.remove(cell);continue }
            val cached=entries.getOrPut(player) {
                val owner=WeakReference(cell)
                CachedGlassThumbnail(Runnable { owner.get()?.invalidate(); changed.run() })
            }
            newImage = cached.update(bar,player,true) || newImage; cached.discardFade()
            footers[cell]=Footer(WeakReference(player),cached,WeakReference(bar))
            if (weight>0f && cached.ready() && cached.matches(NativeVideoAmbient.thumbnail(player))) weights.add(cached to weight)
        }
        return newImage || before!=weights || wasMoving!=moving
    }
    fun draw(canvas: Canvas, above: Boolean = false) {
        if (weights.isEmpty()) return
        val total=weights.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(0.0001f)
        // A PLUS layer mixes premultiplied alpha without dark seams in the upper mask.
        val layer=canvas.saveLayer(null,null)
        for ((cached,weight) in weights) {
            val alpha=(255f*weight/total).toInt()
            mix.alpha=alpha
            val part=canvas.saveLayer(null,mix)
            cached.draw(canvas,above)
            canvas.restoreToCount(part)
        }
        canvas.restoreToCount(layer)
    }
    fun invalidateTransition(bar: View) {
        if (Settings.GLASS_SMOOTH_EDGE.get()) (bar.parent as? View)?.invalidate(
            bar.left,bar.top-kotlin.math.ceil(8f*bar.resources.displayMetrics.density).toInt(),bar.right,bar.top)
    }
    fun clear(): Boolean {
        val had=weights.isNotEmpty()
        val owned=entries.values.toSet()
        footers.entries.removeAll { it.value.cached in owned }
        entries.values.forEach { it.clear() }; entries.clear(); weights.clear(); offsets.clear();moving=false
        return had
    }
    private class Footer(val source: WeakReference<View>, val cached: CachedGlassThumbnail, val bar: WeakReference<View>)
    companion object {
        private val footers=WeakHashMap<View,Footer>()
        @JvmStatic fun pageWeight(offset: Int, height: Int): Float =
            if (height<=0) 0f else (1f-abs(offset.toFloat())/height).coerceIn(0f,1f)
        /** After the native cell's children: fill only its reserved footer, which scrolls with it.
         * No Activity padding, extra overlay, frame readback or blur is done here.
         */
        fun drawCell(cell: View, canvas: Canvas) {
            val footer=footers[cell] ?: return
            val source=footer.source.get() ?: return
            val bar=footer.bar.get() ?: return
            if (!app.morphe.extension.tiktok.feed.NativeGlassBar.isGlass()
                || app.morphe.extension.tiktok.feed.NativeGlassBar.fullscreenVideo(cell) || Settings.glassBackgroundMode()=="black"
                || !footer.cached.matches(NativeVideoAmbient.thumbnail(source))) return
            val save=canvas.save()
            canvas.clipRect(0,0,cell.width,cell.height)
            canvas.translate(0f,(cell.height-bar.height).toFloat())
            footer.cached.draw(canvas)
            if (Settings.GLASS_SMOOTH_EDGE.get() && NativeVideoAmbient.pageOffset(source)!=0) footer.cached.draw(canvas,true)
            canvas.restoreToCount(save)
        }
    }
}
