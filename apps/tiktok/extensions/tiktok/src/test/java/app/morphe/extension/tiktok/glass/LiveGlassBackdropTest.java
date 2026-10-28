package app.morphe.extension.tiktok.glass;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.interaction.NativeLivePreview;
import java.lang.ref.WeakReference;
import java.util.Map;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={35,37},manifest=Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class LiveGlassBackdropTest {
    @SuppressWarnings("unchecked")
    private static Map<View,WeakReference<View>> live() throws Exception {
        var field=NativeLivePreview.class.getDeclaredField("FEED_LIVE");field.setAccessible(true);
        return (Map<View,WeakReference<View>>)field.get(null);
    }
    private void checkBackdrop(boolean isLive, boolean ready) throws Exception {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();Utils.setContext(activity);
            FrameLayout root=new FrameLayout(activity);
            SurfaceView player=new SurfaceView(activity);View bar=new View(activity);
            root.addView(player,new FrameLayout.LayoutParams(400,500));
            root.addView(bar,new FrameLayout.LayoutParams(400,100));activity.setContentView(root);
            root.layout(0,0,400,500);player.layout(0,0,400,500);bar.layout(0,400,400,500);
            if(isLive)live().put(player,new WeakReference<>(root));
            try {
                Bitmap sample=ready?Bitmap.createBitmap(400,100,Bitmap.Config.ARGB_8888):null;
                if(sample!=null)sample.eraseColor(Color.rgb(240,80,20));
                Bitmap target=Bitmap.createBitmap(400,100,Bitmap.Config.ARGB_8888);
                target.eraseColor(Color.MAGENTA);
                new NativePlayerBackdrop().draw(bar,player,new Canvas(target),sample,new Rect(0,400,400,500));
                int expected=ready?Color.rgb(240,80,20):isLive?Color.TRANSPARENT:Color.BLACK;
                assertEquals(expected,target.getPixel(200,50));
            } finally {live().remove(player);}
        }
    }
    @Test public void liveWithoutCopiedFrameLeavesNativeVideoVisible() throws Exception {checkBackdrop(true,false);}
    @Test public void liveWithCopiedFrameStillFeedsTheLens() throws Exception {checkBackdrop(true,true);}
    @Test public void ordinaryVideoRetainsOpaqueFallback() throws Exception {checkBackdrop(false,false);}
    public static class LiveSurface extends SurfaceView {
        private final Surface producer;
        LiveSurface(Context context,Surface producer){super(context);this.producer=producer;}
        public Surface getSurface(){return producer;}
    }
    @Test public void nativeLiveProducerIsReadBeforeDisplayHolderAndReleasedProducerFallsBack() {
        try(var controller=Robolectric.buildActivity(Activity.class).setup()) {
            SurfaceTexture texture=new SurfaceTexture(0);
            Surface producer=new Surface(texture) {
                boolean ready=true;
                @Override public boolean isValid(){return ready;}
                @Override public void release(){ready=false;super.release();}
            };
            try {
                LiveSurface view=new LiveSurface(controller.get(),producer);
                assertSame(producer,NativeGlassVideoBackdrop.decoderSurface(view));
                producer.release();
                assertSame(view.getHolder().getSurface(),NativeGlassVideoBackdrop.decoderSurface(view));
            } finally {producer.release();texture.release();}
        }
    }
    @Test public void regionalSurfaceCopyKeepsEveryScreenPixel() {
        assertEquals(new android.util.Size(1320,323),
                NativeGlassVideoBackdrop.surfaceCopySize(new Rect(0,0,720,1440),1320,323,false));
    }
    @Test public void fullSurfaceRetryKeepsProducerResolution() {
        assertEquals(new android.util.Size(2160,3840),
                NativeGlassVideoBackdrop.surfaceCopySize(new Rect(0,0,2160,3840),1320,323,true));
        assertNull(NativeGlassVideoBackdrop.surfaceCopySize(new Rect(),1320,323,false));
    }

}
