/* Native component bridge. Original Kyant/MEBIECO effects and gesture bodies. */
package app.morphe.extension.tiktok.glass

import app.buwin.glass.NativeTabSelection
import android.animation.ValueAnimator
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RenderNode
import android.os.SystemClock
import android.view.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithContent
import app.morphe.extension.tiktok.navigation.NativeTabBadges
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.*
import androidx.savedstate.*
import app.morphe.extension.tiktok.glass.resources.GlassResourceTable
import app.morphe.extension.tiktok.glass.mebieco.components.LiquidBottomTab
import app.morphe.extension.tiktok.glass.mebieco.components.LiquidBottomTabs
import app.morphe.extension.tiktok.feed.NativeGlassTouchDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import java.lang.ref.WeakReference
import java.util.WeakHashMap

import app.buwin.glass.AdaptiveGlassBarInk
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

internal object NativeLiquidTabs {
    fun nativeChildCount(bar: ViewGroup, count: Int): Int =
        if (count > 0 && bar.getChildAt(count - 1) is MirrorView) count - 1 else count
    private val hosts = WeakHashMap<View, Host>()
    private val queued = WeakHashMap<View, Any>()
    private val fadeLevels = WeakHashMap<View, Float>()
    fun prepare(bar: View, home: Boolean) {
        if (bar !is ViewGroup) return
        hosts[bar]?.let { it.setHomeTab(home); it.hideNativeTabs(); return }
        if (queued.containsKey(bar)) return
        val token = Any(); queued[bar] = token
        bar.post {
            if (queued[bar] !== token) return@post
            queued.remove(bar)
            if (bar.isAttachedToWindow && hosts[bar] == null) {
                try { hosts[bar] = Host(bar, home) }
                catch (e: RuntimeException) { android.util.Log.e("morphe: NativeGlass", "Original Kyant tabs could not attach", e) }
            }
        }
    }
    fun consumeTouch(bar: View, event: MotionEvent): Boolean = hosts[bar]?.ownedTouch(event) == true
    fun fade(bar: View, percent: Int): Boolean {
        val alpha = percent.coerceIn(0, 100) / 100f
        fadeLevels[bar] = alpha
        val host = hosts[bar] ?: return false
        host.foregroundAlpha = alpha
        host.hideNativeTabs()
        return true
    }
    fun release(bar: View) { queued.remove(bar); fadeLevels.remove(bar); hosts.remove(bar)?.close() }

