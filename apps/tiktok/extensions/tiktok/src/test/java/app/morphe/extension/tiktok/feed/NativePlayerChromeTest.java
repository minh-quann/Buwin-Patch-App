package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.graphics.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import app.morphe.extension.shared.ResourceIdCache;
import app.morphe.extension.tiktok.glass.NativePlayerBackdrop;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={35,37},manifest=Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativePlayerChromeTest {
    private org.robolectric.android.controller.ActivityController<Activity> controller;
    private FrameLayout root;
    private SurfaceView player;
    private View bar;
    private NativePlayerBackdrop renderer;
    private Bitmap frame,output;
    @Before public void setup() {
        app.morphe.extension.shared.Utils.setContext(RuntimeEnvironment.getApplication());
        controller=Robolectric.buildActivity(Activity.class).setup();Activity activity=controller.get();
        root=new FrameLayout(activity);player=new SurfaceView(activity);bar=new FrameLayout(activity);
        root.setBackgroundColor(Color.RED); // Native scene background must never hide the direct video.
        root.addView(player,new FrameLayout.LayoutParams(400,500));root.addView(bar,new FrameLayout.LayoutParams(400,88));
        activity.setContentView(root);root.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(500,1073741824));
        View decor=activity.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(800,1073741824));decor.layout(0,0,400,800);
        root.layout(0,0,400,500);player.layout(0,0,400,500);bar.layout(0,412,400,500);
        renderer=new NativePlayerBackdrop();frame=Bitmap.createBitmap(400,88,Bitmap.Config.ARGB_8888);frame.eraseColor(Color.BLUE);
        output=Bitmap.createBitmap(400,88,Bitmap.Config.ARGB_8888);
    }
    @After public void cleanup(){controller.close();frame.recycle();output.recycle();}
    private TextView marker(int color) {
        return new TextView(controller.get()) {
            @Override protected void onDraw(Canvas canvas){Paint paint=new Paint();paint.setColor(color);canvas.drawRect(0,0,getWidth(),getHeight(),paint);}
        };
    }
    private void render() {renderer.draw(bar,player,new Canvas(output),frame,new Rect(0,412,400,500));}
    @Test public void nativeTextAndIconAreComposedAboveEveryLiveVideoFrame() {
        TextView caption=marker(Color.WHITE);ImageView icon=new ImageView(controller.get());icon.setImageDrawable(new ColorDrawable(Color.GREEN));
        root.addView(caption,new FrameLayout.LayoutParams(80,20));root.addView(icon,new FrameLayout.LayoutParams(20,20));
        caption.layout(20,430,100,450);icon.measure(View.MeasureSpec.makeMeasureSpec(20,1073741824),View.MeasureSpec.makeMeasureSpec(20,1073741824));icon.layout(340,440,360,460);
        render();assertEquals(Color.WHITE,output.getPixel(30,25));assertEquals(Color.GREEN,output.getPixel(350,35));assertEquals(Color.BLUE,output.getPixel(200,40));
        frame.eraseColor(Color.MAGENTA);caption.setVisibility(View.INVISIBLE);render();
        assertEquals(Color.MAGENTA,output.getPixel(30,25));assertEquals(Color.GREEN,output.getPixel(350,35));assertEquals(Color.MAGENTA,output.getPixel(200,40));
    }
    @Test public void opaqueFooterLargeCoverAndTheGlassItselfStayExcluded() {
        ImageView cover=new ImageView(controller.get());cover.setImageDrawable(new ColorDrawable(Color.RED));root.addView(cover,new FrameLayout.LayoutParams(400,500));cover.layout(0,0,400,500);
        View footer=new View(controller.get());footer.setBackgroundColor(Color.RED);root.addView(footer,new FrameLayout.LayoutParams(400,88));footer.layout(0,412,400,500);
        TextView self=marker(Color.RED);((FrameLayout)bar).addView(self,new FrameLayout.LayoutParams(400,88));self.layout(0,0,400,88);
        render();for(int x=0;x<400;x++)for(int y=0;y<88;y++)assertEquals(Color.BLUE,output.getPixel(x,y));
    }
    @Test public void alphaTransformsAndBurnInShiftMatchTheNativeUi() {
        FrameLayout wrapper=new FrameLayout(controller.get());wrapper.setAlpha(.5f);wrapper.setTranslationX(5);wrapper.setTranslationY(3);
        TextView caption=marker(Color.RED);caption.setAlpha(.5f);wrapper.addView(caption,new FrameLayout.LayoutParams(20,20));root.addView(wrapper,new FrameLayout.LayoutParams(80,40));
        wrapper.layout(20,430,100,470);caption.layout(0,0,20,20);render();
        int pixel=output.getPixel(30,25);assertTrue(Color.red(pixel)>=62 && Color.red(pixel)<=66);assertTrue(Color.blue(pixel)>=189 && Color.blue(pixel)<=193);
        assertEquals(Color.BLUE,output.getPixel(21,25));
        wrapper.setAlpha(0);render();assertEquals(Color.BLUE,output.getPixel(30,25));
    }
    @Test public void nativeUiSubtreeKeepsItsOwnDrawChildSuppression() throws Exception {
        View hidden=new View(controller.get());hidden.setBackgroundColor(Color.RED);
        FrameLayout caption=new FrameLayout(controller.get()) {
            @Override protected boolean drawChild(Canvas canvas,View child,long time){return child==hidden?false:super.drawChild(canvas,child,time);}
        };caption.setId(0x7f0a0101);caption.addView(hidden,new FrameLayout.LayoutParams(80,20));
        TextView visible=marker(Color.GREEN);caption.addView(visible,new FrameLayout.LayoutParams(20,20));
        root.addView(caption,new FrameLayout.LayoutParams(80,20));caption.layout(20,430,100,450);hidden.layout(0,0,80,20);visible.layout(0,0,20,20);
        var chromeField=NativePlayerBackdrop.class.getDeclaredField("chrome");chromeField.setAccessible(true);Object chrome=chromeField.get(renderer);
        var idsField=chrome.getClass().getDeclaredField("ids");idsField.setAccessible(true);
        ((ResourceIdCache)idsField.get(chrome)).putForTests(controller.get().getPackageName(),"47.4.3:bqr",caption.getId());
        render();assertEquals(Color.GREEN,output.getPixel(25,25));assertEquals(Color.BLUE,output.getPixel(60,25));
    }
    @Test public void ancestorClippingAndElevationFollowNativeOrder() {
        FrameLayout wrapper=new FrameLayout(controller.get());TextView caption=marker(Color.RED);wrapper.addView(caption,new FrameLayout.LayoutParams(30,20));root.addView(wrapper,new FrameLayout.LayoutParams(20,20));
        wrapper.layout(10,430,30,450);caption.layout(15,0,45,20);render();assertEquals(Color.RED,output.getPixel(27,25));assertEquals(Color.BLUE,output.getPixel(35,25));
        root.setClipChildren(false);wrapper.setClipChildren(false);render();assertEquals(Color.RED,output.getPixel(35,25));
        TextView high=marker(Color.GREEN),low=marker(Color.RED);high.setElevation(4);
        root.addView(high,new FrameLayout.LayoutParams(20,20));root.addView(low,new FrameLayout.LayoutParams(20,20));high.layout(100,430,120,450);low.layout(100,430,120,450);
        render();assertEquals(Color.GREEN,output.getPixel(110,25));
    }
    @Test public void uiOnlyReplaysThePartIntersectingTheGlassAndCanRefreshIndependently() {
        TextView caption=marker(Color.WHITE);root.addView(caption,new FrameLayout.LayoutParams(80,20));caption.layout(20,200,100,220);render();assertEquals(Color.BLUE,output.getPixel(30,25));
        caption.layout(20,430,100,450);render();assertEquals(Color.WHITE,output.getPixel(30,25));
        caption.setTranslationY(30);render();assertEquals(Color.BLUE,output.getPixel(30,25));assertEquals(Color.WHITE,output.getPixel(30,55));
    }
}
