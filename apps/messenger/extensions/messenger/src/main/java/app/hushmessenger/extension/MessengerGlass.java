package app.hushmessenger.extension;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.LinearLayout;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.WeakHashMap;
import app.hushmessenger.extension.glass.NativeGlassRenderer;
import app.hushmessenger.extension.navigation.NativeGlassTouchDispatcher;

/** Lifecycle attachment for the verified Messenger bottom-row shape. No global View or
 * Surface hook: dialogs, chat composers, text and media retain Messenger's own rendering. */
public final class MessengerGlass implements Application.ActivityLifecycleCallbacks {
    private static boolean registered;
    private final WeakHashMap<Activity, Watcher> watchers = new WeakHashMap<>();
    public static Context context() { return Settings.appContext; }
    public static synchronized void register(Application app) {
        if (registered || app==null || Build.VERSION.SDK_INT<31) return;
        app.registerActivityLifecycleCallbacks(new MessengerGlass()); registered=true;
    }
    @Override public void onActivityResumed(Activity activity) {
        if (activity.getClass().getName().startsWith("app.hushmessenger.")) return;
        if (watchers.containsKey(activity)) return;
        NativeGlassTouchDispatcher.register(activity.getWindow());
        Watcher watcher=new Watcher(activity.getWindow().getDecorView());
        watchers.put(activity,watcher); watcher.root.get().getViewTreeObserver().addOnPreDrawListener(watcher);
    }
    @Override public void onActivityPaused(Activity activity) { close(activity); }
    @Override public void onActivityDestroyed(Activity activity) { close(activity); }
    private void close(Activity activity) { Watcher watcher=watchers.remove(activity);if(watcher!=null)watcher.close(); }
    @Override public void onActivityCreated(Activity a,Bundle b) { }
    @Override public void onActivityStarted(Activity a) { }
    @Override public void onActivityStopped(Activity a) { }
    @Override public void onActivitySaveInstanceState(Activity a,Bundle b) { }

    static boolean isTabRow(ViewGroup row, int screenHeight) {
        if (!row.getClass().getName().equals("com.facebook.litho.LithoView") || !row.isShown()
                || !(row.getParent() instanceof LinearLayout parent) || parent.getOrientation()!=LinearLayout.VERTICAL
                || parent.indexOfChild(row)!=parent.getChildCount()-1 || parent.getChildCount()<2) return false;
        int count=row.getChildCount();
        if(count<2 || count>7 || row.getWidth()<=0) return false;
        float density=row.getResources().getDisplayMetrics().density;
        if(row.getHeight()<40*density || row.getHeight()>120*density)return false;
        int[] at=new int[2];row.getLocationOnScreen(at);
        if(at[1]<screenHeight*0.65f)return false;
        int right=0;boolean selected=false;
        for(int i=0;i<count;i++) {
            View tab=row.getChildAt(i);
            if(!(tab instanceof ImageView) || !tab.isClickable() || tab.getVisibility()!=View.VISIBLE
                    || Math.abs(tab.getLeft()-right)>density*2 || tab.getWidth()<row.getWidth()/(count+2))return false;
            right=tab.getRight();selected|=tab.isSelected();
        }
        return selected && Math.abs(right-row.getWidth())<=density*2;
    }
    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final WeakReference<View> root;
        WeakReference<ViewGroup> bar=new WeakReference<>(null);
        Watcher(View view) {root=new WeakReference<>(view);}
        @Override public boolean onPreDraw() {
            View view=root.get();if(view==null)return true;
            ViewGroup current=bar.get();
            if(!Settings.enabled("liquid_glass")) {if(current!=null)NativeGlassRenderer.release(current);bar.clear();return true;}
            if(current!=null && current.isAttachedToWindow() && current.isShown()) {
                NativeGlassRenderer.attach(current);return true;
            }
            if(current!=null)NativeGlassRenderer.release(current);
            ArrayDeque<View> queue=new ArrayDeque<>();queue.add(view);int budget=1200;
            while(!queue.isEmpty()&&budget-->0) {
                View child=queue.removeFirst();if(child.getVisibility()!=View.VISIBLE)continue;
                if(child instanceof ViewGroup group) {
                    if(isTabRow(group,view.getHeight())) {bar=new WeakReference<>(group);NativeGlassRenderer.attach(group);break;}
                    for(int i=0;i<group.getChildCount();i++)queue.add(group.getChildAt(i));
                }
            }
            return true;
        }
        void close() {
            ViewGroup current=bar.get();if(current!=null)NativeGlassRenderer.release(current);bar.clear();
            View view=root.get();if(view!=null&&view.getViewTreeObserver().isAlive())view.getViewTreeObserver().removeOnPreDrawListener(this);
        }
    }
}
