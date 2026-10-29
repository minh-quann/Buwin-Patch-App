package app.hushmessenger.extension;

import android.app.Activity;
import android.graphics.Color;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ImageView;
import android.widget.ScrollView;
import com.facebook.litho.LithoView;
import app.hushmessenger.extension.navigation.NativeGlassViewport;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={35,37},manifest=Config.NONE)
public class MessengerGlassLayoutTest {
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void glyphCaptureRestoresFadedDrawableAndRetriesCustomImageView() {
        try(var activity=Robolectric.buildActivity(Activity.class).setup()) {
            var glyph=new android.graphics.drawable.ColorDrawable(Color.BLUE);
            glyph.setAlpha(0);glyph.setBounds(1,2,19,23);
            var bitmap=app.hushmessenger.extension.navigation.NativeTabArtwork.snapshot(glyph,24);
            assertTrue(app.hushmessenger.extension.navigation.NativeTabArtwork.hasInk(bitmap));
            assertEquals(0,glyph.getAlpha());assertEquals(new android.graphics.Rect(1,2,19,23),glyph.getBounds());
            boolean[] ready={false};
            ImageView custom=new ImageView(activity.get()) {
                @Override protected void onDraw(android.graphics.Canvas canvas) {
                    if(ready[0]) {var paint=new android.graphics.Paint();paint.setColor(Color.BLUE);canvas.drawRect(4,4,20,20,paint);}
                }
            };
            custom.layout(0,0,24,24);custom.setAlpha(0f);custom.setBackgroundColor(Color.RED);
            assertNull(app.hushmessenger.extension.navigation.NativeTabArtwork.capture(custom,24));
            ready[0]=true;
            bitmap=app.hushmessenger.extension.navigation.NativeTabArtwork.capture(custom,24);
            assertNotNull(bitmap);assertEquals(Color.BLUE,bitmap.getPixel(12,12));
            assertEquals(Color.TRANSPARENT,bitmap.getPixel(0,0));assertEquals(0f,custom.getAlpha(),0f);
            assertEquals(Color.RED,((android.graphics.drawable.ColorDrawable)custom.getBackground()).getColor());
        }
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void sharedLuminanceShaderCompilesAndChoosesContrastingInk() throws Exception {
        String source=app.buwin.glass.AdaptiveGlassIconKt.IconLuminanceShader;
        for(int background:new int[]{Color.WHITE,Color.BLACK,Color.GREEN,Color.BLUE}) {
            var input=android.graphics.Bitmap.createBitmap(24,24,android.graphics.Bitmap.Config.ARGB_8888);
            input.eraseColor(background);
            // Bootstrap test discovery uses Android 9; resolve the API 33 class only
            // inside Robolectric's selected API 35/37 sandbox.
            Class<?> type=Class.forName("android.graphics.RuntimeShader");
            var shader=(android.graphics.Shader)type.getConstructor(String.class).newInstance(source);
            type.getMethod("setInputShader",String.class,android.graphics.Shader.class).invoke(shader,"content",
                new android.graphics.BitmapShader(input,android.graphics.Shader.TileMode.CLAMP,android.graphics.Shader.TileMode.CLAMP));
            type.getMethod("setFloatUniform",String.class,float.class,float.class).invoke(shader,"iconSize",24f,24f);
            var output=android.graphics.Bitmap.createBitmap(24,24,android.graphics.Bitmap.Config.ARGB_8888);
            var paint=new android.graphics.Paint();paint.setShader(shader);
            var canvas=new android.graphics.Canvas(output);
            // Let native Skia evaluate AGSL in this offscreen JVM test. Production
            // uses only the hardware-backed Compose backdrop, never a software canvas.
            android.graphics.Canvas.class.getMethod("setHwFeaturesInSwModeEnabled",boolean.class).invoke(canvas,true);
            canvas.drawRect(0,0,24,24,paint);
            assertEquals("background="+background,(background==Color.WHITE||background==Color.GREEN)?Color.BLACK:Color.WHITE,output.getPixel(12,12));
        }
    }
    private void layout(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY));
        view.layout(0,0,400,1000);
    }
    private LithoView tabs(Activity activity) {
        LithoView bar=new LithoView(activity);
        for(int i=0;i<4;i++) {
            ImageView tab=new ImageView(activity);tab.setClickable(true);tab.setSelected(i==0);
            bar.addView(tab,new LinearLayout.LayoutParams(0,-1,1));
        }
        return bar;
    }
    @Test public void contentReachesBehindFloatingTabsWithoutMovingTheTabsOrScalingPlayers() {
        try(var activity=Robolectric.buildActivity(Activity.class).setup()) {
            LinearLayout root=new LinearLayout(activity.get());root.setOrientation(LinearLayout.VERTICAL);
            FrameLayout page=new FrameLayout(activity.get());page.setBackgroundColor(Color.WHITE);
            View video=new View(activity.get());page.addView(video,new FrameLayout.LayoutParams(100,100));
            root.addView(page,new LinearLayout.LayoutParams(-1,0,1));
            LithoView bar=tabs(activity.get());root.addView(bar,new LinearLayout.LayoutParams(-1,80));
            activity.get().setContentView(root);layout(root);
            int nativeTop=bar.getTop();assertEquals(920,page.getHeight());
            NativeGlassViewport viewport=new NativeGlassViewport();viewport.update(bar);layout(root);
            assertEquals(1000,page.getHeight());assertEquals(nativeTop,bar.getTop());
            assertEquals(1f,video.getScaleX(),0);assertEquals(1f,video.getScaleY(),0);
            viewport.update(bar);layout(root);assertEquals(1000,page.getHeight());
            viewport.restore();layout(root);assertEquals(920,page.getHeight());
            assertEquals(0,((LinearLayout.LayoutParams)page.getLayoutParams()).bottomMargin);
        }
    }
    @Test public void bottomScrollPaddingDoesNotAccumulateAndRestoresNativeChanges() {
        try(var activity=Robolectric.buildActivity(Activity.class).setup()) {
            LinearLayout root=new LinearLayout(activity.get());root.setOrientation(LinearLayout.VERTICAL);
            ScrollView page=new ScrollView(activity.get());page.setPadding(1,2,3,5);
            root.addView(page,new LinearLayout.LayoutParams(-1,0,1));
            LithoView bar=tabs(activity.get());root.addView(bar,new LinearLayout.LayoutParams(-1,80));layout(root);
            NativeGlassViewport viewport=new NativeGlassViewport();viewport.update(bar);viewport.update(bar);
            assertEquals(85,page.getPaddingBottom());assertFalse(page.getClipToPadding());
            page.setPadding(1,2,3,12);viewport.update(bar);assertEquals(92,page.getPaddingBottom());
            viewport.restore();assertEquals(12,page.getPaddingBottom());assertTrue(page.getClipToPadding());
        }
    }
    @Test public void detectorAcceptsOnlyBottomLithoImageTabsAndRejectsTopBarsAndOtherRows() {
        try(var activity=Robolectric.buildActivity(Activity.class).setup()) {
            LinearLayout root=new LinearLayout(activity.get());root.setOrientation(LinearLayout.VERTICAL);
            root.addView(new View(activity.get()),new LinearLayout.LayoutParams(-1,0,1));
            LithoView bar=tabs(activity.get());root.addView(bar,new LinearLayout.LayoutParams(-1,80));
            activity.get().setContentView(root);layout(root);
            assertTrue(MessengerGlass.isTabRow(bar,1000));
            bar.getChildAt(0).setSelected(false);assertFalse(MessengerGlass.isTabRow(bar,1000));
            bar.getChildAt(0).setSelected(true);bar.getChildAt(2).setClickable(false);
            assertFalse(MessengerGlass.isTabRow(bar,1000));
            bar.getChildAt(2).setClickable(true);bar.layout(0,0,400,80);
            assertFalse(MessengerGlass.isTabRow(bar,1000));
        }
    }
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void actualHostHidesNativeFillWithoutChangingNativeTabListAndRestoresOnDisable() throws Exception {
        try(var activity=Robolectric.buildActivity(Activity.class).setup().visible()) {
            Settings.appContext=activity.get().getApplicationContext();
            Settings.preferences=Settings.appContext.getSharedPreferences("glass_test",0);
            Settings.preferences.edit().clear().putBoolean("liquid_glass",true).commit();
            Settings.installed=java.util.Set.of("liquid_glass");HostScreens.started=true;HostScreens.failed=false;
            LinearLayout root=new LinearLayout(activity.get());root.setOrientation(LinearLayout.VERTICAL);
            FrameLayout page=new FrameLayout(activity.get());root.addView(page,new LinearLayout.LayoutParams(-1,0,1));
            LithoView bar=tabs(activity.get());bar.setBackgroundColor(Color.GRAY);
            for(int i=0;i<bar.getChildCount();i++)((ImageView)bar.getChildAt(i)).setImageDrawable(new android.graphics.drawable.ColorDrawable(Color.BLUE));
            ((ImageView)bar.getChildAt(0)).setImageDrawable(null);
            root.addView(bar,new LinearLayout.LayoutParams(-1,56));
            activity.get().setContentView(root);layout(root);
            try {
                app.hushmessenger.extension.glass.NativeGlassRenderer.attach(bar);
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
                layout(root);
                assertEquals("native Litho fill must disappear with its row",0f,bar.getAlpha(),0f);
                assertEquals(4,bar.getChildCount());assertEquals(2,root.getChildCount());
                assertEquals(1000,page.getHeight());
                var hostsField=Class.forName("app.hushmessenger.extension.glass.NativeLiquidTabs").getDeclaredField("hosts");
                hostsField.setAccessible(true);
                Object host=((java.util.Map<?,?>)hostsField.get(null)).get(bar);
                var getIcons=host.getClass().getDeclaredMethod("getIcons");getIcons.setAccessible(true);
                var icons=(java.util.List<?>)getIcons.invoke(host);
                assertEquals(4,icons.size());assertNull(icons.get(0));assertNotNull(icons.get(1));
                ((ImageView)bar.getChildAt(0)).setImageDrawable(new android.graphics.drawable.ColorDrawable(Color.RED));
                android.os.SystemClock.sleep(110);
                root.getViewTreeObserver().dispatchOnPreDraw();
                icons=(java.util.List<?>)getIcons.invoke(host);
                assertNotNull("late native glyph must replace its blank slot",icons.get(0));
                Settings.preferences.edit().putBoolean("liquid_glass",false).commit();
                root.getViewTreeObserver().dispatchOnPreDraw();layout(root);
                assertEquals(1f,bar.getAlpha(),0f);assertEquals(56,bar.getLayoutParams().height);
                assertEquals(944,page.getHeight());
                for(int i=0;i<4;i++)assertEquals(1f,bar.getChildAt(i).getAlpha(),0f);
            } finally {
                app.hushmessenger.extension.glass.NativeGlassRenderer.release(bar);
                Settings.preferences.edit().clear().commit();Settings.installed=java.util.Set.of();HostScreens.started=false;
            }
        }
    }

}
