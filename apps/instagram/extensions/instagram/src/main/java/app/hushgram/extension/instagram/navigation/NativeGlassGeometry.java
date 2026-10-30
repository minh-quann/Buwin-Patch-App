package app.hushgram.extension.instagram.navigation;

import android.graphics.RectF;

/** Layout dimensions only: compacting the controls must never scale the source scene. */
public final class NativeGlassGeometry {
    private NativeGlassGeometry() { }
    public static float inset(int width, float density, float progress) {
        return 16f * density + Math.max(0f, width - 32f * density) * 0.08f * progress;
    }
    public static float height(float density, float progress) {
        float height = switch (app.hushgram.extension.instagram.settings.Settings.GLASS_TAB_BAR_HEIGHT.get()) {
            case COMPACT -> 48f;
            case TALL -> 64f;
            default -> 56f;
        };
        return height * density * (1f - 0.18f * progress);
    }
    public static RectF bounds(int width, int height, float density, float progress) {
        float inset = inset(width, density, progress);
        float bottom = height - 16f * density;
        return new RectF(inset, bottom - height(density, progress), width - inset, bottom);
    }
}
