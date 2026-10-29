/* Copyright 2026 Buwin contributors. */
package app.hushmessenger.extension.navigation;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.view.ViewGroup;
import java.util.ArrayList;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Facebook tabs are custom Views, not ImageViews (584: X.2Bp owns its glyph). */
public final class NativeTabArtwork {
    private NativeTabArtwork() { }

    public static Drawable drawable(View view) {
        if (view instanceof ImageView) return ((ImageView) view).getDrawable();
        Drawable fallback = null;
        for (Class<?> type = view.getClass(); type != null && type != View.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (!Drawable.class.isAssignableFrom(field.getType()) || Modifier.isStatic(field.getModifiers())) continue;
                try {
                    field.setAccessible(true);
                    Drawable candidate = (Drawable) field.get(view);
                    if (candidate == null || candidate == view.getBackground() || candidate == view.getForeground()) continue;
                    if (candidate.getCallback() == view) return candidate;
                    if (fallback == null && candidate.getIntrinsicWidth() > 0 && candidate.getIntrinsicHeight() > 0) fallback = candidate;
                } catch (ReflectiveOperationException | RuntimeException ignored) { }
            }
        }
        return fallback;
    }

    public static Bitmap snapshot(Drawable drawable, int fallbackSize) {
        int width = drawable.getIntrinsicWidth();
        int height = drawable.getIntrinsicHeight();
        if (width <= 0) width = Math.max(1, fallbackSize);
        if (height <= 0) height = Math.max(1, fallbackSize);
        // Glyphs are small. An unexpected drawable must never allocate a full-screen bitmap.
        width = Math.min(width, 256);
        height = Math.min(height, 256);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Rect bounds = drawable.copyBounds();
        int alpha = drawable.getAlpha();
        try {
            // Messenger can fade its glyph together with the hidden native row.
            // The mirror needs the unfaded mask, without modifying native state.
            drawable.setAlpha(255);
            drawable.setBounds(0, 0, width, height);
            drawable.draw(new Canvas(bitmap));
        } finally { drawable.setBounds(bounds); drawable.setAlpha(alpha); }
        return bitmap;
    }

    /** Custom ImageViews may draw their glyph in onDraw while getDrawable() is null. */
    public static Bitmap capture(View view, int fallbackSize) {
        Drawable glyph = drawable(view);
        if (glyph != null) {
            Bitmap bitmap = snapshot(glyph, fallbackSize);
            if (hasInk(bitmap)) return bitmap;
            bitmap.recycle();
        }
        if (view.getWidth() <= 0 || view.getHeight() <= 0) return null;
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        float alpha = view.getAlpha();
        Drawable background = view.getBackground();
        Drawable foreground = view.getForeground();
        ArrayList<View> labels = new ArrayList<>();
        ArrayList<Float> labelAlphas = new ArrayList<>();
        hideLabels(view, labels, labelAlphas);
        try {
            view.setAlpha(1f);
            view.setBackground(null);
            view.setForeground(null);
            view.draw(new Canvas(bitmap));
        } finally {
            view.setBackground(background);
            view.setForeground(foreground);
            view.setAlpha(alpha);
            for (int i=0;i<labels.size();i++) labels.get(i).setAlpha(labelAlphas.get(i));
        }
        if (hasInk(bitmap)) return bitmap;
        bitmap.recycle();
        return null; // Don't cache a transparent placeholder before the native icon is ready.
    }

    private static void hideLabels(View view, ArrayList<View> labels, ArrayList<Float> alphas) {
        if (view instanceof TextView) {
            labels.add(view); alphas.add(view.getAlpha()); view.setAlpha(0f);
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i=0;i<group.getChildCount();i++) hideLabels(group.getChildAt(i),labels,alphas);
        }
    }

    public static boolean hasInk(Bitmap bitmap) {
        int[] row = new int[bitmap.getWidth()];
        for (int y=0;y<bitmap.getHeight();y++) {
            bitmap.getPixels(row,0,row.length,0,y,row.length,1);
            for (int color : row) if ((color >>> 24)>16) return true;
        }
        return false;
    }
}
