package app.hushgram.extension.instagram.glass

import android.content.Context
import android.os.Build
import app.hushgram.extension.instagram.settings.Settings
import app.hushgram.extension.instagram.misc.GlassFeedScroll
import app.hushgram.extension.shared.settings.HushgramPause

internal object InstagramGlass {
    fun isGlass() = Build.VERSION.SDK_INT >= 31 && Settings.GLASS_TAB_BAR.get() &&
        Settings.GLASS_TAB_BAR_LIQUID.get() && !HushgramPause.isPaused()
    fun shrinks() = Settings.GLASS_FEED_SCROLL.get() == GlassFeedScroll.SHRINK
}
internal object InstagramTheme {
    fun on(context: Context?): Boolean = context?.let { app.buwin.glass.HostGlassTheme.isDark(it) } ?: false
}
