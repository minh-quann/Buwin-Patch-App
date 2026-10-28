/* Copyright 2026 Buwin contributors. */
package app.morphe.extension.tiktok.glass

import android.content.res.Resources
import android.graphics.Canvas
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import app.morphe.extension.shared.ResourceIdCache
import kotlin.math.roundToInt

/** Transparent native UI above the direct live player, bounded to the glass source region.
 * Record whole UI subtrees so their own dispatchDraw/drawChild policy stays native.
 * Never replay scene/player backgrounds or a full-size cover over the live video.
 */
internal class NativeChromeBackdrop {
    private val ids = ResourceIdCache()
    private var resources: Resources? = null
    private var resourcePackage = ""
    private var roots = emptySet<Int>()
    private var playerId = 0
    private val at = IntArray(2)
    private val barAt = IntArray(2)
    private var visited = 0
    private var maxIcon = 0
    private var foreground: View? = null

    fun draw(bar: View, player: View?, canvas: Canvas) {
        val root = bar.rootView
        resolve(bar)
        foreground = (bar.parent as? ViewGroup)?.let { app.morphe.extension.tiktok.feed.NativeBottomBar.glassForeground(it) }
        visited = 0
        maxIcon = (96 * bar.resources.displayMetrics.density).roundToInt()
        root.getLocationInWindow(at); bar.getLocationInWindow(barAt)
        val saved = canvas.save()
        try {
            canvas.clipRect(0, 0, bar.width, bar.height)
            canvas.translate((at[0] - barAt[0]).toFloat(), (at[1] - barAt[1]).toFloat())
            visit(root, bar, player, canvas)
        } finally {
            canvas.restoreToCount(saved)
            foreground = null // Do not retain a native seek view or its Activity between frames.
        }
    }
    private fun resolve(bar: View) {
        if (resources === bar.resources && resourcePackage == bar.context.packageName) return
        resources = bar.resources; resourcePackage = bar.context.packageName
        roots = listOf("desc", "videomusiccoverblock", "47.4.3:bqr", "47.4.3:mud",
            "47.4.3:o7a", "47.4.3:ljb", "47.4.3:f92", "47.4.3:r_m",
            "47.4.3:o3v", "47.4.3:stb").map {
                ids.resolve(bar.resources, resourcePackage, it, false)
            }.filter { it != 0 }.toSet()
        playerId = ids.resolve(bar.resources, resourcePackage, "player_view", false)
    }
    private fun ancestorOf(view: View, child: View?): Boolean {
        var current = child
        while (current != null) {
            if (current === view) return true
            current = current.parent as? View
        }
        return false
    }
    private fun visit(view: View, excluded: View, player: View?, canvas: Canvas) {
        if (view === excluded || view === foreground || view === player || view is SurfaceView || view is TextureView
            || (playerId != 0 && view.id == playerId) || view.visibility != View.VISIBLE
            || view.alpha <= .001f || view.width <= 0 || view.height <= 0 || visited++ >= 1600) return
        val group = view as? ViewGroup
        val outside = canvas.quickReject(0f, 0f, view.width.toFloat(), view.height.toFloat())
        if (outside && (group == null || group.clipChildren)) return
        val nativeRoot = view.id in roots && !ancestorOf(view, excluded) && !ancestorOf(view, player) && !ancestorOf(view, foreground)
        val icon = view.javaClass.name == "com.bytedance.tux.icon.TuxIconView" ||
            (view is ImageView && view.width <= maxIcon && view.height <= maxIcon)
        val saved = canvas.save()
        try {
            // View.draw itself does not apply the View's alpha; its parent normally does.
            if (view.alpha < 1f) canvas.saveLayerAlpha(null, (view.alpha * 255).roundToInt())
            if (nativeRoot || view is TextView || icon) {
                if (!outside) view.draw(canvas)
                return
            }
            if (group == null) return // Opaque scene/cover/footer backgrounds are not chrome.
            if (group.clipChildren) canvas.clipRect(0, 0, group.width, group.height)
            if (group.clipToPadding && (group.paddingLeft != 0 || group.paddingTop != 0 ||
                        group.paddingRight != 0 || group.paddingBottom != 0)) {
                canvas.clipRect(group.scrollX + group.paddingLeft, group.scrollY + group.paddingTop,
                    group.scrollX + group.width - group.paddingRight, group.scrollY + group.height - group.paddingBottom)
            }
            // Most groups have no elevation, so preserve the allocation-free native order.
            var elevated = false
            for (i in 0 until group.childCount) if (group.getChildAt(i).z != 0f) { elevated = true; break }
            if (elevated) {
                val children = (0 until group.childCount).map { group.getChildAt(it) }.sortedBy { it.z }
                for (child in children) child(group, child, excluded, player, canvas)
            } else for (i in 0 until group.childCount) child(group, group.getChildAt(i), excluded, player, canvas)
        } finally { canvas.restoreToCount(saved) }
    }
    private fun child(parent: ViewGroup, view: View, excluded: View, player: View?, canvas: Canvas) {
        val saved = canvas.save()
        try {
            canvas.translate((view.left - parent.scrollX).toFloat(), (view.top - parent.scrollY).toFloat())
            canvas.concat(view.matrix)
            if (parent.clipChildren) canvas.clipRect(0, 0, view.width, view.height)
            visit(view, excluded, player, canvas)
        } catch (_: RuntimeException) {
            // Decorative replay must never break video playback if a custom UI view refuses it.
        } finally { canvas.restoreToCount(saved) }
    }
}