    private class ScopedResources(private val original: Resources) : Resources(original.assets, original.displayMetrics, original.configuration) {
        override fun getText(id: Int): CharSequence = GlassResourceTable.text(id) ?: original.getText(id)
        override fun getText(id: Int, def: CharSequence?): CharSequence = GlassResourceTable.text(id) ?: original.getText(id, def)
    }
    private class GlassContext(base: Context) : ContextWrapper(base) {
        private val scoped = ScopedResources(base.resources)
        override fun getResources(): Resources = scoped
    }
    private class Owner : SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val controller = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry
        init { controller.performAttach(); controller.performRestore(null); registry.currentState = Lifecycle.State.RESUMED }
        fun close() { registry.currentState = Lifecycle.State.DESTROYED }
    }
    /** Native tab actions/accessibility stay intact; Compose owns gestures in its capsule. */
    private class MirrorView(context: Context) : AbstractComposeView(context) {
        private var contentBlock by mutableStateOf<(@Composable () -> Unit)?>(null)
        @Composable override fun Content() { contentBlock?.invoke() }
        fun setContent(block: @Composable () -> Unit) { contentBlock = block }
        var mirror = false
        override fun dispatchTouchEvent(event: MotionEvent): Boolean = if (mirror) super.dispatchTouchEvent(event) else false
    }
    private class Host(bar: ViewGroup, initialHome: Boolean) : ViewTreeObserver.OnPreDrawListener, NativeGlassTouchDispatcher.Receiver {
        private var compactProgress by mutableFloatStateOf(0f)
        private var compactTarget = false
        private var compactAnimator: ValueAnimator? = null
        private var scrollStartX = 0f
        private var scrollStartY = 0f
        private var observeScroll = false
        var home by mutableStateOf(initialHome)
            private set

        fun setHomeTab(value: Boolean) {
            if (home == value) return
            home = value
            backdropDirty = true
            compact(false)
            (barRef.get()?.parent as? View)?.requestLayout()
        }
        private var darkPage by mutableStateOf(initialHome)
        private val backdropNode = RenderNode("BuwinTikTokTabBackdrop")
        private var backdropDirty = true
        private val backdropBounds = Rect()
        private val backdropLocation = IntArray(2)
        private var backdropVersion by mutableIntStateOf(0)

        private val barRef = WeakReference(bar)
        private val tabs = (0 until bar.childCount).map { bar.getChildAt(it) }
        private val nativeBadges = tabs.map { NativeTabBadges(it) }
        private var badges by mutableStateOf<List<List<NativeTabBadges.Frame>>>(emptyList())
        private val original = tabs.map { it.alpha to it.importantForAccessibility }
        private val originalClipChildren = bar.clipChildren
        private val originalClipPadding = bar.clipToPadding
        private val owner = Owner()
        private val compose = MirrorView(GlassContext(bar.context))
        private val scope = CoroutineScope(AndroidUiDispatcher.Main + SupervisorJob())
        private val recomposer = Recomposer(scope.coroutineContext)
        private var selected by mutableIntStateOf(0)
        private val nativeSelection = NativeTabSelection(0)
        var foregroundAlpha by mutableFloatStateOf(fadeLevels[bar] ?: 1f)
        private var shifts by mutableStateOf<List<Offset>>(emptyList())
        private var icons by mutableStateOf<List<Bitmap>>(emptyList())
        private data class Artwork(val drawable: android.graphics.drawable.Drawable?, val state: Int,
            val width: Int, val height: Int)
        private val artwork = arrayOfNulls<Artwork>(tabs.size)
        private var closed = false
        private var ownsTouch = false
        private val touchWindowAt = IntArray(2)
        private val touchVisible = Rect()
        init {
            require(tabs.isNotEmpty()) { "Native bottom tabs are empty" }
            compose.id = View.generateViewId()
            bar.clipChildren = false; bar.clipToPadding = false
            compose.clipChildren = false; compose.clipToPadding = false
            // Keep TikTok's native accessibility actions; the copied component is visual.
            compose.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            compose.setViewTreeLifecycleOwner(owner)
            compose.setViewTreeSavedStateRegistryOwner(owner)
            compose.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            compose.setParentCompositionContext(recomposer)
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            compose.setContent {
                val source = rememberLayerBackdrop(onDraw = {
                    @Suppress("UNUSED_VARIABLE") val version = backdropVersion
                    drawIntoCanvas { canvas ->
                        val host = barRef.get() ?: return@drawIntoCanvas
                        if (home) {
                            canvas.nativeCanvas.drawColor(android.graphics.Color.BLACK)
                        } else if (backdropNode.hasDisplayList() && canvas.nativeCanvas.isHardwareAccelerated) {
                            canvas.nativeCanvas.drawRenderNode(backdropNode)
                        }
                    }
                })
                source.graphicsLayer.compositingStrategy = CompositingStrategy.Offscreen
                val backdrop = remember(source) { NativeFrameBackdrop(source) { backdropVersion } }
                Box(Modifier.fillMaxSize()) {
                Box(Modifier.fillMaxSize().layerBackdrop(source))
                val ink = AdaptiveGlassBarInk(backdrop, Modifier.matchParentSize(),
                    fallback = if (darkPage) Color.White else Color.Black,
                    knownInk = if (home) Color.White else null)
                val tabContent: @Composable RowScope.(Boolean) -> Unit = { active ->
                    tabs.forEachIndexed { index, tab ->
                        val tabInk = ink.value.copy(alpha = if (active || selected == index) 1f else 0.82f)
                        LiquidBottomTab(
                            onClick = {
                                if (!tab.isSelected) tab.performClick()
                                selected = nativeSelection.request(index, tabs.indexOfFirst { it.isSelected }, SystemClock.uptimeMillis())
                            },
                            modifier = Modifier.graphicsLayer {
                                val shift = shifts.getOrNull(index) ?: Offset.Zero
                                translationX = shift.x; translationY = shift.y
                            }
                        ) {
                            val artwork = icons.getOrNull(index)
                            artwork?.let { bitmap ->
                                Box((if (index == tabs.size / 2) Modifier.size(width = 48.dp, height = 34.dp) else Modifier.size(20.dp))
                                    .drawWithContent {
                                        drawContent()
                                        drawIntoCanvas { canvas ->
                                            badges.getOrNull(index)?.forEach { it.draw(canvas.nativeCanvas, size.width, size.height) }
                                        }
                                    }) {
                                    Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(),
                                        colorFilter = if (index == tabs.size / 2) null else ColorFilter.tint(tabInk))
                                }
                            }
                            val text = if (index == tabs.size / 2) "" else label(tab)
                            if (text.isNotBlank()) BasicText(text, style = TextStyle(tabInk, 12.sp))
                        }
                    }
                }
                LiquidBottomTabs(
                    selectedTabIndex = { selected },
                    onTabSelected = { index ->
                        // Compose owns pointer gestures; invoke the original native action once.
                        // Keep compatibility with the legacy native-first mirror path.
                        val nativeIndex = tabs.indexOfFirst { it.isSelected }
                        if (index in tabs.indices
                            && nativeIndex != index && selected != index) tabs[index].performClick()
                        selected = nativeSelection.request(index, nativeIndex, SystemClock.uptimeMillis())
                    },
                    backdrop = backdrop,
                    tabsCount = tabs.size,
                    isDark = darkPage,
                    floating = !home,
                    blurRadiusDp = 1f,
                    tintActiveContent = false,
                    activeContent = { tabContent(true) },
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                        .graphicsLayer {
                            alpha = foregroundAlpha
                            val scale = 1f - 0.22f * compactProgress
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                        }
                        .padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 12.dp)
                ) {
                    tabContent(false)
                }
                }
            }
            bar.addView(compose, ViewGroup.LayoutParams(0, 0))
            tabs.forEach { it.alpha = 0f }
            bar.viewTreeObserver.addOnPreDrawListener(this)
            layout(); sync()
            NativeGlassTouchDispatcher.attach(bar, this)
        }
        fun layout() {
            val bar = barRef.get() ?: return
            val width = bar.width.coerceAtLeast(1)
            val height = bar.height.coerceAtLeast(1)
            // The original pill can grow beyond 56dp. Its Compose host owns the full 76dp
            // frame, including the source's shadow/press space, not just the capsule bounds.
            if (compose.measuredWidth != width || compose.measuredHeight != height) {
                backdropDirty = true
                compose.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            }
            if (compose.left != 0 || compose.top != 0 || compose.right != width || compose.bottom != height) {
                compose.layout(0, 0, width, height)
            }
        }
        fun hideNativeTabs() {
            // Native fade/draw hooks may restore alpha after pre-draw. Only this
            // suppression is needed there; do not repeat badge/icon synchronization.
            tabs.forEach { if (it.alpha != 0f) it.alpha = 0f }
        }
        fun sync() {
            // Both TikTok's own tab animations and our foreground-fade traversal can write
            // alpha back to one after mounting. Suppress the native copy again immediately
            // before dispatchDraw; keep its bounds, visibility and click listeners intact.
            hideNativeTabs()
            nativeBadges.forEach { it.refresh() }
            // Resolve each small native subtree once for this pre-draw; the same
            // icon is used by badge geometry and artwork state synchronization.
            val frameIcons = tabs.map { icon(it) }
            badges = tabs.mapIndexed { i, _ -> nativeBadges[i].frames(frameIcons[i]) }
            if (tabs.indices.any { shifts.getOrNull(it) != Offset(tabs[it].translationX, tabs[it].translationY) }) {
                shifts = tabs.map { Offset(it.translationX, it.translationY) }
            }
            val index = tabs.indexOfFirst { it.isSelected }
            val acknowledged = nativeSelection.observe(index, SystemClock.uptimeMillis())
            if (selected != acknowledged) selected = acknowledged
            if (tabs.all { it.width > 0 && it.height > 0 }) {
                // TikTok swaps selected/unselected glyphs after navigation. A one-time
                // bitmap cache permanently leaves Home filled and the other tabs outlined.
                // Check five small native subtrees without allocating on unchanged frames.
                var changed: MutableList<Bitmap>? = null
                tabs.forEachIndexed { index, tab ->
                    val view = frameIcons[index]
                    val drawable = view?.drawable
                    val state = drawable?.state?.contentHashCode() ?: 0
                    val width = view?.width ?: 0
                    val height = view?.height ?: 0
                    val previous = artwork[index]
                    if (previous == null || previous.drawable !== drawable || previous.state != state
                        || previous.width != width || previous.height != height
                       ) {
                        val bitmap = if (view == null) Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                        else Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
                        val image = if (index == tabs.size / 2) tabArtwork(tab, false) ?: trimIcon(bitmap) else bitmap
                        val next = changed ?: icons.toMutableList().also { changed = it }
                        if (index < next.size) next[index] = image else next.add(image)
                        artwork[index] = Artwork(drawable, state, width, height)
                    }
                }
                changed?.let { icons = it }
            }
        }
        override fun onPreDraw(): Boolean {
            layout(); sync()
            val bar = barRef.get()
            if (bar != null && !app.morphe.extension.tiktok.feed.NativeGlassBar.prepareFrame(bar)) return false
            darkPage = home || (bar?.resources?.configuration?.uiMode?.and(0x30) == 0x20)
            if (!home && bar?.isShown == true && compose.width > 0 && compose.height > 0 &&
                (backdropDirty || NativeGlassBackdrop.needsRefresh(bar.rootView, bar))) {
                recordBackdrop(bar)
            }
            return true
        }
        private fun recordBackdrop(bar: View) {
            compose.getLocationInWindow(backdropLocation)
            backdropBounds.set(backdropLocation[0], backdropLocation[1],
                backdropLocation[0] + compose.width, backdropLocation[1] + compose.height)
            backdropNode.setPosition(0, 0, compose.width, compose.height)
            val canvas = backdropNode.beginRecording(compose.width, compose.height)
            try {
                NativeGlassBackdrop.draw(bar.rootView, bar, canvas, backdropBounds,
                    null, null, android.graphics.Color.TRANSPARENT)
            } finally {
                backdropNode.endRecording()
            }
            backdropDirty = false
            backdropVersion++
            compose.invalidate()
        }

        override fun observe(event: MotionEvent) {
            val bar = barRef.get() ?: return
            if (home || !bar.isShown || !bar.hasWindowFocus()) return
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    observeScroll = !NativeGlassTouchDispatcher.covered(bar) &&
                        bar.getGlobalVisibleRect(touchVisible) && event.rawY < touchVisible.top
                    scrollStartX = event.rawX
                    scrollStartY = event.rawY
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!observeScroll) return
                    val deltaY = event.rawY - scrollStartY
                    val slop = ViewConfiguration.get(bar.context).scaledTouchSlop * 2
                    if (kotlin.math.abs(deltaY) > slop &&
                        kotlin.math.abs(deltaY) > kotlin.math.abs(event.rawX - scrollStartX)) {
                        backdropDirty = true
                        compact(deltaY < 0)
                        scrollStartX = event.rawX
                        scrollStartY = event.rawY
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL,
                MotionEvent.ACTION_POINTER_DOWN -> observeScroll = false
            }
        }

        private fun compact(value: Boolean) {
            if (compactTarget == value) return
            compactTarget = value
            compactAnimator?.cancel()
            compactAnimator = ValueAnimator.ofFloat(compactProgress, if (value) 1f else 0f).apply {
                duration = 200L
                interpolator = android.view.animation.DecelerateInterpolator()
                addUpdateListener { compactProgress = it.animatedValue as Float }
                start()
            }
        }

        override fun dispatch(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                if (!app.morphe.extension.tiktok.feed.NativeGlassBar.isGlass()) return false
                val bar = barRef.get() ?: return false
                if (!bar.getGlobalVisibleRect(touchVisible) || !touchVisible.contains(event.rawX.toInt(), event.rawY.toInt())) return false
            }
            return ownedTouch(event, fromWindow = true)
        }
        fun ownedTouch(event: MotionEvent, fromWindow: Boolean = false): Boolean {
            if (!ownsTouch && event.actionMasked != MotionEvent.ACTION_DOWN) return false
            val bar = barRef.get() ?: return false
            if (closed || !bar.isShown || !compose.isAttachedToWindow) {
                if (ownsTouch) {
                    val cancel = MotionEvent.obtain(event); cancel.action = MotionEvent.ACTION_CANCEL
                    compose.mirror = true
                    try { compose.dispatchTouchEvent(cancel) }
                    finally { compose.mirror = false; cancel.recycle(); ownsTouch = false }
                    bar.parent?.requestDisallowInterceptTouchEvent(false)
                }
                return false
            }
            val copied = MotionEvent.obtain(event)
            try {
                if (fromWindow) {
                    bar.getLocationInWindow(touchWindowAt)
                    copied.offsetLocation(-touchWindowAt[0].toFloat(), -touchWindowAt[1].toFloat())
                }
                copied.offsetLocation(-compose.left.toFloat(), -compose.top.toFloat())
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val d = bar.resources.displayMetrics.density
                    val scale = 1f - 0.22f * compactProgress
                    val inset = (compose.width - (compose.width - 32*d) * scale) / 2f
                    val bottom = compose.height - 12*d * scale
                    ownsTouch = copied.x >= inset && copied.x < compose.width - inset
                        && copied.y >= bottom - 56*d * scale && copied.y < bottom
                    if (ownsTouch && fromWindow && NativeGlassTouchDispatcher.covered(bar)) ownsTouch = false
                    if (ownsTouch) bar.parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (!ownsTouch) return false
                // The original Compose detector receives DOWN first and owns the entire
                // stream, including moves outside the pill. The seek bar never sees it.
                val scale = 1f - 0.22f * compactProgress
                if (scale != 1f) {
                    val inverse = android.graphics.Matrix()
                    inverse.setScale(1f / scale, 1f / scale, compose.width / 2f, compose.height.toFloat())
                    copied.transform(inverse)
                }
                compose.mirror = true
                try { compose.dispatchTouchEvent(copied) }
                finally { compose.mirror = false }
                if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                    ownsTouch = false
                    bar.parent?.requestDisallowInterceptTouchEvent(false)
                } else bar.parent?.requestDisallowInterceptTouchEvent(true)
                return true
            } finally { copied.recycle() }
        }
        fun close() {
            closed = true
            backdropNode.discardDisplayList()
            compactAnimator?.cancel()
            if (ownsTouch) barRef.get()?.parent?.requestDisallowInterceptTouchEvent(false)
            ownsTouch = false
            val bar = barRef.get()
            if (bar != null) {
                NativeGlassTouchDispatcher.detach(bar, this)
                if (bar.viewTreeObserver.isAlive) {
                    bar.viewTreeObserver.removeOnPreDrawListener(this)
                }
                bar.clipChildren = originalClipChildren; bar.clipToPadding = originalClipPadding
                tabs.forEachIndexed { i, tab -> tab.alpha = original[i].first; tab.importantForAccessibility = original[i].second }
                compose.disposeComposition()
                bar.post { bar.removeView(compose) }
            }
            owner.close()
            recomposer.cancel(); scope.cancel()
        }
        // MEBIECO supplies a separate activeTabIcons set to activeContent. An outline
        // bitmap tinted white is still an outline: waiting for TikTok's actual selection
        // to replace it cannot fill the icon while the finger is still down.
        private fun tabArtwork(tab: View, filled: Boolean): Bitmap? {
            val key = app.morphe.extension.tiktok.navigation.BottomTabLabels.keyFor(tab)
            val middle = tab === tabs.getOrNull(tabs.size / 2)
            val name = if (middle) "color_create" else when (key) {
                "HOME" -> "home"
                "FRIENDS" -> "friends"
                "INBOX" -> "inbox"
                "PROFILE" -> "profile"
                "MALL" -> "bag"
                else -> return null
            }
            val resources = tab.resources
            val suffix = if (filled && !middle) "_fill" else ""
            val theme = "dark" // Neutral white artwork follows the shared bar ink on GPU.
            // A side-by-side install can rename the manifest package while the native
            // resource table keeps TikTok's package. Resolve from the original bar ID.
            val resourcePackage = try { resources.getResourcePackageName(barRef.get()?.id ?: tab.id) }
                catch (_: Resources.NotFoundException) { tab.context.packageName }
            val id = resources.getIdentifier("icon_bitmap_exp_02_icon_${name}${suffix}_${theme}", "raw", resourcePackage)
            if (id == 0) return null
            return try { resources.openRawResource(id).use { android.graphics.BitmapFactory.decodeStream(it) }?.let { if (middle) trimIcon(it) else it } }
            catch (_: Resources.NotFoundException) { null }
        }
        private fun label(view: View): String {
            if (view.visibility != View.VISIBLE || nativeBadges.any { it.isBadge(view) }) return ""
            if (view is android.widget.TextView) return view.text.toString()
            if (view is ViewGroup) return (0 until view.childCount).map { label(view.getChildAt(it)) }.filter { it.isNotBlank() }.joinToString(" ")
            return ""
        }
        // Native ImageView padding can make the middle glyph tiny even in a larger
        // Compose box. Trim its transparent margins once, when copying tab artwork.
        private fun trimIcon(bitmap: Bitmap): Bitmap {
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            var left = bitmap.width; var top = bitmap.height; var right = -1; var bottom = -1
            for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
                if ((pixels[y * bitmap.width + x] ushr 24) > 16) {
                    left = minOf(left, x); top = minOf(top, y)
                    right = maxOf(right, x); bottom = maxOf(bottom, y)
                }
            }
            return if (right >= left && bottom >= top) Bitmap.createBitmap(bitmap, left, top, right-left+1, bottom-top+1) else bitmap
        }
        private fun icon(view: View): android.widget.ImageView? {
            if (view.visibility != View.VISIBLE || nativeBadges.any { it.isBadge(view) }) return null
            if (view is android.widget.ImageView && view.width > 0 && view.height > 0 && view.drawable != null) return view
            if (view is ViewGroup) for (i in 0 until view.childCount) icon(view.getChildAt(i))?.let { return it }
            return null
        }
    }
}
