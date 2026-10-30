# Instagram Reels with floating glass: native status inset and header

The Honor read-only hierarchy shows `clips_viewer_container`, the native pager and video at y=144, and a separate `clips_viewer_action_bar`. The installed APK's `ClipsViewerActionBar.setBackgroundState` sets a Drawable on its A05 child. This is independent of the native video decoder.

While the floating glass bar's selected tab is Reels, the existing bar-heights bridge supplies zero status inset. Android status icons remain visible; no fullscreen visibility flag is set. The viewer performs its own layout instead of scaling or translating the decoder. Stories and other tabs retain their native inset.

`ReelsGlassHeader` clears the native header background and full-width direct child backgrounds. Native header controls stay below the actual status inset. Backgrounds, translation, window status color and contrast policy restore when leaving Reels, detaching or leaving the activity. Background replacement by Instagram is tracked. No extra dark status overlay is added.

The current Compose native glass renderer, gesture callbacks and feed-scroll settings are retained. The local regression runner uses the full Java/Kotlin extension build, not the legacy Java-only compiler. Cached Robolectric SDKs 28/30/35/37 are enabled; unavailable 23/29 are excluded.

Validation: full extension build and Reels/glass unit regressions; bundle loader check at packaging. Screenshots and APK inspection preceded installation of this runtime, so phone appearance after repatching remains unverified. Facebook's independent observed ShapeDrawable/caption fix is included in the same MPP.
