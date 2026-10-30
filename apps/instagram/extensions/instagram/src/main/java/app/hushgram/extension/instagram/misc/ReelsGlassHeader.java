package app.hushgram.extension.instagram.misc;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import java.lang.ref.WeakReference;
import java.util.IdentityHashMap;
import java.util.Map;

/** Transparent native Reels header while its viewer consumes zero status inset.
 * Instagram lays out the video itself; no decoder scaling or frame copy is used. */
public final class ReelsGlassHeader {
    private final Map<View,Drawable> backgrounds=new IdentityHashMap<>();
    private WeakReference<View> header=new WeakReference<>(null);
    private long nextLook;
    private Window window;
    private int statusColor;
    private boolean statusContrast,active;
    private float nativeY,appliedY;

    public void update(View root,Activity activity,boolean wanted,int actionBarId) {
        if(android.os.Build.VERSION.SDK_INT<30 || !wanted || activity==null){restore();return;}
        active=true;
        if(window!=null && window!=activity.getWindow())restore();
        if(window==null){window=activity.getWindow();statusColor=window.getStatusBarColor();statusContrast=window.isStatusBarContrastEnforced();active=true;}
        if(window.getStatusBarColor()!=Color.TRANSPARENT)window.setStatusBarColor(Color.TRANSPARENT);
        if(window.isStatusBarContrastEnforced())window.setStatusBarContrastEnforced(false);
        View bar=header.get();
        long now=android.os.SystemClock.uptimeMillis();
        if(bar!=null && !bar.isAttachedToWindow()){restoreHeader();bar=null;}
        if(bar==null) {
            if(now>=nextLook) {
                nextLook=now+500;
                bar=actionBarId==0?null:root.findViewById(actionBarId);
                if(bar!=null){header=new WeakReference<>(bar);nativeY=appliedY=bar.getTranslationY();}
            }
        }
        if(bar!=null && bar.isShown()) {
            transparent(bar);
            if(bar instanceof ViewGroup) {
                ViewGroup group=(ViewGroup)bar;
                for(int i=0;i<group.getChildCount();i++) {
                    View child=group.getChildAt(i);
                    if(child.getWidth()>=bar.getWidth()*.9f)transparent(child);
                }
            }
            WindowInsets insets=root.getRootWindowInsets();
            int top=insets==null?0:insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
            if(bar.getTranslationY()!=appliedY)nativeY=bar.getTranslationY();
            int[] at=new int[2];bar.getLocationOnScreen(at);
            float nativeTop=at[1]-bar.getTranslationY()+nativeY;
            appliedY=nativeY+Math.max(0,top-nativeTop);
            if(bar.getTranslationY()!=appliedY)bar.setTranslationY(appliedY);
        }
    }
    private void transparent(View v) {
        Drawable background=v.getBackground();
        if(background!=null){backgrounds.put(v,background);v.setBackground(null);}
    }
    private void restoreHeader() {
        View bar=header.get();
        if(bar!=null && bar.getTranslationY()==appliedY)bar.setTranslationY(nativeY);
        for(Map.Entry<View,Drawable> e:backgrounds.entrySet())if(e.getKey().getBackground()==null)e.getKey().setBackground(e.getValue());
        backgrounds.clear();header.clear();nextLook=0;
    }
    public void restore() {
        restoreHeader();
        if(window!=null) {
            if(window.getStatusBarColor()==Color.TRANSPARENT)window.setStatusBarColor(statusColor);
            if(!window.isStatusBarContrastEnforced())window.setStatusBarContrastEnforced(statusContrast);
            if(active)window.getDecorView().post(window.getDecorView()::requestApplyInsets);
            window=null;
        }
        active=false;
    }
}
