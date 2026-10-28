package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.glass.NativeGlassRenderer;
import app.morphe.extension.tiktok.interaction.NativeLivePreview;
import app.morphe.extension.tiktok.settings.Settings;
import java.lang.ref.WeakReference;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk={35,37},manifest=Config.NONE,shadows=LiveSurfaceCaptureTest.CopyShadow.class)
public class LiveSurfaceCaptureTest {
    @Implements(PixelCopy.class)
    public static class CopyShadow {
        static int regional,whole;
        static Runnable completion;
        static void complete(){Runnable next=completion;completion=null;assertNotNull("Expected an in-flight surface readback",next);next.run();}
        @Implementation protected static void request(Surface surface,Rect region,Bitmap bitmap,
                PixelCopy.OnPixelCopyFinishedListener listener,Handler handler) {
            regional++;completion=()->listener.onPixelCopyFinished(PixelCopy.ERROR_SOURCE_INVALID);
        }
        @Implementation protected static void request(Surface surface,Bitmap bitmap,
                PixelCopy.OnPixelCopyFinishedListener listener,Handler handler) {
            whole++;bitmap.eraseColor(Color.rgb(240,80,20));
            completion=()->listener.onPixelCopyFinished(PixelCopy.SUCCESS);
        }
    }
    public static class LiveSurface extends SurfaceView {
        Surface producer;
        private android.view.SurfaceHolder testHolder;
        final Rect buffer=new Rect();
        public LiveSurface(Activity activity,Surface producer){
            super(activity);this.producer=producer;
            testHolder=(android.view.SurfaceHolder)java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),new Class<?>[]{android.view.SurfaceHolder.class},(proxy,method,args)->{
                    if(method.getName().equals("getSurface"))return this.producer;
                    if(method.getName().equals("getSurfaceFrame"))return buffer;
                    if(method.getReturnType()==boolean.class)return false;
                    if(method.getReturnType()==int.class)return 0;
                    return null;
                });
        }
        @Override public android.view.SurfaceHolder getHolder(){return testHolder==null?super.getHolder():testHolder;}
        public Surface getSurface(){return producer;}
    }
    @SuppressWarnings("unchecked") private void check(boolean empty) throws Exception {
        CopyShadow.regional=CopyShadow.whole=0;
        boolean overlays=app.morphe.extension.tiktok.settings.SettingsStatus.videoOverlaysEnabled;
        app.morphe.extension.tiktok.settings.SettingsStatus.videoOverlaysEnabled=true;
        boolean paused=org.robolectric.shadows.ShadowChoreographer.isPaused();
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        try(var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();Utils.setContext(activity);
            Settings.BOTTOM_BAR_STYLE.save("glass");Settings.GLASS_VIDEO_LAYOUT.save("blurred");
            Settings.GLASS_BACKGROUND_MODE.save("black");NativeGlassBar.resetForTests();
            SurfaceTexture texture=new SurfaceTexture(0);
            Surface producer=new Surface(texture){@Override public boolean isValid(){return true;}};
            FrameLayout root=new FrameLayout(activity);LiveSurface player=new LiveSurface(activity,producer);
            LinearLayout bar=new LinearLayout(activity){
                @Override public int getChildCount(){return NativeGlassBar.nativeChildCount(this,super.getChildCount());}
            };
            bar.addView(new View(activity),new LinearLayout.LayoutParams(100,60));
            root.addView(player,new FrameLayout.LayoutParams(400,500));
            root.addView(bar,new FrameLayout.LayoutParams(400,88,android.view.Gravity.BOTTOM));
            activity.setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(500,View.MeasureSpec.EXACTLY));
            root.layout(0,0,400,500);
            var liveField=NativeLivePreview.class.getDeclaredField("FEED_LIVE");liveField.setAccessible(true);
            Map<View,WeakReference<View>> live=(Map<View,WeakReference<View>>)liveField.get(null);
            live.put(player,new WeakReference<>(root));
            var looper=Shadows.shadowOf(Looper.getMainLooper());
            try {
                NativeGlassRenderer.draw(bar,new Canvas(),0,true);looper.idleFor(java.time.Duration.ofSeconds(1));
                var hostsField=Class.forName("app.morphe.extension.tiktok.glass.NativeLiquidTabs").getDeclaredField("hosts");hostsField.setAccessible(true);
                Object host=((Map<?,?>)hostsField.get(null)).get(bar);assertNotNull("Host missing; attached="+bar.isAttachedToWindow()+" children="+bar.getChildCount(),host);
                var wholeState=host.getClass().getDeclaredField("wholeCapsuleSurface");wholeState.setAccessible(true);wholeState.setBoolean(host,false);
                var oldFrame=host.getClass().getDeclaredField("frame");oldFrame.setAccessible(true);oldFrame.set(host,null);
                CopyShadow.regional=CopyShadow.whole=0;CopyShadow.completion=null;
                var pending=host.getClass().getDeclaredField("pending");pending.setAccessible(true);pending.setBoolean(host,false);
                var mode=host.getClass().getDeclaredField("backgroundMode");mode.setAccessible(true);mode.set(host,"black");
                Rect buffer=player.getHolder().getSurfaceFrame();
                if(empty)buffer.setEmpty();else buffer.set(0,0,720,1280);
                var snapshot=host.getClass().getDeclaredMethod("snapshot",ViewGroup.class);snapshot.setAccessible(true);
                snapshot.invoke(host,bar);CopyShadow.complete();
                if(!empty){assertEquals(1,CopyShadow.regional);snapshot.invoke(host,bar);CopyShadow.complete();}
                assertEquals("Whole-surface readback must feed the refraction shader",1,CopyShadow.whole);
                var frameField=host.getClass().getDeclaredField("frame");frameField.setAccessible(true);
                Bitmap frame=(Bitmap)frameField.get(host);assertNotNull(frame);
                assertEquals(empty?400:720,frame.getWidth());assertEquals(empty?500:1280,frame.getHeight());
                assertEquals(Color.rgb(240,80,20),frame.getPixel(0,0));
                var boundsField=host.getClass().getDeclaredField("surfaceBounds");boundsField.setAccessible(true);
                assertEquals(new Rect(0,0,400,500),boundsField.get(host));
                Bitmap optics=Bitmap.createBitmap(400,88,Bitmap.Config.ARGB_8888);
                new app.morphe.extension.tiktok.glass.NativePlayerBackdrop().draw(bar,player,new Canvas(optics),frame,(Rect)boundsField.get(host));
                assertEquals("The glass source must contain video pixels, not transparent tint",Color.rgb(240,80,20),optics.getPixel(200,44));
                assertEquals(empty?0:1,CopyShadow.regional);
            } finally {
                NativeGlassRenderer.release(bar);looper.idle();live.remove(player);producer.release();texture.release();
                Settings.GLASS_BACKGROUND_MODE.resetToDefault();Settings.GLASS_VIDEO_LAYOUT.resetToDefault();
                Settings.BOTTOM_BAR_STYLE.resetToDefault();NativeGlassBar.resetForTests();
            }
        } finally {
            org.robolectric.shadows.ShadowChoreographer.setPaused(paused);
            app.morphe.extension.tiktok.settings.SettingsStatus.videoOverlaysEnabled=overlays;
        }
    }
    @Test public void rejectedRegionRetriesFullResolutionFrame() throws Exception {check(false);}
    @Test public void emptyDisplayBufferDoesNotSkipReadyLiveProducer() throws Exception {check(true);}
}
