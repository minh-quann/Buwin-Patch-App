/* Copyright 2026 Buwin contributors */
package app.morphe.extension.tiktok.feed;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import java.util.WeakHashMap;
import android.os.Build;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.shared.settings.HushfeedPause;
import app.morphe.extension.tiktok.glass.NativeGlassRenderer;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.navigation.BottomTabLabels;
import app.morphe.extension.tiktok.settings.SettingsStatus;

public final class NativeGlassBar {
    private static final int HEIGHT_DP = 76;
    private static final WeakHashMap<View, Drawable> NATIVE_BACKGROUNDS = new WeakHashMap<>();

    private NativeGlassBar() {}

    public static boolean isGlass() {
        return Build.VERSION.SDK_INT >= 33 && SettingsStatus.videoOverlaysEnabled
                && !HushfeedPause.isPaused() && Settings.LIQUID_GLASS_BOTTOM_BAR.get();
    }

    static int heightSpec(View bar, int spec) {
        if (!isGlass()) {
            restoreBackground(bar);
            return spec;
        }
        clearBackground(bar);
        return View.MeasureSpec.makeMeasureSpec(reservedHeight(bar), View.MeasureSpec.EXACTLY);
    }

    static int reservedHeight(View bar) {
        return Math.round(HEIGHT_DP * bar.getResources().getDisplayMetrics().density);
    }

    static void draw(View bar, Canvas canvas) {
        if (isGlass()) {
            clearBackground(bar);
            boolean home = isHome(bar);
            if (home) {
                int save = canvas.save();
                canvas.clipRect(0, 0, bar.getWidth(), bar.getHeight());
                canvas.drawColor(Color.BLACK);
                canvas.restoreToCount(save);
            }
            NativeGlassRenderer.prepare(bar, home);
        } else {
            release(bar);
        }
    }

    private static boolean isHome(View bar) {
        if (!(bar instanceof ViewGroup)) return false;
        ViewGroup tabs = (ViewGroup) bar;
        for (int index = 0; index < tabs.getChildCount(); index++) {
            View tab = tabs.getChildAt(index);
            if (tab.isSelected() && "HOME".equals(BottomTabLabels.keyFor(tab))) return true;
        }
        return false;
    }

    public static boolean consumeTouch(View bar, MotionEvent event) {
        return isGlass() && NativeGlassRenderer.consumeTouch(bar, event);
    }

    public static int nativeChildCount(ViewGroup bar, int count) {
        return NativeGlassRenderer.nativeChildCount(bar, count);
    }

    static boolean fade(View bar, int percent) {
        return isGlass() && NativeGlassRenderer.fade(bar, percent);
    }

    private static void clearBackground(View bar) {
        Drawable background = bar.getBackground();
        if (background == null) return;
        NATIVE_BACKGROUNDS.put(bar, background);
        bar.setBackground(null);
    }

    private static void restoreBackground(View bar) {
        Drawable background = NATIVE_BACKGROUNDS.remove(bar);
        if (background != null && bar.getBackground() == null) bar.setBackground(background);
    }

    public static void release(View bar) {
        restoreBackground(bar);
        NativeGlassRenderer.release(bar);
    }
}
