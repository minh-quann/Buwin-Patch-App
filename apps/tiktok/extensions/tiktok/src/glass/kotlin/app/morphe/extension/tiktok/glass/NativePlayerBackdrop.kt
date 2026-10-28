/* Copyright 2026 Buwin contributors. */
package app.morphe.extension.tiktok.glass

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import app.morphe.extension.tiktok.interaction.NativeLivePreview
import android.graphics.Paint
import android.graphics.Rect
import android.view.SurfaceView
import android.view.TextureView
import android.view.View

/** Fullscreen/LIVE optics compose the live player with transparent native UI.
 * Video remains a direct GPU texture/bounded SurfaceView copy. Chrome is recorded as
 * transparent UI subtrees, not scene backgrounds that can resurrect a static footer/cover.
 */
internal class NativePlayerBackdrop {
    private val replay = NativeGlassVideoBackdrop.ReplayTransform()
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val chrome = NativeChromeBackdrop()
    fun draw(bar: View, player: View?, canvas: Canvas, frame: Bitmap?, bounds: Rect) {
        drawVideo(bar, player, canvas, frame, bounds)
        chrome.draw(bar, player, canvas)
    }
    private fun drawVideo(bar: View, player: View?, canvas: Canvas, frame: Bitmap?, bounds: Rect) {
        // A LIVE SurfaceView is already composed behind the glass. If its bounded
        // PixelCopy is not ready, leave that native video visible through the lens
        // instead of replacing it with the ordinary video's opaque fallback.
        if (NativeLivePreview.isFeedSurface(player)) canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        else canvas.drawColor(Color.BLACK)
        player ?: return
        val transform = replay.update(bar, player, 0, false) ?: return
        val save = canvas.save()
        try {
            canvas.concat(transform)
            if (player is TextureView) {
                if (player.isAvailable && canvas.isHardwareAccelerated) player.draw(canvas)
            } else if (player is SurfaceView && frame != null && !frame.isRecycled) {
                canvas.drawBitmap(frame, null, bounds, image)
            }
        } finally { canvas.restoreToCount(save) }
    }
}
