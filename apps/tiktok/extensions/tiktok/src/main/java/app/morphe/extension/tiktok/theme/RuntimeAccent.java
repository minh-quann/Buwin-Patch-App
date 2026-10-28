package app.morphe.extension.tiktok.theme;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.Build;
import android.util.TypedValue;
import androidx.core.graphics.ColorUtils;
import app.morphe.extension.tiktok.settings.Settings;

/** Runtime override of semantic accent tokens, never a global red-pixel filter. */
public final class RuntimeAccent {
    private RuntimeAccent() { }
    private static String cachedText;
    private static Integer cachedColor;

    public static boolean validCustom(String text) {
        return text != null && text.trim().matches("#[0-9a-fA-F]{6}");
    }

    /** Null preserves the colors already baked into the APK, including patch options. */
    public static Integer selected(Context context) {
        return selectedFromResources(context == null ? null : context.getResources());
    }

    private static Integer selectedFromResources(Resources resources) {
        String mode = Settings.ACCENT_COLOR.get();
        if ("patched".equals(mode)) return null;
        if ("wallpaper".equals(mode)) {
            if (resources == null || Build.VERSION.SDK_INT < 31) return null;
            return resources.getColor(android.R.color.system_accent1_500, null);
        }
        String text = "custom".equals(mode) ? Settings.ACCENT_CUSTOM_COLOR.get() : mode;
        synchronized (RuntimeAccent.class) {
            if (!text.equals(cachedText)) {
                cachedText = text;
                cachedColor = validCustom(text) ? Color.parseColor(text.trim()) : null;
            }
            return cachedColor;
        }
    }

    public static int color(Context context, int fallback) {
        Integer color = selected(context);
        return color == null ? fallback : color;
    }

    // 47.4.3 TUX semantic names and their dark/light palette aliases, verified against
    // the native UIShapePrimary/UITextPrimary table. Danger tokens are excluded.
    public static boolean accentToken(String name) {
        return switch (name) {
            case "a0x", "a0y", "a0z", "a10", "a11", "a2r", "a2s",
                 "ah5", "ah6", "ah7", "ah8", "ah9", "aix", "aiy",
                 "awd", "awe", "awf", "awg", "awh", "ay6", "ay7" -> true;
            default -> false;
        };
    }

    /** Called immediately after native Theme.resolveAttribute, before native color caching. */
    public static void resolved(Resources.Theme theme, int attr, TypedValue value) {
        try {
            if (value.type < TypedValue.TYPE_FIRST_COLOR_INT || value.type > TypedValue.TYPE_LAST_COLOR_INT) return;
            Integer target = selectedFromResources(theme.getResources());
            if (target == null || !accentToken(theme.getResources().getResourceEntryName(attr))) return;
            Resources resources = theme.getResources();
            String pkg = resources.getResourcePackageName(attr);
            int primary = resources.getIdentifier("a0x", "attr", pkg);
            TypedValue base = new TypedValue();
            int baseline = theme.resolveAttribute(primary, base, true)
                    && base.type >= TypedValue.TYPE_FIRST_COLOR_INT && base.type <= TypedValue.TYPE_LAST_COLOR_INT
                    ? base.data : 0xfffe2c55;
            int original = value.data;
            value.data = shade(original, target, baseline);
            if (value.data != original) value.resourceId = 0;
        } catch (RuntimeException ignored) {
            // An unknown resource or unavailable startup context must retain native behavior.
        }
    }

    public static int shade(int source, int target) {
        return shade(source, target, 0xfffe2c55);
    }

    public static int shade(int source, int target, int baseline) {
        if ((source & 0xffffff) == (baseline & 0xffffff)) return (source & 0xff000000) | (target & 0xffffff);
        float[] from = new float[3], to = new float[3], base = new float[3];
        ColorUtils.colorToHSL(source, from);
        // White/grey contrast overrides in native accessibility themes keep their meaning.
        if (from[1] < .05f) return source;
        ColorUtils.colorToHSL(target, to);
        ColorUtils.colorToHSL(baseline, base);
        if (base[1] < .05f) ColorUtils.colorToHSL(0xfffe2c55, base);
        from[0] = (to[0] + from[0] - base[0] + 360f) % 360f;
        from[1] = Math.max(0f, Math.min(1f, from[1] * to[1] / base[1]));
        from[2] = Math.max(0f, Math.min(1f, from[2] + to[2] - base[2]));
        return (source & 0xff000000) | (ColorUtils.HSLToColor(from) & 0xffffff);
    }
}
