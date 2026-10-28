package app.morphe.extension.tiktok.navigation;

import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Reads the original badges without depending on TikTok's obfuscated view class names. */
public final class NativeTabBadges {
    private final View tab;
    private final List<Getter> getters = new ArrayList<>();
    private final List<View> views = new ArrayList<>();

    public NativeTabBadges(View tab) {
        this.tab = tab;
        discover(tab);
        refresh();
    }

    private void discover(View view) {
        for (String name : new String[] {"getCountDotView", "getRedDotVIew"}) {
            try { getters.add(new Getter(view, view.getClass().getMethod(name))); }
            catch (NoSuchMethodException | SecurityException ignored) { }
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) discover(group.getChildAt(i));
        }
    }

    /** Getters may start returning a badge only after the first unread event. */
    public void refresh() {
        views.clear();
        for (Getter getter : getters) {
            try {
                Object value = getter.method.invoke(getter.owner);
                if (value instanceof View && !views.contains(value)) views.add((View) value);
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
    }

    public boolean isBadge(View view) { return views.contains(view); }

    public List<Frame> frames(View icon) {
        if (icon == null || icon.getWidth() <= 0 || icon.getHeight() <= 0) return Collections.emptyList();
        Rect glyph = bounds(icon);
        if (glyph == null) return Collections.emptyList();
        List<Frame> result = new ArrayList<>();
        for (View view : views) {
            float alpha = visibleAlpha(view);
            if (alpha <= 0 || view.getWidth() <= 0 || view.getHeight() <= 0) continue;
            Rect badge = bounds(view);
            if (badge == null) continue;
            result.add(new Frame(view, badge.width(), badge.height(),
                    (badge.exactCenterX() - glyph.exactCenterX()) / glyph.width(),
                    (badge.exactCenterY() - glyph.exactCenterY()) / glyph.height(),
                    alpha, content(view)));
        }
        return result;
    }

    private Rect bounds(View view) {
        Rect rect = new Rect(0, 0, view.getWidth(), view.getHeight());
        if (view == tab) return rect;
        if (!(tab instanceof ViewGroup)) return null;
        View current = view;
        while (current != tab) {
            if (!(current.getParent() instanceof View)) return null;
            current = (View) current.getParent();
        }
        ((ViewGroup) tab).offsetDescendantRectToMyCoords(view, rect);
        return rect;
    }

    private float visibleAlpha(View view) {
        float alpha = 1f;
        View current = view;
        while (true) {
            if (current.getVisibility() != View.VISIBLE) return 0;
            // The glass host hides the tab itself; keep descendant badge animations.
            if (current == tab) return alpha;
            alpha *= current.getAlpha();
            if (!(current.getParent() instanceof View)) return 0;
            current = (View) current.getParent();
        }
    }

    private static String content(View view) {
        StringBuilder result = new StringBuilder();
        if (view instanceof TextView) result.append(((TextView) view).getText());
        result.append(':').append(view.getDrawableState() == null ? 0 : java.util.Arrays.hashCode(view.getDrawableState()));
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                result.append('|').append(child.getVisibility()).append(':').append(content(child));
            }
        }
        return result.toString();
    }

    private static final class Getter {
        final View owner;
        final Method method;
        Getter(View owner, Method method) { this.owner = owner; this.method = method; }
    }

    /** Immutable visual signature makes native count/visibility changes invalidate Compose. */
    public static final class Frame {
        private final View view;
        private final int width, height;
        private final float x, y, alpha;
        private final String content;
        Frame(View view, int width, int height, float x, float y, float alpha, String content) {
            this.view = view; this.width = width; this.height = height;
            this.x = x; this.y = y; this.alpha = alpha; this.content = content;
        }
        public void draw(Canvas canvas, float iconWidth, float iconHeight) {
            int save = canvas.save();
            canvas.translate(iconWidth * (.5f + x) - width / 2f,
                    iconHeight * (.5f + y) - height / 2f);
            int layer = canvas.saveLayerAlpha(0, 0, width, height, Math.round(alpha * 255));
            view.draw(canvas);
            canvas.restoreToCount(layer);
            canvas.restoreToCount(save);
        }
        @Override public boolean equals(Object other) {
            if (!(other instanceof Frame)) return false;
            Frame f = (Frame) other;
            return view == f.view && width == f.width && height == f.height && x == f.x && y == f.y
                    && alpha == f.alpha && content.equals(f.content);
        }
        @Override public int hashCode() { return Objects.hash(view, width, height, x, y, alpha, content); }
    }
}
