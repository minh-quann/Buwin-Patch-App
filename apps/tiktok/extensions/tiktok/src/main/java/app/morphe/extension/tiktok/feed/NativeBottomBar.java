/* Copyright 2026 Buwin contributors */
package app.morphe.extension.tiktok.feed;

import android.graphics.Canvas;
import android.view.View;

public final class NativeBottomBar {
    private NativeBottomBar() {}

    public static int heightSpec(View bar, int spec) {
        return NativeGlassBar.heightSpec(bar, spec);
    }

    public static void drawBackground(View bar, Canvas canvas) {
        NativeGlassBar.draw(bar, canvas);
    }
}
