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
    private static class MotionFixture implements AutoCloseable {
        final androidx.compose.runtime.BroadcastFrameClock clock=new androidx.compose.runtime.BroadcastFrameClock();
        final kotlinx.coroutines.CoroutineScope scope=kotlinx.coroutines.CoroutineScopeKt.CoroutineScope(
            clock.plus(kotlinx.coroutines.Dispatchers.getMain().getImmediate()));
        final app.buwin.glass.DampedDragAnimation motion=
            new app.buwin.glass.DampedDragAnimation(scope,0f,
                new kotlin.ranges.ClosedRange<Float>() {
                    public Float getStart(){return 0f;} public Float getEndInclusive(){return 3f;}
                    public boolean contains(Float v){return v>=0f&&v<=3f;} public boolean isEmpty(){return false;}
                },0.001f,1f,1.45f,(self,point)->kotlin.Unit.INSTANCE,
                self->kotlin.Unit.INSTANCE,(self,size,delta)->kotlin.Unit.INSTANCE);
        long frame;
        void frames(int count) {
            for(int i=0;i<count;i++) {
                frame+=16_666_667L;clock.sendFrame(frame);
                androidx.compose.runtime.snapshots.Snapshot.Companion.sendApplyNotifications();
                Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(17));
            }
        }
        public void close(){kotlinx.coroutines.CoroutineScopeKt.cancel(scope,(java.util.concurrent.CancellationException)null);}
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void touchGlowStaysOnDuringHoldAndFadesIndependentlyOfPillPhysics() throws Exception {
        try(var f=new MotionFixture()) {
            var glow=new app.buwin.glass.InteractiveHighlight(f.scope,(size,point)->point);
            var start=java.util.Arrays.stream(glow.getClass().getMethods()).filter(m->m.getName().startsWith("onDragStart-")).findFirst().orElseThrow();
            var move=java.util.Arrays.stream(glow.getClass().getMethods()).filter(m->m.getName().startsWith("onDrag-")).findFirst().orElseThrow();
            start.invoke(glow,androidx.compose.ui.geometry.OffsetKt.Offset(200f,30f));
            f.frames(60);assertEquals(1f,glow.getPressProgress(),0.002f);
            move.invoke(glow,androidx.compose.ui.geometry.OffsetKt.Offset(300f,30f));
            f.frames(15);assertEquals("movement must not switch held glow off",1f,glow.getPressProgress(),0.002f);
            assertEquals("glow must not move the physical pill",0f,f.motion.getValue(),0f);
            assertEquals(0f,f.motion.getVelocity(),0f);
            glow.onDragEnd();f.frames(3);
            start.invoke(glow,androidx.compose.ui.geometry.OffsetKt.Offset(100f,30f));
            f.frames(60);assertEquals("repress during fade retains glow",1f,glow.getPressProgress(),0.002f);
            glow.onDragCancel();f.frames(60);assertEquals(0f,glow.getPressProgress(),0.002f);
        }
    }

    @Test public void farStationaryHoldTravelsImmediatelyWithoutAnyDragVelocityAndStaysPressed() {
        try(var f=new MotionFixture()) {
            f.motion.beginPointer(3f,1000);
            f.frames(4);
            assertTrue("DOWN starts movement before UP",f.motion.getValue()>0f);
            for(int i=0;i<80;i++) { f.frames(1);assertEquals("spring travel is not finger speed",0f,f.motion.getVelocity(),0.0001f); }
            assertEquals(3f,f.motion.getValue(),0.002f);
            assertEquals(1f,f.motion.getPressProgress(),0.002f);
            f.motion.release();f.frames(10);
            assertEquals("a stray old release cannot end a live hold",1f,f.motion.getPressProgress(),0.002f);
            f.motion.endPointer(3f);f.frames(90);
            assertEquals(0f,f.motion.getPressProgress(),0.002f);
            assertEquals(1f,f.motion.getScaleX(),0.002f);
            assertEquals(1f,f.motion.getScaleY(),0.002f);
        }
    }

    @Test public void actualFingerDirectionControlsStretchEvenWhilePillTravelsTowardFarTouch() {
        try(var f=new MotionFixture()) {
            f.motion.beginPointer(3f,1000);f.frames(2);
            for(int i=1;i<=5;i++) {
                f.motion.movePointer(3f-i*0.1f,1000+i*16);f.frames(1);
                assertTrue("finger moves left although catch-up spring started right",f.motion.getVelocity()<=0.001f);
            }
            assertTrue("real dragging still produces deformation",f.motion.getVelocity()<-0.01f);
            assertTrue("no velocity from three-tab catch-up",Math.abs(f.motion.getVelocity())<3f);
            f.frames(60);
            assertEquals("stationary held finger must not leave drag stretch frozen",0f,f.motion.getVelocity(),0.002f);
            assertEquals("idle relaxation must retain held press",1f,f.motion.getPressProgress(),0.002f);
            f.motion.endPointer(0f);f.frames(90);
            assertEquals("cancel/return uses one position spring",0f,f.motion.getValue(),0.002f);
            assertEquals(0f,f.motion.getPressProgress(),0.002f);
        }
    }

    @Test public void newHoldCancelsPreviousPendingReleaseAndNativeEchoCannotRetargetIt() {
        try(var f=new MotionFixture()) {
            f.motion.beginPointer(3f,1000);f.frames(3);
            f.motion.endPointer(3f);f.frames(1);
            f.motion.beginPointer(1f,1100);
            f.motion.animateToValue(0f); // stale native/programmatic acknowledgement
            f.frames(90);
            assertEquals(1f,f.motion.getValue(),0.002f);
            assertEquals("old release must not shrink new held pill",1f,f.motion.getPressProgress(),0.002f);
            f.motion.endPointer(1f);f.frames(90);
            assertEquals(0f,f.motion.getPressProgress(),0.002f);
        }
    }

    @Test public void fingerVelocityIsIndependentOfInitialTabAndStationaryHoldDuration() {
        var left=new app.buwin.glass.GlassFingerVelocity(0f,1000,3f);
        var right=new app.buwin.glass.GlassFingerVelocity(3f,1000,3f);
        for(int i=1;i<=6;i++) {
            float a=left.sample(i*0.1f,1000+i*16);
            float b=right.sample(3f+i*0.1f,1000+i*16);
            assertEquals("absolute target distance cannot enter velocity",a,b,0.001f);
        }
        assertTrue("samples must actually detect motion",left.sample(0.7f,1112)>0.1f);
        var held=new app.buwin.glass.GlassFingerVelocity(3f,1000,3f);
        assertEquals(0f,held.sample(3f,2000),0.0001f);
        assertEquals(0f,held.sample(3f,2016),0.0001f);
    }


    @Test public void tapAndStationarySamplesNeverProduceDragVelocity() {
        var gesture=new app.buwin.glass.GlassTabGesture(1100f,2700f,20f);
        assertFalse(gesture.move(1100f,2700f));
        assertFalse(gesture.move(1104f,2703f));
        assertFalse(gesture.move(1098f,2699f));
        assertFalse(gesture.getDragging());
    }

    @Test public void realDragStartsAfterSlopAndDoesNotRestartOnStationaryFrames() {
        var gesture=new app.buwin.glass.GlassTabGesture(210f,2700f,20f);
        assertFalse(gesture.move(230f,2700f));
        assertTrue(gesture.move(240f,2700f));
        assertFalse(gesture.move(240f,2700f));
        assertTrue(gesture.move(1100f,2700f));
        assertTrue("reversing remains a drag even inside initial slop",gesture.move(211f,2700f));
    }

    @Test public void delayedNativeEchoCannotPullNewDestinationBackToPreviousTab() {
        var selection=new app.buwin.glass.NativeTabSelection(0);
        assertEquals(3,selection.request(3,0,1000));
        for(long now=1016;now<1400;now+=16) assertEquals(3,selection.observe(0,now));
        assertEquals(3,selection.observe(3,1400));
        assertEquals("after acknowledgement native navigation remains authoritative",1,selection.observe(1,1416));
    }

    @Test public void failedNativeClickAndUnrelatedNavigationAreNotLockedOut() {
        var selection=new app.buwin.glass.NativeTabSelection(0);
        selection.request(3,0,1000);
        assertEquals(3,selection.observe(0,1599));
        assertEquals("failed click rolls back after acknowledgement deadline",0,selection.observe(0,1600));
        selection.request(3,0,2000);
        assertEquals("a different native destination is accepted immediately",2,selection.observe(2,2016));
    }

    @Test public void fastReverseTapReplacesPendingDestinationAndMissingNativeSelectionIsIgnored() {
        var selection=new app.buwin.glass.NativeTabSelection(0);
        selection.request(3,0,1000);
        assertEquals(3,selection.observe(-1,1016));
        assertEquals(1,selection.request(1,0,1020));
        assertEquals(1,selection.observe(0,1036));
        assertEquals("late acknowledgement of superseded Menu must not steal newer People target",1,selection.observe(3,1040));
        assertEquals(1,selection.observe(1,1052));
        assertEquals(0,selection.request(0,0,1060));
        assertEquals(0,selection.observe(0,1076));
    }

    @Test public void glassFollowsThemedAppContextEvenWhenSystemNightModeDisagrees() {
        var hostApplication=org.robolectric.RuntimeEnvironment.getApplication();
        var night=new android.content.res.Configuration(hostApplication.getResources().getConfiguration());
        night.uiMode=(night.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            | android.content.res.Configuration.UI_MODE_NIGHT_YES;
        var light=new android.view.ContextThemeWrapper(hostApplication.createConfigurationContext(night),android.R.style.Theme_Material_Light);
        assertFalse("app light beats system dark",app.buwin.glass.HostGlassTheme.isDark(light));
        night.uiMode=(night.uiMode & ~android.content.res.Configuration.UI_MODE_NIGHT_MASK)
            | android.content.res.Configuration.UI_MODE_NIGHT_NO;
        var dark=new android.view.ContextThemeWrapper(hostApplication.createConfigurationContext(night),android.R.style.Theme_Material);
        assertTrue("app dark beats system light",app.buwin.glass.HostGlassTheme.isDark(dark));
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void inactiveMaskIsOutlineWhileActiveMaskAndThinMenuLinesStayIntact() {
        var filled=android.graphics.Bitmap.createBitmap(60,60,android.graphics.Bitmap.Config.ARGB_8888);
        filled.eraseColor(Color.WHITE);
        var outline=app.hushmessenger.extension.navigation.NativeTabArtwork.outlineForTab(filled,0,4);
        assertEquals(0,Color.alpha(outline.getPixel(30,30)));
        assertTrue(app.hushmessenger.extension.navigation.NativeTabArtwork.hasInk(outline));
        assertEquals("active glyph must remain filled",Color.WHITE,filled.getPixel(30,30));
        var menu=android.graphics.Bitmap.createBitmap(60,60,android.graphics.Bitmap.Config.ARGB_8888);
        var canvas=new android.graphics.Canvas(menu);var paint=new android.graphics.Paint();paint.setColor(Color.WHITE);
        for(int y:new int[]{10,28,46})canvas.drawRect(0,y,60,y+3,paint);
        assertSame("don't hollow already thin strokes",menu,app.hushmessenger.extension.navigation.NativeTabArtwork.outlineForTab(menu,3,4));
    }

    private static android.graphics.Rect inkBounds(android.graphics.Bitmap image) {
        int left=image.getWidth(),top=image.getHeight(),right=-1,bottom=-1;
        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++)
            if(Color.alpha(image.getPixel(x,y))>16) { left=Math.min(left,x);top=Math.min(top,y);right=Math.max(right,x);bottom=Math.max(bottom,y); }
        return right<left ? new android.graphics.Rect() : new android.graphics.Rect(left,top,right+1,bottom+1);
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void outlineAndFilledKeepTheSameCanvasAspectVisibleBoundsAndCenter() {
        for(int[] dimensions:new int[][]{{40,64},{70,44},{60,60}})for(int slot=0;slot<3;slot++) {
            var filled=android.graphics.Bitmap.createBitmap(dimensions[0],dimensions[1],android.graphics.Bitmap.Config.ARGB_8888);
            var canvas=new android.graphics.Canvas(filled);var paint=new android.graphics.Paint();paint.setColor(Color.WHITE);
            canvas.drawRect(2,3,dimensions[0]-2,dimensions[1]-3,paint);
            var outline=app.hushmessenger.extension.navigation.NativeTabArtwork.outlineForTab(filled,slot,4);
            assertEquals("same canvas width, not a forced square",filled.getWidth(),outline.getWidth());
            assertEquals("same canvas height",filled.getHeight(),outline.getHeight());
            var source=inkBounds(filled);var result=inkBounds(outline);
            // Anti-aliasing can move an alpha-threshold extreme by one pixel;
            // it must never change the canvas aspect or introduce independent padding.
            assertTrue(Math.abs(source.left-result.left)<=1 && Math.abs(source.top-result.top)<=1
                && Math.abs(source.right-result.right)<=1 && Math.abs(source.bottom-result.bottom)<=1);
            assertEquals(source.exactCenterX(),result.exactCenterX(),0.5f);
            assertEquals(source.exactCenterY(),result.exactCenterY(),0.5f);
            assertSame("aligned outlines remain cached despite edge quantization",outline,
                app.hushmessenger.extension.navigation.NativeTabArtwork.outlineForTab(filled,slot,4,outline));
            assertEquals("native filled pixels stay intact",Color.WHITE,filled.getPixel(dimensions[0]/2,dimensions[1]/2));
        }
    }

    private static class CallbackGlyph extends android.graphics.drawable.Drawable {
        int alpha = 80;
        boolean fail;
        @Override public void draw(android.graphics.Canvas canvas) {
            if (fail) throw new IllegalStateException("snapshot failure");
            var paint = new android.graphics.Paint(); paint.setColor(Color.WHITE);
            canvas.drawRect(getBounds(), paint);
        }
        @Override public void setAlpha(int value) { alpha=value; invalidateSelf(); }
        @Override public int getAlpha() { return alpha; }
        @Override protected void onBoundsChange(android.graphics.Rect rect) { invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter filter) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    @Test public void glyphSnapshotDoesNotInvalidateMountedHostAndRestoresCustomDrawable() {
        var glyph=new CallbackGlyph();glyph.setBounds(10,20,34,44);
        var before=glyph.copyBounds();var invalidations=new int[1];
        var callback=new android.graphics.drawable.Drawable.Callback() {
            public void invalidateDrawable(android.graphics.drawable.Drawable who) { invalidations[0]++; }
            public void scheduleDrawable(android.graphics.drawable.Drawable who,Runnable what,long when) { }
            public void unscheduleDrawable(android.graphics.drawable.Drawable who,Runnable what) { }
        };
        glyph.setCallback(callback);
        var bitmap=app.hushmessenger.extension.navigation.NativeTabArtwork.snapshot(glyph,24);
        assertTrue(app.hushmessenger.extension.navigation.NativeTabArtwork.hasInk(bitmap));
        assertEquals("snapshot must not send native invalidate callbacks",0,invalidations[0]);
        assertSame(callback,glyph.getCallback());assertEquals(before,glyph.getBounds());assertEquals(80,glyph.getAlpha());
        var cloneable=new android.graphics.drawable.ColorDrawable(Color.GREEN);
        cloneable.setBounds(before);cloneable.setAlpha(70);cloneable.setCallback(callback);
        int originalCloneAlpha=cloneable.getAlpha();
        app.hushmessenger.extension.navigation.NativeTabArtwork.snapshot(cloneable,24);
        assertEquals(0,invalidations[0]);assertEquals(originalCloneAlpha,cloneable.getAlpha());assertEquals(before,cloneable.getBounds());
        assertSame(callback,cloneable.getCallback());
    }

    @Test public void failedGlyphSnapshotRestoresNativeCallbackBoundsAndAlpha() {
        var glyph=new CallbackGlyph();glyph.setBounds(5,6,25,26);glyph.fail=true;
        var nativeView=new View(org.robolectric.RuntimeEnvironment.getApplication());glyph.setCallback(nativeView);
        try {
            app.hushmessenger.extension.navigation.NativeTabArtwork.snapshot(glyph,24);
            fail("Expected capture failure");
        } catch(IllegalStateException expected) { }
        assertSame(nativeView,glyph.getCallback());assertEquals(80,glyph.getAlpha());
        assertEquals(new android.graphics.Rect(5,6,25,26),glyph.getBounds());
    }

    @Test public void identicalRemountKeepsTextureAndIndependentOutlineObjects() {
        var old=android.graphics.Bitmap.createBitmap(24,24,android.graphics.Bitmap.Config.ARGB_8888);old.eraseColor(Color.WHITE);
        var duplicate=old.copy(android.graphics.Bitmap.Config.ARGB_8888,true);
        assertSame(old,app.hushmessenger.extension.navigation.NativeTabArtwork.reuseUnchanged(old,duplicate));
        assertTrue("unused duplicate must be released",duplicate.isRecycled());assertFalse(old.isRecycled());
        var different=old.copy(android.graphics.Bitmap.Config.ARGB_8888,true);different.eraseColor(Color.GREEN);
        assertSame(different,app.hushmessenger.extension.navigation.NativeTabArtwork.reuseUnchanged(old,different));
        var outline=app.hushmessenger.extension.navigation.NativeTabArtwork.outlineForTab(old,0,4);
        assertSame("native active/tint changes must not redraw the independent outline",outline,
            app.hushmessenger.extension.navigation.NativeTabArtwork.outlineForTab(different,0,4,outline));
        assertSame("unknown layouts retain native artwork",different,
            app.hushmessenger.extension.navigation.NativeTabArtwork.outlineForTab(different,0,5,outline));
    }

    @Test public void bothArtworkPassesShareOneBoundedColorSamplerAndIgnoreUnavailablePixels() {
        var ink=new app.buwin.glass.AdaptiveIconInk();
        assertTrue(ink.beginSample(1000));assertFalse(ink.beginSample(1001));
        ink.finishSample(Color.WHITE);assertEquals(Integer.valueOf(Color.WHITE),ink.getTargetArgb());
        assertFalse(ink.beginSample(1099));assertTrue(ink.beginSample(1100));
        ink.finishSample(Color.TRANSPARENT);assertEquals(Integer.valueOf(Color.WHITE),ink.getTargetArgb());
        assertTrue(ink.beginSample(1200));ink.finishSample(Color.BLACK);
        assertEquals(Integer.valueOf(Color.BLACK),ink.getTargetArgb());
    }
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void wholeBarContrastShaderUsesAllFiveSlotsAndReturnsOneUniformInk() throws Exception {
        var source=android.graphics.Bitmap.createBitmap(100,20,android.graphics.Bitmap.Config.ARGB_8888);
        var canvas=new android.graphics.Canvas(source);
        Class<?> type=Class.forName("android.graphics.RuntimeShader");
        var shader=(android.graphics.Shader)type.getConstructor(String.class).newInstance(app.buwin.glass.AdaptiveGlassIconKt.BarLuminanceShader);
        type.getMethod("setFloatUniform",String.class,float.class,float.class).invoke(shader,"barSize",100f,20f);
        type.getMethod("setInputShader",String.class,android.graphics.Shader.class).invoke(shader,"content",new android.graphics.BitmapShader(source,android.graphics.Shader.TileMode.CLAMP,android.graphics.Shader.TileMode.CLAMP));
        var output=android.graphics.Bitmap.createBitmap(100,20,android.graphics.Bitmap.Config.ARGB_8888);
        var paint=new android.graphics.Paint();paint.setShader(shader);
        for(int mode=0;mode<3;mode++) {
            canvas.drawColor(Color.BLACK);
            if(mode==1) {var white=new android.graphics.Paint();white.setColor(Color.WHITE);canvas.drawRect(80,0,100,20,white);}
            if(mode==2)canvas.drawColor(Color.WHITE);
            type.getMethod("setInputShader",String.class,android.graphics.Shader.class).invoke(shader,"content",new android.graphics.BitmapShader(source,android.graphics.Shader.TileMode.CLAMP,android.graphics.Shader.TileMode.CLAMP));
            var outputCanvas=new android.graphics.Canvas(output);
            android.graphics.Canvas.class.getMethod("setHwFeaturesInSwModeEnabled",boolean.class).invoke(outputCanvas,true);
            outputCanvas.drawRect(0,0,100,20,paint);
            int expected=mode==0?Color.WHITE:Color.BLACK;
            for(int tab=0;tab<5;tab++)assertEquals("every slot must use the same whole-bar contrast",expected,output.getPixel(tab*20+10,10));
        }
        source.recycle();output.recycle();
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void adaptiveCreateArtworkRetainsPlusAndColoredRails() throws Exception {
        var input=android.graphics.Bitmap.createBitmap(3,1,android.graphics.Bitmap.Config.ARGB_8888);
        input.setPixel(0,0,Color.WHITE);input.setPixel(1,0,Color.BLACK);input.setPixel(2,0,Color.CYAN);
        Class<?> type=Class.forName("android.graphics.RuntimeShader");
        var shader=(android.graphics.Shader)type.getConstructor(String.class).newInstance(app.buwin.glass.AdaptiveGlassIconKt.MultitoneInkShader);
        type.getMethod("setInputShader",String.class,android.graphics.Shader.class).invoke(shader,"content",new android.graphics.BitmapShader(input,android.graphics.Shader.TileMode.CLAMP,android.graphics.Shader.TileMode.CLAMP));
        var output=android.graphics.Bitmap.createBitmap(3,1,android.graphics.Bitmap.Config.ARGB_8888);
        var canvas=new android.graphics.Canvas(output);
        android.graphics.Canvas.class.getMethod("setHwFeaturesInSwModeEnabled",boolean.class).invoke(canvas,true);
        var paint=new android.graphics.Paint();paint.setShader(shader);
        for(float ink:new float[]{0f,1f}) {
            type.getMethod("setFloatUniform",String.class,float[].class).invoke(shader,"ink",new float[]{ink,ink,ink});
            canvas.drawRect(0,0,3,1,paint);
            assertEquals(ink==1f?Color.WHITE:Color.BLACK,output.getPixel(0,0));
            assertEquals(ink==1f?Color.BLACK:Color.WHITE,output.getPixel(1,0));
            assertEquals("brand rail is not flattened by adaptive tint",Color.CYAN,output.getPixel(2,0));
        }
        input.recycle();output.recycle();
    }

    @Test public void sharedGlassPaletteFollowsAppWithoutPickerOrBackdropDecision() {
        var appearance=new app.buwin.glass.RegularGlassAppearance(false);
        assertFalse(appearance.getTargetDark());assertEquals(0f,appearance.getProgress().getValue(),0f);
        appearance.followAppTheme(true);assertTrue(appearance.getTargetDark());
        appearance.followAppTheme(false);assertFalse(appearance.getTargetDark());
        var dark=new app.buwin.glass.RegularGlassAppearance(true);
        assertTrue(dark.getTargetDark());assertEquals(1f,dark.getProgress().getValue(),0f);
    }

    @Test public void automaticGlassIgnoresOldManualChoiceAndHoldsColorDuringGesture() {
        var context=org.robolectric.RuntimeEnvironment.getApplication();
        var prefs=context.getSharedPreferences("buwin_glass_core",0);prefs.edit().putString("appearance","dark").commit();
        try {
            var appearance=new app.buwin.glass.RegularGlassAppearance(false);
            assertFalse("old manual value must not override app light mode",appearance.getTargetDark());
            appearance.setTouching(true,1000);appearance.followAppTheme(true);
            assertTrue(appearance.getTouching());assertTrue(appearance.getTargetDark());
            appearance.setTouching(false,1500);assertEquals(700,appearance.remainingHold(1500));
            assertEquals(0,appearance.remainingHold(2200));
            appearance.followAppTheme(false);assertFalse(appearance.getTargetDark());
        } finally { prefs.edit().clear().commit(); }
    }

    @Test public void messengerGlassUsesNativeControllerAnswerBeforeContextFallback() throws Exception {
        var type=MaterialYouTheme.class;var answered=type.getDeclaredField("darkModeAnswered");answered.setAccessible(true);
        boolean oldAnswered=answered.getBoolean(null),oldDark=MaterialYouTheme.isDarkMode();
        var context=new android.view.ContextThemeWrapper(org.robolectric.RuntimeEnvironment.getApplication(),android.R.style.Theme_Material_Light);
        try {
            answered.setBoolean(null,false);
            assertFalse(app.hushmessenger.extension.glass.MessengerTheme.on(context));
            MaterialYouTheme.darkModeAnswer(true);
            assertTrue("native app answer beats light context",app.hushmessenger.extension.glass.MessengerTheme.on(context));
            MaterialYouTheme.darkModeAnswer(false);
            assertFalse(app.hushmessenger.extension.glass.MessengerTheme.on(context));
        } finally { MaterialYouTheme.darkModeAnswer(oldDark);answered.setBoolean(null,oldAnswered); }
    }

    private static final class MountedGlyph extends android.graphics.drawable.Drawable {
        final android.graphics.drawable.Drawable glyph;
        MountedGlyph(android.graphics.drawable.Drawable glyph) {this.glyph=glyph;}
        @Override public android.graphics.drawable.Drawable getCurrent(){return glyph;}
        @Override public void draw(android.graphics.Canvas canvas){glyph.draw(canvas);}
        @Override public void setAlpha(int alpha){glyph.setAlpha(alpha);}
        @Override public void setColorFilter(android.graphics.ColorFilter filter){glyph.setColorFilter(filter);}
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void realMessengerMountStructureResolvesGlyphsOutsideEmptyImageViewHitTargets() {
        try(var activity=Robolectric.buildActivity(Activity.class).setup()) {
            LithoView row=tabs(activity.get());row.layout(0,0,400,80);row.setAlpha(0f);
            int[] colors={Color.RED,Color.GREEN,Color.BLUE,Color.YELLOW};
            android.graphics.drawable.Drawable[] wrappers=new android.graphics.drawable.Drawable[6];
            for(int i=0;i<4;i++) {
                View hit=row.getChildAt(i);hit.layout(i*100,0,(i+1)*100,56);hit.setAlpha(0f);
                var glyph=new android.graphics.drawable.ColorDrawable(colors[i]);glyph.setAlpha(0);
                var wrapper=new MountedGlyph(glyph);wrapper.setBounds(i*100+38,12,i*100+62,36);wrappers[i]=wrapper;
                assertNull(((ImageView)hit).getDrawable());
            }
            var plate=new MountedGlyph(new android.graphics.drawable.ColorDrawable(Color.GRAY));
            plate.setBounds(0,0,400,56);wrappers[4]=plate;
            var text=new android.graphics.drawable.ColorDrawable(Color.WHITE);text.setBounds(10,40,90,52);wrappers[5]=text;
            row.mountDrawables(wrappers);
            var mounted=app.hushmessenger.extension.navigation.NativeTabArtwork.mountedDrawables(row);
            assertEquals(6,mounted.size());
            for(int i=0;i<4;i++) {
                View hit=row.getChildAt(i);
                var glyph=app.hushmessenger.extension.navigation.NativeTabArtwork.drawable(hit,mounted);
                assertSame(((MountedGlyph)wrappers[i]).glyph,glyph);
                var mask=app.hushmessenger.extension.navigation.NativeTabArtwork.capture(hit,glyph,24);
                assertNotNull(mask);assertEquals(colors[i],mask.getPixel(12,12));
                assertEquals(0,glyph.getAlpha());assertEquals(0f,hit.getAlpha(),0f);
                assertSame(row,wrappers[i].getCallback());
                ((ImageView)hit).setImageDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
                assertSame("transparent hit-target placeholder must not hide a mounted glyph",glyph,
                    app.hushmessenger.extension.navigation.NativeTabArtwork.drawable(hit,mounted));
            }
            assertEquals(0f,row.getAlpha(),0f);
        }
    }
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
        String source=app.buwin.glass.AdaptiveGlassIconKt.BarLuminanceShader;
        for(int background:new int[]{Color.WHITE,Color.BLACK,Color.GREEN,Color.BLUE}) {
            var input=android.graphics.Bitmap.createBitmap(24,24,android.graphics.Bitmap.Config.ARGB_8888);
            input.eraseColor(background);
            // Bootstrap test discovery uses Android 9; resolve the API 33 class only
            // inside Robolectric's selected API 35/37 sandbox.
            Class<?> type=Class.forName("android.graphics.RuntimeShader");
            var shader=(android.graphics.Shader)type.getConstructor(String.class).newInstance(source);
            type.getMethod("setInputShader",String.class,android.graphics.Shader.class).invoke(shader,"content",
                new android.graphics.BitmapShader(input,android.graphics.Shader.TileMode.CLAMP,android.graphics.Shader.TileMode.CLAMP));
            type.getMethod("setFloatUniform",String.class,float.class,float.class).invoke(shader,"barSize",24f,24f);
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
                // Real adapter: navigation is asynchronous, so pre-draw still
                // reports Chat until the host app acknowledges Menu.
                var select=host.getClass().getDeclaredMethod("selectTab",int.class);select.setAccessible(true);
                var sync=host.getClass().getDeclaredMethod("sync");sync.setAccessible(true);
                var getSelected=host.getClass().getDeclaredMethod("getSelected");getSelected.setAccessible(true);
                var clicks=new java.util.concurrent.atomic.AtomicInteger();
                bar.getChildAt(3).setOnClickListener(v->clicks.incrementAndGet());
                select.invoke(host,3);
                sync.invoke(host);
                assertEquals("stale native Chat cannot retarget pill",3,getSelected.invoke(host));
                assertEquals(1,clicks.get());
                bar.getChildAt(0).setSelected(false);bar.getChildAt(3).setSelected(true);
                sync.invoke(host);
                assertEquals(3,getSelected.invoke(host));
                select.invoke(host,3);
                assertEquals("an explicit reselect must retain native scroll-to-top actions",2,clicks.get());
                bar.getChildAt(3).setSelected(false);bar.getChildAt(0).setSelected(true);
                sync.invoke(host);
                var getIcons=host.getClass().getDeclaredMethod("getIcons");getIcons.setAccessible(true);
                var icons=(java.util.List<?>)getIcons.invoke(host);
                assertEquals(4,icons.size());assertNull(icons.get(0));assertNotNull(icons.get(1));
                ((ImageView)bar.getChildAt(0)).setImageDrawable(new android.graphics.drawable.ColorDrawable(Color.RED));
                android.os.SystemClock.sleep(200);
                root.getViewTreeObserver().dispatchOnPreDraw();
                icons=(java.util.List<?>)getIcons.invoke(host);
                assertNotNull("late native glyph must replace its blank slot",icons.get(0));
                var mountedGlyphs=new android.graphics.drawable.Drawable[4];
                for(int i=0;i<4;i++) {
                    ((ImageView)bar.getChildAt(i)).setImageDrawable(null);
                    var wrapper=new MountedGlyph(new android.graphics.drawable.ColorDrawable(Color.GREEN));
                    View hit=bar.getChildAt(i);int x=(hit.getLeft()+hit.getRight())/2;
                    wrapper.setBounds(x-12,12,x+12,36);mountedGlyphs[i]=wrapper;
                }
                bar.mountDrawables(mountedGlyphs);android.os.SystemClock.sleep(200);root.getViewTreeObserver().dispatchOnPreDraw();
                icons=(java.util.List<?>)getIcons.invoke(host);
                for(Object icon:icons) {
                    assertNotNull("host must read glyphs mounted on the parent",icon);
                    var mask=(android.graphics.Bitmap)icon;
                    assertEquals(Color.GREEN,mask.getPixel(mask.getWidth()/2,mask.getHeight()/2));
                }
                var getOutlines=host.getClass().getDeclaredMethod("getOutlineIcons");getOutlines.setAccessible(true);
                var normalIcons=(java.util.List<?>)getOutlines.invoke(host);
                for(int slot=0;slot<3;slot++) {
                    var mask=(android.graphics.Bitmap)normalIcons.get(slot);
                    int transparent=0;
                    for(int y=0;y<mask.getHeight();y++)for(int x=0;x<mask.getWidth();x++)
                        if(Color.alpha(mask.getPixel(x,y))<=16)transparent++;
                    assertTrue("outline must have substantial transparent interior; a specific center pixel may hit a people stroke",
                        transparent>mask.getWidth()*mask.getHeight()/3);
                }
                var stableIcons=icons;var stableOutlines=normalIcons;
                for(int i=0;i<4;i++) {
                    var wrapper=new MountedGlyph(new android.graphics.drawable.ColorDrawable(Color.GREEN));
                    wrapper.setBounds(mountedGlyphs[i].getBounds());mountedGlyphs[i]=wrapper;
                }
                bar.mountDrawables(mountedGlyphs);android.os.SystemClock.sleep(200);root.getViewTreeObserver().dispatchOnPreDraw();
                assertSame("identical Litho remount must not publish a new icon list",stableIcons,getIcons.invoke(host));
                assertSame("outlines must stay cached across native remounts",stableOutlines,getOutlines.invoke(host));
                var replacement=new MountedGlyph(new android.graphics.drawable.ColorDrawable(Color.BLUE));
                replacement.setBounds(mountedGlyphs[0].getBounds());mountedGlyphs[0]=replacement;
                bar.mountDrawables(mountedGlyphs);android.os.SystemClock.sleep(200);root.getViewTreeObserver().dispatchOnPreDraw();
                var nextIcons=(java.util.List<?>)getIcons.invoke(host);
                assertNotSame("real artwork changes still update",stableIcons,nextIcons);
                assertSame(stableIcons.get(1),nextIcons.get(1));
                assertSame("native glyph changes do not rebuild dedicated outlines",stableOutlines,getOutlines.invoke(host));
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
