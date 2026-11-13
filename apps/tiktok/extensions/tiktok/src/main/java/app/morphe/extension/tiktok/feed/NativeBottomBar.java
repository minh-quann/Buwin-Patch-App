/* Copyright 2026 Buwin contributors */
package app.morphe.extension.tiktok.feed;

import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;
import java.util.WeakHashMap;
import app.morphe.extension.shared.ResourceIdCache;

public final class NativeBottomBar {
    private static final ResourceIdCache IDS = new ResourceIdCache();
    private static final WeakHashMap<View, int[]> OWNED = new WeakHashMap<>();
    private static final String[] SCRUB_CHROME = {"video_seek_duration_mask", "video_seek_duration"};

    private NativeBottomBar() {}

    public static void measureFeed(ViewGroup mask) {
        View bar = tabs(mask);
        NativeGlassBar.clearPageFooters(mask);
        boolean active = NativeGlassBar.isGlass() && bar != null && NativeGlassBar.isHome(bar)
                && bar.getParent() == mask && bar.getVisibility() == View.VISIBLE;
        int reserved = active ? NativeGlassBar.reservedHeight(bar) : 0;
        int nativeHeight = active ? bar.getLayoutParams().height : 0;
        View strip = find(mask, "47.7.3:col");
        View pager = find(mask, "viewpager_container");
        if (strip != null && pager != null && strip.getParent() == pager) {
            ViewGroup.LayoutParams params = strip.getLayoutParams();
            int base = original(strip, params.height);
            if (base > 0) {
                if (nativeHeight <= 0) nativeHeight = base;
                params.height = owned(strip, base, active ? reserved : base, active);
            }
        }

        View seek = find(mask, "video_seek_bar");
        if (seek != null && seek.getParent() == mask
                && seek.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) seek.getLayoutParams();
            int base = original(seek, params.bottomMargin);
            int height = params.height > 0 ? params.height : seek.getMeasuredHeight();
            int margin = reserved - height / 2 + 1;
            params.bottomMargin = owned(seek, base, margin, active);
        }

        int lift = Math.max(0, reserved - nativeHeight);
        for (String name : SCRUB_CHROME) {
            View chrome = find(mask, name);
            if (chrome == null || chrome.getParent() != mask
                    || !(chrome.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) continue;
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) chrome.getLayoutParams();
            int base = original(chrome, params.bottomMargin);
            params.bottomMargin = owned(chrome, base, base + lift, active);
        }
    }

    static View tabs(View mask) {
        if (!(mask instanceof ViewGroup)) return null;
        View bar = find((ViewGroup) mask, "47.7.3:opn");
        return bar != null && bar.getParent() == mask ? bar : null;
    }

    private static View find(ViewGroup mask, String name) {
        int id = IDS.resolve(mask.getResources(), mask.getContext().getPackageName(), name, false);
        return id == 0 ? null : mask.findViewById(id);
    }

    private static int original(View view, int value) {
        int[] owned = OWNED.get(view);
        return owned != null && value == owned[1] ? owned[0] : value;
    }

    private static int owned(View view, int base, int target, boolean active) {
        if (!active) {
            OWNED.remove(view);
            return base;
        }
        int[] previous = OWNED.get(view);
        if (previous == null || previous[0] != base || previous[1] != target) {
            OWNED.put(view, new int[]{base, target});
        }
        return target;
    }

    public static int heightSpec(View bar, int spec) {
        return NativeGlassBar.heightSpec(bar, spec);
    }

    public static void drawBackground(View bar, Canvas canvas) {
        NativeGlassBar.draw(bar, canvas);
    }
}
