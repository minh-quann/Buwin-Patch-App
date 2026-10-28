package app.morphe.extension.tiktok.interaction;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.feed.SeeThroughStatusBar;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;

import org.junit.Before;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {30, 35, 37}, manifest = Config.NONE)
public class StatusBarVideoFillTest {
    public static class Result {
        final int width, height;
        final Float x, y;
        public Result(int width, int height) { this(width, height, 0f, 0f); }
        public Result(int width, int height, Float x, Float y) {
            this.width = width; this.height = height; this.x = x; this.y = y;
        }
        public int getWidth() { return width; }
        public int getHeight() { return height; }
        public Float getTranslateX() { return x; }
        public Float getTranslateY() { return y; }
        public Object getResultOperator() { return null; }
        public Result copy(int w, int h, Float x, Float y, Object operator) {
            return new Result(w, h, x, y);
        }
    }

    @Before public void setup() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        SettingsStatus.videoOverlaysEnabled = true;
        SettingsStatus.videoFitEnabled = true;
        Settings.FIT_VIDEO_TO_SCREEN.save(false);
        Settings.FILL_VIDEO_TO_SCREEN.save(false);
        Settings.STATUS_BAR_STYLE.save(Settings.STATUS_BAR_STYLE_SCALE);
    }

    @After public void reset() {
        SettingsStatus.videoOverlaysEnabled = false;
        SettingsStatus.videoFitEnabled = false;
        Settings.FIT_VIDEO_TO_SCREEN.save(false);
    }

    private void layout(View view, int width, int height) {
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, width, height);
    }

    private static class Scene {
        final FrameLayout content, cell, player;
        Scene(Activity activity) {
            cell = new FrameLayout(activity);
            player = new FrameLayout(activity);
            cell.addView(player, new FrameLayout.LayoutParams(1000, 1900));
            activity.setContentView(cell);
            content = activity.findViewById(android.R.id.content);
        }
        void apply(Result result) {
            ViewGroup.LayoutParams params = player.getLayoutParams();
            params.width = result.width; params.height = result.height;
            player.setLayoutParams(params);
            player.setTranslationX(result.x); player.setTranslationY(result.y);
        }
    }

    @Test public void nativeApplyAndCheckerAgreeBeforeDrawingAndKeepSurfaceScaleOne() {
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get());
            layout(scene.content, 1000, 2100);
            Result original = new Result(1000, 1900);
            Result applied = (Result) VideoFit.fitted(scene.player, original);
            Result checked = (Result) VideoFit.fitted(scene.player, original);
            assertNotSame(original, applied);
            assertEquals(applied.width, checked.width);
            assertEquals(applied.height, checked.height);
            assertEquals(applied.x, checked.x);
            assertEquals(applied.y, checked.y);
            assertTrue(applied.height >= 2100);
            assertEquals(1000, original.width);
            assertEquals(1900, original.height);
            scene.apply(applied);
            layout(scene.content, 1000, 2100);
            scene.player.getViewTreeObserver().dispatchOnPreDraw();
            assertEquals(1f, scene.player.getScaleX(), 0f);
            assertEquals(1f, scene.player.getScaleY(), 0f);
            assertTrue(StatusBarVideoFill.handles(scene.player));
        }
    }

    @Test public void bindBeforeMeasureFinishesBeforeFirstDrawWithoutPostingResize() {
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get());
            Result source = new Result(1000, 1900);
            scene.apply((Result) VideoFit.fitted(scene.player, source));
            layout(scene.content, 1000, 2100);
            assertTrue(scene.player.getViewTreeObserver().dispatchOnPreDraw()); // cancels draw
            assertTrue(scene.player.getLayoutParams().height >= 2100);
            layout(scene.content, 1000, 2100);
            assertFalse(scene.player.getViewTreeObserver().dispatchOnPreDraw()); // stable: draw allowed
            assertEquals(1f, scene.player.getScaleY(), 0f);
        }
    }

    @Test public void rebindingRecycledPlayerUsesNewVideoAspectRatioWithoutAccumulation() {
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get());
            layout(scene.content, 1000, 2100);
            for (int i = 0; i < 20; i++) {
                Result original = new Result(1000, i % 2 == 0 ? 1900 : 2000);
                Result next = (Result) VideoFit.fitted(scene.player, original);
                scene.apply(next);
                layout(scene.content, 1000, 2100);
                assertFalse(scene.player.getViewTreeObserver().dispatchOnPreDraw());
                assertTrue(next.height >= 2100);
                assertEquals(1f, scene.player.getScaleY(), 0f);
            }
        }
    }

    @Test public void fitAndOtherStylesRetainTheirOwnBehavior() {
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get());
            layout(scene.content, 1000, 2100);
            Settings.FIT_VIDEO_TO_SCREEN.save(true);
            assertNull(StatusBarVideoFill.fitted(scene.player, new Result(1000, 1900)));
            Settings.FIT_VIDEO_TO_SCREEN.save(false);
            Settings.STATUS_BAR_STYLE.save(Settings.STATUS_BAR_STYLE_SHIFT);
            assertNull(StatusBarVideoFill.fitted(scene.player, new Result(1000, 1900)));
        }
    }

    @Test public void nativeFillDoesNotTakeOverWhenOverlayPatchIsOff() {
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get());
            layout(scene.content, 1000, 2100);
            SettingsStatus.videoOverlaysEnabled = false;
            Result original = new Result(1000, 1900);
            assertSame(original, VideoFit.fitted(scene.player, original));
            assertFalse(StatusBarVideoFill.handles(scene.player));
        }
    }

    @Test public void offsetsAccountForContainerPositionAndCoverEveryEdge() {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(1000, 1900);
        params.leftMargin = 4; params.topMargin = 7;
        var geometry = StatusBarVideoFill.geometry(1000, 1600, new float[]{1000, 2100, 10, 100}, params);
        assertEquals((float) Math.floor((1000 - geometry.width) / 2f) - 14, geometry.x, 0f);
        assertEquals((float) Math.floor((2100 - geometry.height) / 2f) - 107, geometry.y, 0f);
        assertTrue(geometry.height >= 2104);
    }

    public static class Operator {
        public String eventType = "homepage_hot";
        @Override public boolean equals(Object other) { return other instanceof Operator; }
        @Override public int hashCode() { return 1; }
    }
    public static class Params {
        final Operator operator;
        final int width, height;
        Params(Operator operator, int width, int height) {
            this.operator = operator; this.width = width; this.height = height;
        }
        public Operator getParamsOperator() { return operator; }
        public int getVideoWidth() { return width; }
        public int getVideoHeight() { return height; }
    }

    @Test public void nativePolicyUsesOriginalOrientationAndIdentityInsteadOfCroppedResult() {
        Operator portrait = new Operator(), landscape = new Operator();
        StatusBarVideoFill.rememberParams(new Params(portrait, 720, 1280));
        StatusBarVideoFill.rememberParams(new Params(landscape, 1920, 1080));
        assertTrue(StatusBarVideoFill.useNativeCrop(portrait));
        assertFalse(StatusBarVideoFill.useNativeCrop(landscape));
        assertTrue(StatusBarVideoFill.keepFullSizeOnComments());
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get());
            layout(scene.content, 1000, 2100);
            Result alreadyCropped = new Result(1000, 2100);
            StatusBarVideoFill.rememberResult(alreadyCropped, new Params(landscape, 1920, 1080));
            assertSame(alreadyCropped, VideoFit.fitted(scene.player, alreadyCropped));
            assertTrue(StatusBarVideoFill.handles(scene.player));
            assertEquals(1f, scene.player.getScaleY(), 0f);
        }
    }

    @Test public void uncappedPortraitCoverageIsStableAtOddPixelDimensions() {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(720, 1280);
        var frame = StatusBarVideoFill.geometry(720, 1280, new float[]{1321, 2639, 0, 0}, params);
        assertTrue(frame.width >= 1325);
        assertTrue(frame.height >= 2643);
        assertTrue(frame.x <= -2 && frame.y <= -2);
        assertTrue(frame.x + frame.width >= 1323);
        assertTrue(frame.y + frame.height >= 2641);
    }

    @Test public void squareAndFourByThreeKeepTheWholeFrameWhilePortraitCovers() {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(1320, 2638);
        float[] viewport = {1320, 2638, 0, 0};
        for (int[] source : new int[][]{{1080, 1080}, {1440, 1080}, {1080, 1440}}) {
            var frame = StatusBarVideoFill.smartGeometry(source[0], source[1], viewport, params);
            assertTrue(frame.width <= 1320 && frame.height <= 2638);
            assertEquals(source[0] / (float) source[1], frame.width / (float) frame.height, .002f);
            assertEquals(2638, frame.y * 2 + frame.height, 1);
        }
        assertTrue(StatusBarVideoFill.cropAllowed(720, 1280, 1320, 2638));
        assertFalse(StatusBarVideoFill.cropAllowed(1080, 1440, 1320, 2638));
    }

    public static class Photo {
        public Object getPhotoModeImageInfo() { return new Object(); }
    }
    @Test public void photoResultsNeverRegisterTheVideoResizeListener() {
        Operator operator = new Operator();
        StatusBarVideoFill.rememberAweme(operator, new Photo());
        Params params = new Params(operator, 1080, 1440);
        StatusBarVideoFill.rememberParams(params);
        assertFalse(StatusBarVideoFill.useNativeCrop(operator));
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get()); layout(scene.content, 1000, 2100);
            Result photo = new Result(1000, 1333);
            StatusBarVideoFill.rememberResult(photo, params);
            assertSame(photo, VideoFit.fitted(scene.player, photo));
            assertFalse(scene.player.getViewTreeObserver().dispatchOnPreDraw());
            assertEquals(1900, scene.player.getLayoutParams().height);
        }
    }

    @Test public void liveSurfaceMeasureCoversStatusAreaWithoutScalingItsSiblingCard() throws Exception {
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get());
            scene.cell.setId(0x7f0a9ddb);
            ((FrameLayout.LayoutParams) scene.player.getLayoutParams()).topMargin = 144;
            scene.player.setPadding(7, 9, 0, 0);
            View surface = new View(controller.get());
            scene.player.addView(surface, new FrameLayout.LayoutParams(1000, 1900));
            View card = new View(controller.get());
            scene.cell.addView(card, new FrameLayout.LayoutParams(800, 300));
            layout(scene.content, 1000, 2100);
            var field = NativeLivePreview.class.getDeclaredField("IDS");
            field.setAccessible(true);
            ((app.morphe.extension.shared.ResourceIdCache) field.get(null)).putForTests(
                    controller.get().getPackageName(), "view_rootview", scene.cell.getId());
            long measured = NativeLivePreview.measure(surface, 720, 1280);
            assertTrue((int) (measured >>> 32) >= 1004);
            assertTrue((int) measured >= 2104);
            FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) surface.getLayoutParams();
            assertTrue(params.topMargin + 144 + 9 <= -2);
            assertTrue(params.leftMargin + 7 <= -2);
            assertEquals(1f, card.getScaleX(), 0f);
            assertEquals(300, card.getLayoutParams().height);
            assertEquals(0, NativeLivePreview.measure(surface, 1920, 1080));
            assertEquals(1900, surface.getLayoutParams().height);
        }
    }
    @Test public void glassLiveCoversFloatingTabsAndCannotMarkAnEnteredRoomAsFeed() throws Exception {
        org.junit.Assume.assumeTrue(android.os.Build.VERSION.SDK_INT >= 33);
        String before = Settings.BOTTOM_BAR_STYLE.get();
        var reset = app.morphe.extension.tiktok.feed.NativeGlassBar.class.getDeclaredMethod("resetForTests");
        reset.setAccessible(true);
        Settings.BOTTOM_BAR_STYLE.save("glass");reset.invoke(null);
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get());scene.cell.setId(0x7f0a9ddb);
            View surface = new View(controller.get());
            scene.player.addView(surface,new FrameLayout.LayoutParams(1000,1900));
            View card = new View(controller.get());
            scene.cell.addView(card,new FrameLayout.LayoutParams(800,300));
            View bar = new View(controller.get());bar.setId(0x7f0a2121);
            scene.content.addView(bar,new FrameLayout.LayoutParams(1000,200,Gravity.BOTTOM));
            layout(scene.content,1000,2100);
            var ids = NativeLivePreview.class.getDeclaredField("IDS");ids.setAccessible(true);
            ((app.morphe.extension.shared.ResourceIdCache)ids.get(null)).putForTests(
                    controller.get().getPackageName(),"view_rootview",scene.cell.getId());
            ids = app.morphe.extension.tiktok.feed.NativeBottomBar.class.getDeclaredField("IDS");ids.setAccessible(true);
            ((app.morphe.extension.shared.ResourceIdCache)ids.get(null)).putForTests(
                    controller.get().getPackageName(),"47.4.3:onp",bar.getId());
            assertEquals(1900,app.morphe.extension.tiktok.feed.NativeGlassBar.viewportHeight(surface,0));
            long measured = NativeLivePreview.measure(surface,720,1280);
            assertTrue("LIVE covers all 2100px, including the 200px floating-tabs region",(int)measured>=2104);
            assertTrue(NativeLivePreview.isFeedSurface(surface));
            android.graphics.Bitmap edge=android.graphics.Bitmap.createBitmap(8,8,android.graphics.Bitmap.Config.ARGB_8888);
            NativeVideoAmbient.frame(bar,new View(controller.get()),edge);
            assertFalse("LIVE clears any prior video gradient instead of repainting it",NativeVideoAmbient.frame(bar,surface,edge));
            assertFalse(NativeVideoAmbient.hasColors(bar));assertFalse(NativeVideoAmbient.needsFrame(bar));
            edge.recycle();
            assertEquals("Regular videos keep their seek boundary",1900,
                    app.morphe.extension.tiktok.feed.NativeGlassBar.viewportHeight(surface,0));
            assertEquals(300,card.getLayoutParams().height);assertEquals(1f,card.getScaleY(),0f);
            scene.player.removeView(surface);
            FrameLayout room = new FrameLayout(controller.get());room.addView(surface);
            assertFalse("A recycled surface in a room is no longer a feed preview",NativeLivePreview.isFeedSurface(surface));
            assertEquals(0,NativeLivePreview.measure(surface,720,1280));
        } finally { Settings.BOTTOM_BAR_STYLE.save(before);reset.invoke(null); }
    }
    @Test public void liveGuestTilesAndCompositeKeepNativeGeometryThroughDrawFallback() throws Exception {
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get());
            scene.cell.setId(0x7f0a9ddb);
            var field = NativeLivePreview.class.getDeclaredField("IDS");
            field.setAccessible(true);
            ((app.morphe.extension.shared.ResourceIdCache) field.get(null)).putForTests(
                    controller.get().getPackageName(), "view_rootview", scene.cell.getId());
            android.view.SurfaceView surface = new android.view.SurfaceView(controller.get());
            scene.player.addView(surface, new FrameLayout.LayoutParams(500, 470));
            layout(scene.content, 1000, 2100);
            assertEquals(0, NativeLivePreview.measure(surface, 720, 1280));
            assertTrue(NativeLivePreview.keepsNativeLayout(surface));
            var fill = SeeThroughStatusBar.class.getDeclaredMethod("fill", View.class, boolean.class);
            fill.setAccessible(true);
            fill.invoke(null, scene.player, true);
            scene.player.getViewTreeObserver().dispatchOnPreDraw();
            assertEquals(500, surface.getLayoutParams().width);
            assertEquals(470, surface.getLayoutParams().height);
            assertEquals(1f, surface.getScaleX(), 0f);
            assertEquals(0f, surface.getTranslationY(), 0f);

            // A single stream carrying the entire grid can be in a full-width, short slot.
            surface.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
            scene.player.setLayoutParams(new FrameLayout.LayoutParams(1000, 900));
            layout(scene.content, 1000, 2100);
            assertEquals(0, NativeLivePreview.measure(surface, 720, 1280));
            fill.invoke(null, scene.player, true);
            assertEquals(1f, surface.getScaleX(), 0f);
            assertEquals(900, scene.player.getHeight());
        }
    }

    @Test public void liveSurfaceRebindRestoresOnlyOurLayoutAndCanFillAgain() throws Exception {
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene = new Scene(controller.get());
            scene.cell.setId(0x7f0a9ddb);
            var field = NativeLivePreview.class.getDeclaredField("IDS");
            field.setAccessible(true);
            ((app.morphe.extension.shared.ResourceIdCache) field.get(null)).putForTests(
                    controller.get().getPackageName(), "view_rootview", scene.cell.getId());
            View surface = new View(controller.get());
            scene.player.addView(surface, new FrameLayout.LayoutParams(1000, 1900));
            layout(scene.content, 1000, 2100);
            assertTrue(NativeLivePreview.measure(surface, 720, 1280) > 0);
            assertFalse(NativeLivePreview.keepsNativeLayout(surface));
            scene.player.setLayoutParams(new FrameLayout.LayoutParams(500, 470));
            layout(scene.content, 1000, 2100);
            assertEquals(0, NativeLivePreview.measure(surface, 720, 1280));
            assertEquals(1900, surface.getLayoutParams().height);

            scene.player.setLayoutParams(new FrameLayout.LayoutParams(1000, 1900));
            layout(scene.content, 1000, 2100);
            assertTrue(NativeLivePreview.measure(surface, 720, 1280) > 0);
            // Native rebind writes a tile's parameters before the next measurement.
            surface.setLayoutParams(new FrameLayout.LayoutParams(500, 470));
            assertEquals(0, NativeLivePreview.measure(surface, 720, 1280));
            assertEquals(500, surface.getLayoutParams().width);
            assertEquals(470, surface.getLayoutParams().height);
        }
    }


    public static class FullscreenParams extends Params {
        FullscreenParams(Operator operator, int width, int height) { super(operator,width,height); }
        public int getContainerWidth() { return 1320; }
        public int getContainerHeight() { return 2868; }
    }

    @Test @Config(sdk={35,37}) public void fullscreenOnlyRelaxesTallHomeVideoPolicy() throws Exception {
        String before=Settings.BOTTOM_BAR_STYLE.get();
        var reset=app.morphe.extension.tiktok.feed.NativeGlassBar.class.getDeclaredMethod("resetForTests");
        reset.setAccessible(true);Settings.BOTTOM_BAR_STYLE.save("glass");reset.invoke(null);
        Operator home=new Operator(),friends=new Operator(),square=new Operator(),landscape=new Operator();
        friends.eventType="homepage_friends";
        StatusBarVideoFill.rememberParams(new FullscreenParams(home,1080,1920));
        StatusBarVideoFill.rememberParams(new FullscreenParams(friends,1080,1920));
        StatusBarVideoFill.rememberParams(new FullscreenParams(square,1080,1440));
        StatusBarVideoFill.rememberParams(new FullscreenParams(landscape,1920,1080));
        try {
            Settings.GLASS_VIDEO_LAYOUT.resetToDefault();
            assertFalse(StatusBarVideoFill.useNativeCrop(home));
            Settings.GLASS_VIDEO_LAYOUT.save("fullscreen");reset.invoke(null);
            assertTrue("Only the opt-in layout may exceed the 16% cap",StatusBarVideoFill.useNativeCrop(home));
            assertFalse(StatusBarVideoFill.useNativeCrop(friends));
            assertFalse(StatusBarVideoFill.useNativeCrop(square));
            assertFalse(StatusBarVideoFill.useNativeCrop(landscape));
            assertFalse("The legacy policy remains capped even with fullscreen enabled",
                    StatusBarVideoFill.cropAllowed(1080,1920,1320,2868));
            Settings.FIT_VIDEO_TO_SCREEN.save(true);
            assertFalse("Explicit Fit still wins",StatusBarVideoFill.useNativeCrop(home));
            Settings.FIT_VIDEO_TO_SCREEN.save(false);
            Settings.GLASS_VIDEO_LAYOUT.save("blurred");reset.invoke(null);
            assertFalse(StatusBarVideoFill.useNativeCrop(home));
        } finally { Settings.GLASS_VIDEO_LAYOUT.resetToDefault();Settings.BOTTOM_BAR_STYLE.save(before);reset.invoke(null); }
    }

    @Test @Config(sdk={35,37}) public void fullscreenViewportAndGeometryAreScopedToHomeAndRestoreExactly() throws Exception {
        String before=Settings.BOTTOM_BAR_STYLE.get();
        var reset=app.morphe.extension.tiktok.feed.NativeGlassBar.class.getDeclaredMethod("resetForTests");
        reset.setAccessible(true);Settings.BOTTOM_BAR_STYLE.save("glass");reset.invoke(null);
        try (var controller=Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Scene scene=new Scene(controller.get());
            android.widget.LinearLayout bar=new android.widget.LinearLayout(controller.get());bar.setId(0x7f0a2121);
            View home=new View(controller.get()),friends=new View(controller.get());
            home.setId(0x7f0a4eb7);home.setSelected(true);bar.addView(home);bar.addView(friends);
            scene.content.addView(bar,new FrameLayout.LayoutParams(1320,245,Gravity.BOTTOM));
            var ids=app.morphe.extension.tiktok.feed.NativeBottomBar.class.getDeclaredField("IDS");ids.setAccessible(true);
            ((app.morphe.extension.shared.ResourceIdCache)ids.get(null)).putForTests(controller.get().getPackageName(),"47.4.3:onp",bar.getId());
            ids=app.morphe.extension.tiktok.blockauthor.FeedVisibility.class.getDeclaredField("IDS");ids.setAccessible(true);
            ((app.morphe.extension.shared.ResourceIdCache)ids.get(null)).putForTests(controller.get().getPackageName(),"47.4.3:onh",home.getId());
            layout(scene.content,1320,2868);
            Settings.GLASS_VIDEO_LAYOUT.save("blurred");reset.invoke(null);
            assertEquals(2623,app.morphe.extension.tiktok.feed.NativeGlassBar.viewportHeight(scene.player,0));
            Settings.GLASS_VIDEO_LAYOUT.save("fullscreen");reset.invoke(null);
            assertEquals(2868,app.morphe.extension.tiktok.feed.NativeGlassBar.viewportHeight(scene.player,0));
            float[] viewport={1320,2868,0,0};FrameLayout.LayoutParams params=new FrameLayout.LayoutParams(1080,1920);
            var full=StatusBarVideoFill.smartGeometry(scene.player,1080,1920,viewport,params);
            assertEquals(1616,full.width);assertEquals(2872,full.height);
            assertEquals(-148f,full.x,0f);assertEquals(-2f,full.y,0f);
            var shortVideo=StatusBarVideoFill.smartGeometry(scene.player,1080,1440,viewport,params);
            assertEquals(1320,shortVideo.width);assertEquals(1760,shortVideo.height);
            home.setSelected(false);friends.setSelected(true);
            assertEquals(2623,app.morphe.extension.tiktok.feed.NativeGlassBar.viewportHeight(scene.player,0));
            var other=StatusBarVideoFill.smartGeometry(scene.player,1080,1920,viewport,params);
            assertEquals(1320,other.width);assertEquals(2347,other.height);
            home.setSelected(true);friends.setSelected(false);Settings.GLASS_VIDEO_LAYOUT.save("blurred");reset.invoke(null);
            assertEquals(2623,app.morphe.extension.tiktok.feed.NativeGlassBar.viewportHeight(scene.player,0));
            var restored=StatusBarVideoFill.smartGeometry(scene.player,1080,1920,viewport,params);
            assertEquals(other.width,restored.width);assertEquals(other.height,restored.height);
            // A composer in another Activity has no matching Home bar/ancestry.
            assertFalse(app.morphe.extension.tiktok.feed.NativeGlassBar.fullscreenVideo(new View(controller.get())));
        } finally { Settings.GLASS_VIDEO_LAYOUT.resetToDefault();Settings.BOTTOM_BAR_STYLE.save(before);reset.invoke(null); }
    }
}
