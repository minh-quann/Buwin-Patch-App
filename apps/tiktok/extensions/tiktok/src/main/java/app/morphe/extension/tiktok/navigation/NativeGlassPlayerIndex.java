package app.morphe.extension.tiktok.navigation;

import android.graphics.Rect;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Reuse player discovery while scrolling; refresh geometry on every selection. */
public final class NativeGlassPlayerIndex {
    private final ArrayList<View> players = new ArrayList<>();
    private final ArrayDeque<View> queue = new ArrayDeque<>();
    private final Rect visible = new Rect(), overlap = new Rect();
    private View root;
    private boolean dirty = true;

    public void invalidate() { dirty = true; }
    public void clear() { root = null; players.clear(); queue.clear(); dirty = true; }
    public List<View> players() { return players; }

    public View find(View sourceRoot, View excluded, Rect band, boolean reuse) {
        boolean detached = false;
        if (sourceRoot.isAttachedToWindow()) for (View player : players) {
            if (!player.isAttachedToWindow()) { detached = true; break; }
        }
        if (!reuse || dirty || root != sourceRoot || detached) {
            root = sourceRoot; dirty = false; players.clear(); queue.clear(); queue.add(sourceRoot);
            int visited = 0;
            while (!queue.isEmpty() && visited++ < 1600) {
                View view = queue.removeFirst();
                if (view == excluded || (!reuse && (!view.isShown() || view.getAlpha() <= .01f))) continue;
                if (view instanceof TextureView || view instanceof SurfaceView) players.add(view);
                else if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
                }
            }
            queue.clear();
        }
        View best = null, underGlass = null;
        long area = 0, glassArea = 0;
        for (View view : players) {
            if (!view.isShown() || !opaqueEnough(view) || !view.getGlobalVisibleRect(visible)) continue;
            long next = (long) visible.width() * visible.height();
            if (next > area) { best = view; area = next; }
            overlap.set(visible);
            if (overlap.intersect(band)) {
                long nextGlass = (long) overlap.width() * overlap.height();
                if (nextGlass > glassArea) { underGlass = view; glassArea = nextGlass; }
            }
        }
        return underGlass != null ? underGlass : best;
    }

    private boolean opaqueEnough(View view) {
        for (View current = view; current != null; current = current.getParent() instanceof View
                ? (View) current.getParent() : null) {
            if (current.getAlpha() <= .01f) return false;
            if (current == root) break;
        }
        return true;
    }
}
