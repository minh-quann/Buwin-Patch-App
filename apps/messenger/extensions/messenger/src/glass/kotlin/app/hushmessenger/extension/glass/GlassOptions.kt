package app.hushmessenger.extension.glass

import android.content.res.Configuration
import app.hushmessenger.extension.MessengerGlass

/** Messenger has floating tabs only. TikTok's viewport modes are intentionally separate. */
internal object GlassOptions {
    object LIQUID_GLASS_COLLAPSE_ON_SCROLL { fun get() = false }
}
internal object MessengerTheme {
    @JvmStatic fun on(): Boolean = (MessengerGlass.context()?.resources?.configuration?.uiMode ?: 0) and
        Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
}
