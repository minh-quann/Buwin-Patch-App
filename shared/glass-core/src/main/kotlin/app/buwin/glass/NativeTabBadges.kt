package app.buwin.glass

import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier as JavaModifier
import java.util.Collections
import java.util.IdentityHashMap
import java.util.Objects
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared tab badge extractor and renderer for Liquid Glass bottom bars.
 * Supports native badge views (e.g. TikTok count/red dots), TextView badges,
 * Litho mounted Drawable text, getter-based counts, and accessibility descriptions.
 */
class NativeTabBadges(private val tab: View) {
    private class Getter(val owner: View, val method: Method)

    private val viewGetters = mutableListOf<Getter>()
    private val countGetters = mutableListOf<Getter>()
    private val idBadgeViews = mutableListOf<View>()
    private val views = mutableListOf<View>()

    init {
        discover(tab)
        refresh()
    }

    private fun discover(view: View) {
        for (name in VIEW_GETTERS) {
            try {
                val method = view.javaClass.getMethod(name)
                if (View::class.java.isAssignableFrom(method.returnType)) {
                    viewGetters.add(Getter(view, method))
                }
            } catch (_: NoSuchMethodException) {
            } catch (_: SecurityException) {
            }
        }
        for (name in COUNT_GETTERS) {
            try {
                val method = view.javaClass.getMethod(name)
                val rt = method.returnType
                if (rt == Int::class.javaPrimitiveType || Number::class.java.isAssignableFrom(rt)) {
                    countGetters.add(Getter(view, method))
                }
            } catch (_: NoSuchMethodException) {
            } catch (_: SecurityException) {
            }
        }
        if (view !== tab && isBadgeResourceId(view)) {
            idBadgeViews.add(view)
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                discover(view.getChildAt(i))
            }
        }
    }

    /** Getters may start returning a badge only after the first unread event. */
    fun refresh() {
        views.clear()
        for (getter in viewGetters) {
            try {
                val value = getter.method.invoke(getter.owner)
                if (value is View && !views.contains(value)) views.add(value)
            } catch (_: ReflectiveOperationException) {
            } catch (_: RuntimeException) {
            }
        }
        for (view in idBadgeViews) {
            if (!views.contains(view)) views.add(view)
        }
    }

    fun isBadge(view: View): Boolean = views.contains(view)

    /** Native badge view frames positioned relative to [icon] for direct canvas drawing. */
    fun frames(icon: View?): List<Frame> {
        if (icon == null || icon.width <= 0 || icon.height <= 0) return emptyList()
        val glyph = bounds(icon) ?: return emptyList()
        val result = mutableListOf<Frame>()
        for (view in views) {
            val alpha = visibleAlpha(view)
            if (alpha <= 0f || view.width <= 0 || view.height <= 0) continue
            val badge = bounds(view) ?: continue
            result.add(
                Frame(
                    view = view,
                    width = badge.width(),
                    height = badge.height(),
                    x = (badge.exactCenterX() - glyph.exactCenterX()) / glyph.width(),
                    y = (badge.exactCenterY() - glyph.exactCenterY()) / glyph.height(),
                    alpha = alpha,
                    content = content(view)
                )
            )
        }
        return result
    }

    /** Extracts a normalized badge string ("1".."9999+" or "•") or "" when none is active. */
    fun badgeText(): String {
        for (view in views) {
            if (visibleAlpha(view) <= 0f || view.width <= 0 || view.height <= 0) continue
            findTextBadge(view)?.let { return it }
            if (view !is ViewGroup || view.childCount == 0) return "•"
        }
        findTextBadge(tab)?.let { return it }
        for (getter in countGetters) {
            try {
                val value = getter.method.invoke(getter.owner)
                if (value is Number && value.toInt() > 0) return value.toInt().toString()
            } catch (_: ReflectiveOperationException) {
            } catch (_: RuntimeException) {
            }
        }
        findMountedDrawableBadge(tab)?.let { return it }
        findCustomViewBadgeText(tab)?.let { return it }
        findDescriptionBadge(tab)?.let { return it }
        return ""
    }

    private fun findTextBadge(view: View): String? {
        if (view.visibility != View.VISIBLE || view.alpha <= 0f) return null
        if (view is TextView) {
            val text = view.text?.toString()?.trim().orEmpty()
            if (text == "•" || BADGE_TEXT_PATTERN.matches(text)) return text
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findTextBadge(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun findMountedDrawableBadge(view: View, depth: Int = 0): String? {
        if (view.visibility != View.VISIBLE || view.alpha <= 0f || depth > 2) return null
        for (field in fields(view.javaClass)) {
            if (!Drawable::class.java.isAssignableFrom(field.type)) continue
            try {
                val drawable = field.get(view) as? Drawable ?: continue
                if (drawable === view.background || drawable === view.foreground || !drawable.isVisible) continue
                drawableText(drawable)?.let { return it }
            } catch (_: ReflectiveOperationException) {
            } catch (_: RuntimeException) {
            }
        }
        if (view is ViewGroup) {
            for (drawable in mountedDrawables(view)) {
                if (!drawable.isVisible) continue
                drawableText(drawable)?.let { return it }
            }
            for (i in 0 until view.childCount) {
                findMountedDrawableBadge(view.getChildAt(i), depth + 1)?.let { return it }
            }
        }
        return null
    }

    private fun findCustomViewBadgeText(view: View): String? {
        if (view.visibility != View.VISIBLE || view.alpha <= 0f) return null
        if (view !is TextView && view !is ViewGroup) {
            for (field in fields(view.javaClass)) {
                if (!CharSequence::class.java.isAssignableFrom(field.type)) continue
                try {
                    val text = (field.get(view) as? CharSequence)?.toString()?.trim().orEmpty()
                    if (text == "•" || BADGE_TEXT_PATTERN.matches(text)) return text
                } catch (_: ReflectiveOperationException) {
                } catch (_: RuntimeException) {
                }
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findCustomViewBadgeText(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun findDescriptionBadge(view: View): String? {
        if (view.visibility != View.VISIBLE || view.alpha <= 0f) return null
        extractBadgeFromDescription(view.contentDescription)?.let { return it }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findDescriptionBadge(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun bounds(view: View): Rect? {
        val rect = Rect(0, 0, view.width, view.height)
        if (view === tab) return rect
        val group = tab as? ViewGroup ?: return null
        var current: View = view
        while (current !== tab) {
            val parent = current.parent as? View ?: return null
            current = parent
        }
        group.offsetDescendantRectToMyCoords(view, rect)
        return rect
    }

    private fun visibleAlpha(view: View): Float {
        var alpha = 1f
        var current: View = view
        while (true) {
            if (current.visibility != View.VISIBLE) return 0f
            // The glass host hides the tab itself; keep descendant badge animations.
            if (current === tab) return alpha
            alpha *= current.alpha
            val parent = current.parent as? View ?: return 0f
            current = parent
        }
    }

    /** Immutable visual signature makes native count/visibility changes invalidate Compose. */
    class Frame internal constructor(
        private val view: View,
        private val width: Int,
        private val height: Int,
        private val x: Float,
        private val y: Float,
        private val alpha: Float,
        private val content: String
    ) {
        fun draw(canvas: Canvas, iconWidth: Float, iconHeight: Float) {
            val save = canvas.save()
            canvas.translate(
                iconWidth * (0.5f + x) - width / 2f,
                iconHeight * (0.5f + y) - height / 2f
            )
            val layer = canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), Math.round(alpha * 255f))
            view.draw(canvas)
            canvas.restoreToCount(layer)
            canvas.restoreToCount(save)
        }

        override fun equals(other: Any?): Boolean {
            if (other !is Frame) return false
            return view === other.view && width == other.width && height == other.height &&
                x == other.x && y == other.y && alpha == other.alpha && content == other.content
        }

        override fun hashCode(): Int = Objects.hash(view, width, height, x, y, alpha, content)
    }

    companion object {
        private val VIEW_GETTERS = arrayOf("getCountDotView", "getRedDotVIew", "getBadgeView", "getBadgeTextView")
        private val COUNT_GETTERS = arrayOf("getBadgeCount", "getUnreadCount", "getNotificationCount")
        private val BADGE_TEXT_PATTERN = Regex("[1-9][0-9]{0,3}\\+?")
        private val POSITIONAL_NOISE = Regex(
            "(?i)\\b(?:tab|page|item|thẻ|mục)\\s*\\d+\\s*(?:of|in|/|trong|trên)\\s*\\d+\\b|\\b\\d+\\s*(?:of|out of|trong|trên)\\s*\\d+\\b|\\b\\d+/\\d+\\b"
        )
        private val PLUS_COUNT = Regex("\\b([1-9][0-9]{0,3}\\+)")
        private val COUNT_BEFORE_KEYWORD = Regex(
            "(?i)(?:^|[,(:\\s])([1-9][0-9]{0,3})\\s*(?:unread|new|notification|notifications|message|messages|request|requests|alert|alerts|chưa đọc|chưa xem|mới|thông báo|tin nhắn|lời mời)\\b"
        )
        private val COUNT_AFTER_KEYWORD = Regex(
            "(?i)\\b(?:unread|new|notification|notifications|message|messages|request|requests|alert|alerts|chưa đọc|chưa xem|mới|thông báo|tin nhắn|lời mời)[^0-9]{0,16}([1-9][0-9]{0,3})(?:\\b|$)"
        )
        private val TRAILING_COMMA_COUNT = Regex(",\\s*([1-9][0-9]{0,3})\\s*$")
        private val UNREAD_DOT_HINT = Regex("(?i)\\b(?:unread|new notifications?|new activity|chưa đọc|thông báo mới)\\b")

        private val FIELDS = ConcurrentHashMap<Class<*>, Array<Field>>()
        private val TEXT_METHODS = ConcurrentHashMap<Class<*>, Method?>()

        private fun isBadgeResourceId(view: View): Boolean {
            val id = view.id
            if (id == View.NO_ID) return false
            val entry = try {
                view.resources.getResourceEntryName(id).lowercase()
            } catch (_: RuntimeException) {
                return false
            }
            if (entry.contains("icon") || entry.contains("avatar") || entry.contains("label") ||
                entry.contains("title") || entry.contains("button") || entry.contains("container") ||
                entry.contains("layout")
            ) return false
            return entry == "notification" || entry == "dot" || entry == "badge" ||
                entry.contains("badge") || entry.contains("count_dot") || entry.contains("red_dot") ||
                entry.contains("unread") || entry.contains("notif_dot") || entry.contains("notification_dot")
        }

        private fun content(view: View): String {
            val result = StringBuilder()
            if (view is TextView) result.append(view.text)
            result.append(':').append(view.drawableState?.contentHashCode() ?: 0)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i)
                    result.append('|').append(child.visibility).append(':').append(content(child))
                }
            }
            return result.toString()
        }

        internal fun extractBadgeFromDescription(description: CharSequence?): String? {
            val raw = description?.toString()?.trim().orEmpty()
            if (raw.isEmpty()) return null
            val cleaned = POSITIONAL_NOISE.replace(raw, " ").trim()
            if (cleaned.isEmpty()) return null
            PLUS_COUNT.find(cleaned)?.let { return it.groupValues[1] }
            COUNT_BEFORE_KEYWORD.find(cleaned)?.let { return it.groupValues[1] }
            COUNT_AFTER_KEYWORD.find(cleaned)?.let { return it.groupValues[1] }
            TRAILING_COMMA_COUNT.find(cleaned)?.let { return it.groupValues[1] }
            if (UNREAD_DOT_HINT.containsMatchIn(cleaned)) return "•"
            return null
        }

        private fun fields(type: Class<*>): Array<Field> = FIELDS.computeIfAbsent(type) { key ->
            val result = ArrayList<Field>()
            var c: Class<*>? = key
            while (c != null && !c.name.startsWith("android.") && c != Any::class.java) {
                for (f in c.declaredFields) {
                    if (JavaModifier.isStatic(f.modifiers) || f.type.isPrimitive) continue
                    try {
                        f.isAccessible = true
                        result.add(f)
                    } catch (_: RuntimeException) {
                    }
                }
                c = c.superclass
            }
            result.toTypedArray()
        }

        private fun mountedDrawables(host: ViewGroup): List<Drawable> {
            val result = ArrayList<Drawable>()
            val seen = Collections.newSetFromMap(IdentityHashMap<Drawable, Boolean>())
            for (field in fields(host.javaClass)) {
                try {
                    val store = field.get(host) ?: continue
                    if (store is View || store is android.content.Context || store is Drawable) continue
                    if (store is Array<*> || store is Iterable<*> || store is SparseArray<*>) {
                        collectEntries(store, host, result, seen)
                    } else {
                        for (array in fields(store.javaClass)) {
                            if (array.type == Array<Any>::class.java) {
                                collectEntries(array.get(store), host, result, seen)
                            }
                        }
                    }
                } catch (_: ReflectiveOperationException) {
                } catch (_: RuntimeException) {
                }
            }
            return result
        }

        private fun collectEntries(entries: Any?, host: View, result: MutableList<Drawable>, seen: MutableSet<Drawable>) {
            if (entries == null) return
            var count = 0
            when (entries) {
                is Array<*> -> for (entry in entries) {
                    if (count++ >= 512) break
                    collectItem(entry, host, result, seen)
                }
                is SparseArray<*> -> for (i in 0 until minOf(512, entries.size())) {
                    collectItem(entries.valueAt(i), host, result, seen)
                }
                is Iterable<*> -> for (entry in entries) {
                    if (count++ >= 512) break
                    collectItem(entry, host, result, seen)
                }
            }
        }

        private fun collectItem(item: Any?, host: View, result: MutableList<Drawable>, seen: MutableSet<Drawable>) {
            if (item == null || item is View) return
            if (item is Drawable) {
                if (item.callback === host && item.isVisible && seen.add(item)) result.add(item)
                return
            }
            for (field in fields(item.javaClass)) {
                if (field.type != Any::class.java && !Drawable::class.java.isAssignableFrom(field.type)) continue
                try {
                    val value = field.get(item)
                    if (value is Drawable && value.callback === host && value.isVisible && seen.add(value)) {
                        result.add(value)
                    }
                } catch (_: ReflectiveOperationException) {
                } catch (_: RuntimeException) {
                }
            }
        }

        private fun drawableText(drawable: Drawable): String? {
            val method = TEXT_METHODS.computeIfAbsent(drawable.javaClass) { cls ->
                try {
                    cls.getMethod("getText").takeIf { CharSequence::class.java.isAssignableFrom(it.returnType) }
                } catch (_: NoSuchMethodException) {
                    null
                }
            }
            if (method != null) {
                try {
                    val text = (method.invoke(drawable) as? CharSequence)?.toString()?.trim().orEmpty()
                    if (text == "•" || BADGE_TEXT_PATTERN.matches(text)) return text
                } catch (_: ReflectiveOperationException) {
                } catch (_: RuntimeException) {
                }
            }
            for (field in fields(drawable.javaClass)) {
                if (!CharSequence::class.java.isAssignableFrom(field.type)) continue
                try {
                    val text = (field.get(drawable) as? CharSequence)?.toString()?.trim().orEmpty()
                    if (text == "•" || BADGE_TEXT_PATTERN.matches(text)) return text
                } catch (_: ReflectiveOperationException) {
                } catch (_: RuntimeException) {
                }
            }
            return null
        }
    }
}

/** Renders a count pill or unread dot badge over a Liquid Glass tab icon. */
@Composable
fun GlassTabBadge(badge: String, modifier: Modifier = Modifier) {
    if (badge.isEmpty()) return
    if (badge == "•") {
        Box(
            modifier = modifier
                .size(8.dp)
                .background(Color(0xFFE41E3F), CircleShape)
        )
    } else {
        Box(
            modifier = modifier
                .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                .background(Color(0xFFE41E3F), CircleShape)
                .padding(horizontal = 4.dp, vertical = 1.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                badge,
                style = TextStyle(
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
    }
}
