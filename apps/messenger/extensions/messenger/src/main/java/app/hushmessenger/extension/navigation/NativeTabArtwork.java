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
import java.util.List;
import java.util.Set;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.concurrent.ConcurrentHashMap;
import android.util.SparseArray;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/** Messenger's clickable ImageViews can be empty hit targets; Litho mounts glyphs separately. */
public final class NativeTabArtwork {
    private NativeTabArtwork() { }
    private static final ConcurrentHashMap<Class<?>, Field[]> FIELDS = new ConcurrentHashMap<>();

    private static Field[] fields(Class<?> type) {
        return FIELDS.computeIfAbsent(type, key -> {
            ArrayList<Field> result = new ArrayList<>();
            for(Class<?> c=key;c!=null && !c.getName().startsWith("android.") && c!=Object.class;c=c.getSuperclass()) {
                for(Field f:c.getDeclaredFields()) {
                    if(Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    try { f.setAccessible(true);result.add(f); } catch(RuntimeException ignored) { }
                }
            }
            return result.toArray(new Field[0]);
        });
    }

    /** Inspect only host mount stores -> array/list entries -> mounted content.
     * No field names or obfuscated types, no traversal through app/session object graphs.
     * 584's ComponentHost uses a sparse store containing Object[] mount items.
     */
    public static List<Drawable> mountedDrawables(ViewGroup host) {
        ArrayList<Drawable> result = new ArrayList<>();
        Set<Drawable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for(Field field:fields(host.getClass())) {
            try {
                Object store=field.get(host);
                if(store==null || store instanceof View || store instanceof android.content.Context || store instanceof Drawable) continue;
                if(store instanceof Object[] || store instanceof Iterable || store instanceof SparseArray) {
                    collectEntries(store,host,result,seen);
                } else {
                    // Only arrays in a sparse mount store. Never recursively inspect its values.
                    for(Field array:fields(store.getClass())) if(array.getType()==Object[].class)
                        collectEntries(array.get(store),host,result,seen);
                }
            } catch(ReflectiveOperationException | RuntimeException ignored) { }
        }
        return result;
    }

    private static void collectEntries(Object entries, View host, List<Drawable> result, Set<Drawable> seen) {
        int count=0;
        if(entries instanceof Object[]) {
            for(Object entry:(Object[])entries) {if(count++>=512)break;collectItem(entry,host,result,seen);}
        } else if(entries instanceof SparseArray) {
            SparseArray<?> sparse=(SparseArray<?>)entries;
            for(int i=0;i<Math.min(512,sparse.size());i++)collectItem(sparse.valueAt(i),host,result,seen);
        } else if(entries instanceof Iterable) {
            for(Object entry:(Iterable<?>)entries) {if(count++>=512)break;collectItem(entry,host,result,seen);}
        }
    }

    private static void collectItem(Object item, View host, List<Drawable> result, Set<Drawable> seen) {
        if(item==null || item instanceof View) return;
        if(item instanceof Drawable) { add((Drawable)item,host,result,seen);return; }
        for(Field field:fields(item.getClass())) {
            if(field.getType()!=Object.class && !Drawable.class.isAssignableFrom(field.getType())) continue;
            try {Object value=field.get(item);if(value instanceof Drawable)add((Drawable)value,host,result,seen);}
            catch(ReflectiveOperationException | RuntimeException ignored) { }
        }
    }

    private static void add(Drawable drawable, View host, List<Drawable> result, Set<Drawable> seen) {
        if(drawable.getCallback()==host && drawable.isVisible() && seen.add(drawable))result.add(drawable);
    }

    public static Drawable drawable(View view, List<Drawable> mounted) {
        Drawable own=drawable(view);
        Drawable best=null;
        float bestScore=-Float.MAX_VALUE;
        float density=view.getResources().getDisplayMetrics().density;
        for(Drawable outer:mounted) {
            Rect bounds=outer.getBounds();
            if(!bounds.contains(view.getLeft()+view.getWidth()/2,bounds.centerY())
                || bounds.centerY()<view.getTop() || bounds.centerY()>=view.getBottom()
                || bounds.width()<8*density || bounds.height()<8*density
                || bounds.width()>64*density || bounds.height()>64*density)continue;
            try {
                // Litho's image wrapper owns placement/matrix; its current drawable
                // is the original glyph. Snapshot that glyph at local bounds.
                Drawable glyph=outer.getCurrent();
                if(glyph==null || glyph==outer)continue; // Exclude text/background mount drawables.
                float dx=bounds.exactCenterX()-(view.getLeft()+view.getWidth()/2f);
                float dy=bounds.exactCenterY()-(view.getTop()+view.getHeight()/2f);
                float score=bounds.width()*bounds.height()-dx*dx-dy*dy;
                if(score>bestScore){bestScore=score;best=glyph;}
            } catch(RuntimeException ignored) { }
        }
        // A hit target may own a transparent placeholder; a positioned native
        // image mount is stronger evidence of the visible tab artwork.
        return best!=null ? best : own;
    }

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
        return capture(view,drawable(view),fallbackSize);
    }

    public static Bitmap capture(View view, Drawable glyph, int fallbackSize) {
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

    /** Preserve the native silhouette, but remove only a filled glyph's interior.
     * Thin line art (notably Menu) stays intact. Computed once per artwork change,
     * never during backdrop/video capture or on every animation frame.
     */
    public static Bitmap outline(Bitmap filled) {
        int width=filled.getWidth(),height=filled.getHeight();
        int[] source=new int[width*height],output=new int[width*height];
        filled.getPixels(source,0,width,0,0,width,height);
        int radius=Math.max(1,Math.min(8,Math.round(Math.min(width,height)*0.065f)));
        boolean removed=false;
        for(int y=0;y<height;y++)for(int x=0;x<width;x++) {
            int index=y*width+x,alpha=source[index]>>>24;
            int interior=alpha;
            for(int dy=-radius;dy<=radius && interior>0;dy++) {
                int yy=y+dy;
                for(int dx=-radius;dx<=radius;dx++) {
                    if(dx*dx+dy*dy>radius*radius)continue;
                    int xx=x+dx;
                    int neighbor=(xx<0||xx>=width||yy<0||yy>=height)?0:source[yy*width+xx]>>>24;
                    interior=Math.min(interior,neighbor);
                    if(interior==0)break;
                }
            }
            removed|=interior>0;
            output[index]=((alpha-interior)<<24)|(source[index]&0xFFFFFF);
        }
        if(!removed)return filled;
        return Bitmap.createBitmap(output,width,height,Bitmap.Config.ARGB_8888);
    }
}
