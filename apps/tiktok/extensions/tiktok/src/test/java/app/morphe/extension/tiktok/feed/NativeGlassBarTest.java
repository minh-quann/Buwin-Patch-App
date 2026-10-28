package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.graphics.*;
import android.graphics.RenderNode;
import android.os.Build;
import android.view.*;
import android.widget.*;
import app.morphe.extension.shared.ResourceIdCache;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.glass.NativeGlassRenderer;
import app.morphe.extension.tiktok.glass.NativeGlassBackdrop;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.ChoicePreference;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {30, 35, 37}, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeGlassBarTest {
    @Test public void glassBackgroundChoicePreservesLegacySwitchAndExplicitModesWin() {
        try {
            Settings.GLASS_BACKGROUND_MODE.resetToDefault();
            Settings.GLASS_LIVE_VIDEO_BACKGROUND.save(false);
            assertEquals("thumbnail",Settings.glassBackgroundMode());
            Settings.migrateGlassBackgroundMode();
            assertEquals("thumbnail",Settings.GLASS_BACKGROUND_MODE.savedValue());
            Settings.GLASS_LIVE_VIDEO_BACKGROUND.save(true);
            assertEquals("thumbnail",Settings.glassBackgroundMode());
            Settings.GLASS_BACKGROUND_MODE.save("black");
            assertEquals("black",Settings.glassBackgroundMode());assertFalse(Settings.glassLiveBackground());
            Settings.GLASS_BACKGROUND_MODE.save("live");assertTrue(Settings.glassLiveBackground());
            Settings.GLASS_BACKGROUND_MODE.resetToDefault();Settings.migrateGlassBackgroundMode();
            assertEquals("live",Settings.GLASS_BACKGROUND_MODE.savedValue());
        } finally {
            Settings.GLASS_BACKGROUND_MODE.resetToDefault();Settings.GLASS_LIVE_VIDEO_BACKGROUND.resetToDefault();
        }
    }
    @Test public void liveCapsuleCopyMapsDisplayedPixelsIntoTheProducerBuffer() {
        Rect actual=app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.surfaceRegion(
                new Rect(60,2600,1380,2840),1440,2880,new Rect(0,0,720,1280));
        assertEquals(new Rect(30,1155,690,1263),actual);
        assertEquals(new Rect(62,1171,722,1279),app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.surfaceRegion(
                new Rect(60,2600,1380,2840),1440,2880,new Rect(32,16,752,1296)));
        assertNull(app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.surfaceRegion(
                new Rect(0,3000,1440,3100),1440,2880,new Rect(0,0,720,1280)));
    }
    @Test public void preloadedPictureIsPreparedBeforeItReachesTheBarAndScrollDoesNotChangeItsCrop() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get(); FrameLayout root=new FrameLayout(activity), pager=new FrameLayout(activity);
            var base=activity.getResources();
            var labels=new android.content.res.Resources(base.getAssets(),base.getDisplayMetrics(),base.getConfiguration()) {
                @Override public String getResourceEntryName(int id) {
                    return id==123456 ? "view_rootview" : base.getResourceEntryName(id);
                }
            };
            FrameLayout cell=new FrameLayout(activity) { @Override public android.content.res.Resources getResources() { return labels; } };
            cell.setId(123456);
            View player=new View(activity), bar=new View(activity);
            cell.addView(player);pager.addView(cell);root.addView(pager);root.addView(bar);
            ((ViewGroup)activity.getWindow().getDecorView()).addView(root,new ViewGroup.LayoutParams(400,500));
            root.layout(0,0,400,500);pager.layout(0,0,400,500);cell.layout(0,0,400,500);
            player.layout(0,0,400,400);bar.layout(0,400,400,500);
            assertSame(cell,app.morphe.extension.tiktok.interaction.NativeVideoAmbient.feedCell(player));
            Rect settled=new Rect();
            for (int y : new int[]{500,250,0,-250}) {
                cell.setTranslationY(y);
                assertTrue("Prepare at page offset "+y,app.morphe.extension.tiktok.interaction.NativeVideoAmbient.settledPictureBounds(bar,player,settled));
                assertEquals(new Rect(0,0,400,400),settled);
                assertEquals(y,app.morphe.extension.tiktok.interaction.NativeVideoAmbient.pageOffset(player));
            }
            player.layout(0,100,400,300);
            assertFalse("Short photos/landscape pictures keep their native gaps",app.morphe.extension.tiktok.interaction.NativeVideoAmbient.settledPictureBounds(bar,player,settled));
            FrameLayout clipped=new FrameLayout(activity);cell.removeView(player);cell.addView(clipped);clipped.addView(player);
            clipped.layout(0,0,400,200);player.layout(0,0,400,400);
            assertFalse("Retain native clipping below the page",app.morphe.extension.tiktok.interaction.NativeVideoAmbient.settledPictureBounds(bar,player,settled));
            clipped.setClipChildren(false);
            assertTrue("Honor native overscan when clipping is explicitly disabled",app.morphe.extension.tiktok.interaction.NativeVideoAmbient.settledPictureBounds(bar,player,settled));
        }
    }
    @Test public void scrollWeightsFollowDragAndReverseWithoutWaitingForSettlement() {
        assertEquals(1f,app.morphe.extension.tiktok.glass.NativeGlassThumbnailBackdrop.pageWeight(0,500),0);
        assertEquals(.8f,app.morphe.extension.tiktok.glass.NativeGlassThumbnailBackdrop.pageWeight(-100,500),.0001f);
        assertEquals(.2f,app.morphe.extension.tiktok.glass.NativeGlassThumbnailBackdrop.pageWeight(400,500),.0001f);
        assertEquals(.5f,app.morphe.extension.tiktok.glass.NativeGlassThumbnailBackdrop.pageWeight(250,500),0);
        assertEquals(.5f,app.morphe.extension.tiktok.glass.NativeGlassThumbnailBackdrop.pageWeight(-250,500),0);
        assertEquals(0f,app.morphe.extension.tiktok.glass.NativeGlassThumbnailBackdrop.pageWeight(500,500),0);
        assertEquals(0f,app.morphe.extension.tiktok.glass.NativeGlassThumbnailBackdrop.pageWeight(0,0),0);
    }
    @Test @Config(sdk={35,37}) public void scrollingFooterFillsOnlyReservedPixelsAndRejectsRecycledCover() throws Exception {
        Settings.BOTTOM_BAR_STYLE.save("glass");NativeGlassBar.resetForTests();
        Settings.GLASS_BACKGROUND_MODE.save("thumbnail");
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();FrameLayout cell=new FrameLayout(activity);View source=new View(activity),bar=new View(activity);
            cell.addView(source);activity.setContentView(cell);
            cell.layout(0,0,400,500);source.layout(0,0,400,400);bar.layout(0,400,400,500);
            Bitmap cover=Bitmap.createBitmap(8,16,Bitmap.Config.ARGB_8888);cover.eraseColor(Color.RED);
            app.morphe.extension.tiktok.interaction.NativeVideoAmbient.cover(source,cover);
            var cached=new app.morphe.extension.tiktok.glass.CachedGlassThumbnail(() -> {});
            Bitmap pixels=Bitmap.createBitmap(400,100,Bitmap.Config.ARGB_8888);pixels.eraseColor(Color.RED);
            for (var entry:java.util.Map.of("renderedKey",(Object)cover,"current",pixels,"width",400,"height",100).entrySet()) {
                var field=cached.getClass().getDeclaredField(entry.getKey());field.setAccessible(true);field.set(cached,entry.getValue());
            }
            var type=Class.forName("app.morphe.extension.tiktok.glass.NativeGlassThumbnailBackdrop$Footer");
            var ctor=type.getDeclaredConstructors()[0];ctor.setAccessible(true);
            Object footer=ctor.newInstance(new java.lang.ref.WeakReference<>(source),cached,new java.lang.ref.WeakReference<>(bar));
            var field=app.morphe.extension.tiktok.glass.NativeGlassThumbnailBackdrop.class.getDeclaredField("footers");field.setAccessible(true);
            var footers=(java.util.Map<View,Object>)field.get(null);footers.put(cell,footer);
            try {
                Bitmap target=Bitmap.createBitmap(400,500,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(target);
                NativeGlassRenderer.drawCellFooter(cell,canvas);
                assertEquals("Leave video and foreground pixels alone",0,Color.alpha(target.getPixel(200,399)));
                assertEquals(Color.RED,target.getPixel(200,400));assertEquals(Color.RED,target.getPixel(200,499));
                target.eraseColor(Color.TRANSPARENT);
                Bitmap next=Bitmap.createBitmap(8,16,Bitmap.Config.ARGB_8888);next.eraseColor(Color.BLUE);
                app.morphe.extension.tiktok.interaction.NativeVideoAmbient.cover(source,next);
                NativeGlassRenderer.drawCellFooter(cell,canvas);
                assertEquals("Do not paint a recycled post's old cached footer",0,Color.alpha(target.getPixel(200,450)));
            } finally { footers.remove(cell); }
        } finally { Settings.GLASS_BACKGROUND_MODE.resetToDefault(); }
    }
    @Test public void smoothBlurEdgeDefaultsOnAndCanBeDisabledIndependently() {
        try {
            Settings.GLASS_SMOOTH_EDGE.resetToDefault();assertTrue(Settings.GLASS_SMOOTH_EDGE.get());
            Settings.GLASS_SMOOTH_EDGE.save(false);assertFalse(Settings.GLASS_SMOOTH_EDGE.savedValue());
            assertTrue(Settings.GLASS_SMOOTH_EDGE.rebootApp);
        } finally { Settings.GLASS_SMOOTH_EDGE.resetToDefault(); }
    }
    @Before public void setup() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        SettingsStatus.videoOverlaysEnabled = true;
        Settings.BOTTOM_BAR_STYLE.save("black");
        NativeGlassBar.resetForTests();
        android.provider.Settings.Secure.putInt(Utils.getContext().getContentResolver(),
                "secure_gesture_navigation_immersive", 1);
    }
    @After public void reset() {
        Settings.BOTTOM_BAR_STYLE.resetToDefault(); NativeGlassBar.resetForTests();
        SettingsStatus.videoOverlaysEnabled = false;
    }

    @Test public void changingStyleWaitsForRestartAndPreferenceExplainsIt() {
        assertEquals("black", NativeGlassBar.style());
        Settings.BOTTOM_BAR_STYLE.save("glass");
        assertEquals("glass", Settings.BOTTOM_BAR_STYLE.savedValue());
        assertEquals("black", NativeGlassBar.style());
        NativeGlassBar.resetForTests(); // A fresh process applies the saved choice.
        assertEquals("glass", NativeGlassBar.style());
        assertTrue(Settings.BOTTOM_BAR_STYLE.rebootApp);
        ChoicePreference row = new ChoicePreference(Utils.getContext(), "Bottom bar style", Settings.BOTTOM_BAR_STYLE,
                new String[]{"TikTok original", "Solid black", "Liquid Glass — Kyant"},
                new String[]{"original", "black", "glass"});
        assertTrue(row.getSummary().toString().toLowerCase().contains("restart"));
    }

    @Test public void glassMeasuresNativeTabsWithoutAccumulatingPaddingOrReplacingClicks() {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            LinearLayout bar = new LinearLayout(activity);
            bar.setPadding(2, 3, 4, 5);
            View icon = new View(activity); bar.addView(icon, new LinearLayout.LayoutParams(60, 80));
            int[] clicks = {0}; icon.setOnClickListener(v -> clicks[0]++);
            activity.setContentView(bar);
            int spec = View.MeasureSpec.makeMeasureSpec(158, View.MeasureSpec.EXACTLY);
            int chin = SeeThroughBottomBar.getChinHeight(activity);
            float d = activity.getResources().getDisplayMetrics().density;
            for (int i = 0; i < 4; i++) {
                int adjusted = NativeBottomBar.heightSpec(bar, spec);
                assertEquals(Math.round(76 * d), View.MeasureSpec.getSize(adjusted));
                assertEquals(2 + Math.round(16 * d), bar.getPaddingLeft());
                assertEquals(3 + Math.round(8 * d), bar.getPaddingTop());
                assertEquals(5 + Math.round(12 * d), bar.getPaddingBottom());
                assertEquals(Color.TRANSPARENT, ((android.graphics.drawable.ColorDrawable)bar.getBackground()).getColor());
            }
            assertTrue(icon.performClick()); assertEquals(1, clicks[0]);
            NativeGlassBar.release(bar);
        }
    }

    @Test public void originalLeavesNativeHeightPaddingAndBackgroundAlone() {
        Settings.BOTTOM_BAR_STYLE.save("original"); NativeGlassBar.resetForTests();
        View bar = new View(Utils.getContext()); bar.setPadding(2, 3, 4, 5); bar.setBackgroundColor(Color.BLUE);
        int spec = View.MeasureSpec.makeMeasureSpec(158, View.MeasureSpec.EXACTLY);
        assertEquals(spec, NativeBottomBar.heightSpec(bar, spec));
        SeeThroughBottomBar.adjustBottomBarChin(bar);
        assertEquals(5, bar.getPaddingBottom()); assertEquals(2, bar.getPaddingLeft());
        assertEquals(Color.BLUE, ((android.graphics.drawable.ColorDrawable)bar.getBackground()).getColor());
    }

    @Test public void glassUsesFixedAncestorViewportForPreloadedCellsAndKeepsCropLimit() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout host = new FrameLayout(activity), cell = new FrameLayout(activity);
            View video = new View(activity), bar = new View(activity); bar.setId(0x7f0a4bca);
            cell.addView(video); host.addView(cell, new FrameLayout.LayoutParams(1320, 2638));
            host.addView(bar, new FrameLayout.LayoutParams(1320, 230, Gravity.BOTTOM));
            activity.setContentView(host);
            var idsField = NativeBottomBar.class.getDeclaredField("IDS"); idsField.setAccessible(true);
            ((ResourceIdCache)idsField.get(null)).putForTests(activity.getPackageName(), "47.4.3:onp", bar.getId());
            host.measure(View.MeasureSpec.makeMeasureSpec(1320, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2868, View.MeasureSpec.EXACTLY));
            host.layout(0, 0, 1320, 2868);
            assertEquals(2638, NativeGlassBar.viewportHeight(video, 0));
            cell.setTranslationY(2868);
            assertEquals(2638, NativeGlassBar.viewportHeight(video, 0));
            assertTrue("Ordinary 16:9 must fill the status bar before any pinch gesture",
                    app.morphe.extension.tiktok.interaction.StatusBarVideoFill.cropAllowed(1080, 1920,
                            1320, NativeGlassBar.viewportHeight(video, 0)));
            assertFalse(app.morphe.extension.tiktok.interaction.StatusBarVideoFill.cropAllowed(1080, 1920, 1320, 2868));
            bar.setVisibility(View.GONE);
            assertEquals(0, NativeGlassBar.viewportHeight(video, 0));
        }
    }

    @Test @Config(qualifiers = "xxxhdpi")
    public void glassFillsBeforePinchAndSharesTheLoweredSeekBoundary() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        Settings.STATUS_BAR_STYLE.save(Settings.STATUS_BAR_STYLE_SCALE);
        Settings.FIT_VIDEO_TO_SCREEN.save(false);
        try (var controller = Robolectric.buildActivity(com.ss.android.ugc.aweme.main.MainActivity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout mask = new FrameLayout(activity), cell = new FrameLayout(activity);
            View video = new View(activity), bar = new View(activity), seek = new View(activity);
            bar.setId(0x7f0a4bca); seek.setId(0x7f0a1101);
            cell.addView(video, new FrameLayout.LayoutParams(1320, 2347));
            mask.addView(cell, new FrameLayout.LayoutParams(-1, -1));
            mask.addView(seek, new FrameLayout.LayoutParams(-1, 90, Gravity.BOTTOM));
            mask.addView(bar, new FrameLayout.LayoutParams(-1, NativeGlassBar.reserve(bar), Gravity.BOTTOM));
            activity.setContentView(mask);
            var field = NativeBottomBar.class.getDeclaredField("IDS"); field.setAccessible(true);
            var ids = (ResourceIdCache) field.get(null);
            ids.putForTests(activity.getPackageName(), "47.4.3:onp", bar.getId());
            ids.putForTests(activity.getPackageName(), "video_seek_bar", seek.getId());
            mask.measure(View.MeasureSpec.makeMeasureSpec(1320, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2868, View.MeasureSpec.EXACTLY));
            mask.layout(0, 0, 1320, 2868);
            NativeBottomBar.measureFeed(mask);
            mask.measure(View.MeasureSpec.makeMeasureSpec(1320, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2868, View.MeasureSpec.EXACTLY));
            mask.layout(0, 0, 1320, 2868);
            assertEquals("Seek must touch the picture side of the same native boundary", bar.getTop()-1, seek.getTop()+seek.getHeight()/2);
            var original = new app.morphe.extension.tiktok.interaction.StatusBarVideoFillTest.Result(1320,2347);
            var before = (app.morphe.extension.tiktok.interaction.StatusBarVideoFillTest.Result)
                    app.morphe.extension.tiktok.interaction.VideoFit.fitted(video, original);
            assertTrue("Fill must work before the first gesture", before.getTranslateY() <= 0);
            assertTrue(before.getHeight() >= bar.getTop());
            var owner = new HoldVideoViewportTest.Edge(video);
            HoldVideoViewport.pinch(owner, true);
            bar.setVisibility(View.GONE);
            var hidden = (app.morphe.extension.tiktok.interaction.StatusBarVideoFillTest.Result)
                    app.morphe.extension.tiktok.interaction.VideoFit.fitted(video, original);
            assertEquals(before.getHeight(), hidden.getHeight());
            assertEquals(before.getTranslateY(), hidden.getTranslateY());
            bar.setVisibility(View.VISIBLE);
            HoldVideoViewport.pinch(owner, false);
            var released = (app.morphe.extension.tiktok.interaction.StatusBarVideoFillTest.Result)
                    app.morphe.extension.tiktok.interaction.VideoFit.fitted(video, original);
            assertEquals(before.getHeight(), released.getHeight());
            assertEquals(before.getTranslateY(), released.getTranslateY());
        }
    }

    @Test public void glassDoesNotReserveTabsInAWindowThatHasNoBottomBar() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        FrameLayout cell = new FrameLayout(Utils.getContext());
        View widgets = new View(Utils.getContext()); widgets.setId(0x7f0aa089);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-1, -1); params.bottomMargin = -152;
        cell.addView(widgets, params);
        var idsField = NativeBottomBar.class.getDeclaredField("IDS"); idsField.setAccessible(true);
        ((ResourceIdCache)idsField.get(null)).putForTests(cell.getContext().getPackageName(), "widget_container", widgets.getId());
        NativeBottomBar.measureCell(cell);
        assertEquals(-152, params.bottomMargin);
    }

    @Test public void glassExpandsTheNativePagerBehindTabsAndRestoresItsStrip() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout mask = new FrameLayout(activity), cell = new FrameLayout(activity);
            LinearLayout pager = new LinearLayout(activity); pager.setOrientation(LinearLayout.VERTICAL);
            pager.setId(0x7f0a9ea4);
            pager.addView(cell, new LinearLayout.LayoutParams(-1, 0, 1));
            View strip = new View(activity); strip.setId(0x7f0a0e95);
            pager.addView(strip, new LinearLayout.LayoutParams(-1, 158));
            mask.addView(pager, new FrameLayout.LayoutParams(-1, -1));
            View widgets = new View(activity); widgets.setId(0x7f0aa089);
            cell.addView(widgets, new FrameLayout.LayoutParams(-1, -1));
            LinearLayout bar = new LinearLayout(activity) {
                @Override protected void onMeasure(int width, int height) {
                    super.onMeasure(width, NativeBottomBar.heightSpec(this, height));
                }
            };
            bar.setId(0x7f0a4ecc);
            mask.addView(bar, new FrameLayout.LayoutParams(-1, 158, Gravity.BOTTOM));
            View seek = new View(activity); seek.setId(0x7f0a9cc5);
            mask.addView(seek, new FrameLayout.LayoutParams(-1, 90, Gravity.BOTTOM));
            activity.setContentView(mask);
            var field = NativeBottomBar.class.getDeclaredField("IDS"); field.setAccessible(true);
            ResourceIdCache ids = (ResourceIdCache) field.get(null);
            String pkg = activity.getPackageName();
            ids.putForTests(pkg, "47.4.3:onp", bar.getId());
            ids.putForTests(pkg, "47.4.3:cnc", strip.getId());
            ids.putForTests(pkg, "viewpager_container", pager.getId());
            ids.putForTests(pkg, "widget_container", widgets.getId());
            ids.putForTests(pkg, "video_seek_bar", seek.getId());
            for (int i = 0; i < 3; i++) {
                NativeBottomBar.measureFeed(mask);
                NativeBottomBar.measureCell(cell);
                mask.measure(View.MeasureSpec.makeMeasureSpec(1320, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(2868, View.MeasureSpec.EXACTLY));
                mask.layout(0, 0, 1320, 2868);
            }
            assertEquals(0, strip.getLayoutParams().height);
            assertEquals(2868, cell.getHeight());
            assertEquals(bar.getTop(), widgets.getBottom());
            assertEquals(bar.getTop() - 1, seek.getTop() + seek.getHeight() / 2);
            assertTrue(NativeBottomBar.prepareFrame(bar));
            Settings.BOTTOM_BAR_STYLE.save("black"); NativeGlassBar.resetForTests();
            NativeBottomBar.measureFeed(mask);
            assertEquals(158, strip.getLayoutParams().height);
        }
    }

    @Test public void newStyleLabelsExistInEveryBundledLanguageAndNoticeMatchesSource() throws Exception {
        String[] keys = {"Bottom bar style", "TikTok original", "Solid black", "Liquid Glass — Kyant",
                "Liquid Glass background","Reflected video blur","Thumbnail blur","Black background",
                "Choose the video-feed background. Thumbnail uses cached progressive blur. LIVE stays transparent around the glass.",
                "Smooth Liquid Glass blur edge",
                "Blend blur into the video across the upper 8 dp. Off keeps blur inside the background row.",
                "Live video behind Liquid Glass",
                "Extend and blur the playing video behind the glass tabs. Off uses the video cover. Only applies to Liquid Glass and may use more battery.",
                "Liquid Glass floats the native tabs over the video. Glass effects require Android 13 or newer."};
        var lookup = app.morphe.extension.tiktok.settings.L10nTranslations.class.getDeclaredMethod("of", String.class);
        lookup.setAccessible(true);
        for (String language : new String[]{"az", "de", "es", "in", "it", "pt-rbr", "ru", "tr", "zh-hans"}) {
            java.util.Map<?, ?> table = (java.util.Map<?, ?>) lookup.invoke(null, language);
            for (String key : keys) assertNotNull(language + ": " + key, table.get(key));
        }
        assertEquals(java.nio.file.Files.readString(java.nio.file.Path.of("NOTICE")).trim(),
                app.morphe.extension.tiktok.settings.preference.LicenseNotice.TEXT.trim());
        assertTrue(app.morphe.extension.tiktok.settings.preference.LicenseNotice.TEXT.contains("Copyright 2025 Kyant"));
    }

    @Test public void liveVideoBackgroundIsEnabledByDefaultAndRemainsIndependent() {
        var setting = Settings.GLASS_LIVE_VIDEO_BACKGROUND;
        try {
            setting.resetToDefault();
            assertTrue(setting.get());
            Settings.BOTTOM_BAR_STYLE.resetToDefault(); NativeGlassBar.resetForTests();
            assertEquals("glass",NativeGlassBar.style());
            assertTrue("The native player backend is rebuilt on restart",setting.rebootApp);
            String style = Settings.BOTTOM_BAR_STYLE.get();
            setting.save(true);
            assertTrue(setting.get());
            assertEquals(style,Settings.BOTTOM_BAR_STYLE.get());
            setting.save(false);
            assertFalse(setting.get());
        } finally { setting.resetToDefault(); }
    }

    @Test @Config(sdk = {35,37})
    public void liveVideoStripUsesBufferCoordinatesAndStopsWhenDisabled() {
        var backdrop = new app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop(() -> {});
        assertEquals(new Rect(10,820,730,980),
                app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.bufferStrip(new Rect(10,20,730,1300),2400,1800,300));
        assertEquals(new Rect(10,20,730,1300),
                app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.bufferStrip(new Rect(10,20,730,1300),200,500,300));
        assertNull(app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.bufferStrip(new Rect(),2400,1800,300));
        assertNull(app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.bufferStrip(new Rect(0,0,720,1280),2400,0,300));
        View bar = new View(Utils.getContext()); bar.layout(0,0,400,100);
        View player = new android.view.TextureView(Utils.getContext());
        assertFalse(backdrop.update(bar,player,false));
        assertFalse(backdrop.wantsFrames());
        backdrop.update(bar,player,true);
        Bitmap output = Bitmap.createBitmap(400,100,Bitmap.Config.ARGB_8888); output.eraseColor(Color.GREEN);
        backdrop.draw(new Canvas(output));
        assertEquals("An unready live source leaves the cover fallback intact",Color.GREEN,output.getPixel(200,50));
        assertTrue(backdrop.update(bar,player,false));
        assertFalse(backdrop.wantsFrames());
        backdrop.close();
    }

    @Test public void liveReflectionPreservesNativeCropInsteadOfSqueezingThePlayer() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get(); FrameLayout root = new FrameLayout(activity);
            View player = new View(activity), bar = new View(activity);
            root.addView(player); root.addView(bar); activity.setContentView(root);
            root.layout(0,0,1320,2868); player.layout(-79,-2,1399,2625); bar.layout(0,2623,1320,2868);
            int[] at = new int[2]; player.getLocationOnScreen(at);
            var replay = new app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.ReplayTransform();
            var transform = replay.update(bar,player,at[1]+player.getHeight(),true);
            float[] points = {79,2627, 739,2527}; transform.mapPoints(points);
            assertArrayEquals(new float[]{0,0,660,100},points,0.01f);
            transform = replay.update(bar,player,at[1]+player.getHeight(),false);
            points = new float[]{79,2625}; transform.mapPoints(points);
            assertArrayEquals(new float[]{0,0},points,0.01f);
        }
    }

    @Implements(TextureView.class)
    public static class TransitionTextureShadow extends org.robolectric.shadows.ShadowTextureView {
        static final java.util.List<float[]> samples = new java.util.ArrayList<>();
        @Implementation protected void draw(Canvas canvas) {
            assertTrue(canvas.isHardwareAccelerated());
            Matrix matrix = new Matrix(); canvas.getMatrix(matrix);
            float[] points = {50,395,50,390}; matrix.mapPoints(points); samples.add(points);
            canvas.drawColor(Color.GREEN);
        }
    }

    @Test @Config(sdk = {35,37}, shadows = TransitionTextureShadow.class, qualifiers = "w400dp-h800dp-mdpi")
    public void liveBlurSamplesRealVideoAboveSeamAndOnlyReflectsBelowIt() throws Exception {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get(); FrameLayout root = new FrameLayout(activity);
            var texture = new android.graphics.SurfaceTexture(0);
            var samples = TransitionTextureShadow.samples; samples.clear();
            TextureView player = new TextureView(activity) {
                @Override public boolean isAvailable() { return true; }
                @Override public android.graphics.SurfaceTexture getSurfaceTexture() { return texture; }
                @Override public Bitmap getBitmap(int width, int height) { throw new AssertionError("No video readback"); }
            };
            java.util.List<float[]> scrimSamples = new java.util.ArrayList<>();
            var scrimBackground = new android.graphics.drawable.ColorDrawable(Color.BLACK) {
                @Override public void draw(Canvas canvas) {
                    Matrix matrix = new Matrix(); canvas.getMatrix(matrix);
                    float[] points = {0,0,0,10}; matrix.mapPoints(points); scrimSamples.add(points);
                    super.draw(canvas);
                }
            };
            View nativeScrim = new View(activity); nativeScrim.setId(0x7f0a1210);
            nativeScrim.setBackground(scrimBackground);
            View bar = new View(activity);
            root.addView(player); root.addView(nativeScrim); root.addView(bar); ((ViewGroup)activity.getWindow().getDecorView()).addView(root,new ViewGroup.LayoutParams(400,600));
            root.layout(0,0,400,600); player.layout(0,0,400,400); bar.layout(0,400,400,600);
            nativeScrim.layout(0,350,400,600);
            Rect originalBounds = new Rect(1,2,3,4); scrimBackground.setBounds(originalBounds);
            var backdrop = new app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop(() -> {});
            try {
                var shadeId = backdrop.getClass().getDeclaredField("shadeId"); shadeId.setAccessible(true);
                shadeId.setInt(backdrop,nativeScrim.getId());
                assertTrue(backdrop.update(bar,player,true));
                assertEquals("The mirrored continuation needs separate real upper pixels",2,samples.size());
                assertEquals("Upper pixels retain the real picture orientation",5,samples.get(0)[1]-samples.get(0)[3],0.01f);
                assertEquals("Only lower pixels are reflected",-5,samples.get(1)[1]-samples.get(1)[3],0.01f);
                var field = backdrop.getClass().getDeclaredField("padding"); field.setAccessible(true);
                int padding = field.getInt(backdrop);
                assertEquals(padding-5,samples.get(0)[1],0.01f);
                assertEquals(padding+5,samples.get(1)[1],0.01f);
                assertEquals("The native bottom scrim must be present in the blur source",1,scrimSamples.size());
                assertEquals(padding-50,scrimSamples.get(0)[1],0.01f);
                assertEquals("The scrim keeps native orientation across reflected pixels",10,
                        scrimSamples.get(0)[3]-scrimSamples.get(0)[1],0.01f);
                assertEquals("Sampling must preserve the original drawable bounds",originalBounds,scrimBackground.getBounds());

                // A real picture already extending behind the tabs is never mirrored.
                samples.clear(); player.layout(0,0,400,600);
                assertTrue(backdrop.update(bar,player,true));
                assertEquals(1,samples.size());
                assertEquals(5,samples.get(0)[1]-samples.get(0)[3],0.01f);
            } finally { backdrop.close(); texture.release(); }
        }
    }

    @Test @Config(sdk = {35,37})
    public void progressiveBlurUsesNormalizedBandsAndIncreasingRadiiWithoutADarkSeam() throws Exception {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get(); FrameLayout root = new FrameLayout(activity);
            View bar = new View(activity); SurfaceView player = new SurfaceView(activity);
            root.addView(player); root.addView(bar); ((ViewGroup)activity.getWindow().getDecorView()).addView(root,new ViewGroup.LayoutParams(400,600));
            root.layout(0,0,400,600); player.layout(0,0,400,400); bar.layout(0,400,400,600);
            var backdrop = new app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop(() -> {});
            try {
                backdrop.update(bar,player,true); // Geometry is independent of decoder readiness.
                var field = backdrop.getClass().getDeclaredField("rise"); field.setAccessible(true);
                float rise = field.getFloat(backdrop);
                assertEquals(8*activity.getResources().getDisplayMetrics().density,rise,0.01f);
                var getter = backdrop.getClass().getDeclaredMethod("getDeepEffects"); getter.setAccessible(true);
                var effects = getter.invoke(backdrop);
                var shaderField = effects.getClass().getDeclaredField("shaders"); shaderField.setAccessible(true);
                var shaders = (Object[])shaderField.get(effects);
                Paint inspect = new Paint();
                Bitmap pixels = Bitmap.createBitmap(1,600,Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(pixels); canvas.translate(0,100);
                // Evaluate the actual AGSL mask in Robolectric's native Skia raster.
                // Production stays on RenderNode/GPU and never enables software video drawing.
                canvas.getClass().getMethod("setHwFeaturesInSwModeEnabled",boolean.class).invoke(canvas,true);
                field = backdrop.getClass().getDeclaredField("padding"); field.setAccessible(true);
                int[] alphaSum = new int[600]; float[] radiusSum = new float[600];
                float[] radii = {0,1,2,4,8,16};
                for (int i=0;i<shaders.length;i++) {
                    var shader=shaders[i];
                    shader.getClass().getMethod("setInputShader",String.class,Shader.class).invoke(shader,
                            "content",new LinearGradient(0,0,0,600,Color.WHITE,Color.WHITE,Shader.TileMode.CLAMP));
                    pixels.eraseColor(Color.TRANSPARENT); inspect.setShader((Shader)shader);
                    int saved=canvas.save(); canvas.translate(0,-field.getInt(backdrop));
                    canvas.drawPaint(inspect); canvas.restoreToCount(saved);
                    for (int y=0;y<600;y++) {
                        int alpha=Color.alpha(pixels.getPixel(0,y));
                        alphaSum[y]+=alpha; radiusSum[y]+=alpha*radii[i];
                    }
                }
                assertEquals(0,alphaSum[(int)(100-rise)-1]);
                float previousRadius=0;
                for (int y=100;y<300;y++) {
                    assertTrue("Normalized PLUS bands must not darken or brighten the join",Math.abs(alphaSum[y]-255)<=2);
                    float radius=radiusSum[y]/alphaSum[y];
                    assertTrue("The blur radius must grow downwards",radius>=previousRadius-0.12f);
                    previousRadius=radius;
                }
                assertTrue("The seam stays close to the 1dp blur",radiusSum[100]/alphaSum[100]<1.2f);
                assertEquals(16, radiusSum[299]/alphaSum[299],0.02f);
                field = backdrop.getClass().getDeclaredField("nativeShadeMask"); field.setAccessible(true);
                inspect.setShader(((Paint)field.get(backdrop)).getShader()); pixels.eraseColor(Color.TRANSPARENT);
                canvas.drawRect(0,-100,1,500,inspect);
                assertEquals("Keep native shading above and at the seam",255,Color.alpha(pixels.getPixel(0,99)));
                assertEquals("Leave the lower row's existing shading intact",0,Color.alpha(pixels.getPixel(0,299)));
                pixels.recycle();
            } finally { backdrop.close(); }
        }
    }

    public static class PlayerConfiguration {
        public final android.view.ViewGroup parent;
        PlayerConfiguration(android.view.ViewGroup parent) { this.parent = parent; }
    }

    public static class PhotoSlideViewPager extends FrameLayout {
        public PhotoSlideViewPager(android.content.Context context) { super(context); }
    }

    @Test public void shortPhotoFramesStayCenteredAfterNativeLayoutAndImageChanges() throws Exception {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get(); FrameLayout player=new FrameLayout(activity);
            PhotoSlideViewPager pager=new PhotoSlideViewPager(activity);
            FrameLayout page=new FrameLayout(activity), frame=new FrameLayout(activity);
            TextureView photo=new TextureView(activity); frame.setId(0x7f0a1212);
            player.addView(pager,new FrameLayout.LayoutParams(-1,-1));
            pager.addView(page,new FrameLayout.LayoutParams(-1,-1));
            page.addView(frame,new FrameLayout.LayoutParams(1320,2120));
            frame.addView(photo,new FrameLayout.LayoutParams(-1,-1)); activity.setContentView(player);
            player.measure(View.MeasureSpec.makeMeasureSpec(1320,1073741824),View.MeasureSpec.makeMeasureSpec(2868,1073741824));
            player.layout(0,0,1320,2868);
            var ids=SeeThroughStatusBar.class.getDeclaredField("PHOTO_IDS");ids.setAccessible(true);
            ((ResourceIdCache)ids.get(null)).putForTests(activity.getPackageName(),"47.4.3:r_g",frame.getId());
            photo.setTranslationX(19); pager.scrollTo(1295,0);
            SeeThroughStatusBar.preparePhotoLayout(player);
            assertEquals("ADB photo: (2868 - 2120) / 2",374,frame.getTop());
            assertEquals(2120,frame.getHeight());assertEquals(2120,photo.getHeight());
            assertEquals(1295,pager.getScrollX());assertEquals(19,photo.getTranslationX(),0);
            assertEquals(1,photo.getScaleX(),0);assertEquals(0,pager.getTranslationY(),0);
            frame.layout(0,0,1320,2000); // Native image/adaption callback starts at the top again.
            assertEquals(434,frame.getTop());
            int[] layouts={0};frame.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->layouts[0]++);
            for(int i=0;i<20;i++)SeeThroughStatusBar.preparePhotoLayout(player);
            assertEquals("A stable photo must not trigger a relayout loop",0,layouts[0]);
            frame.layout(0,0,1320,3000); // Tall images keep their native crop/layout.
            assertEquals(0,frame.getTop());assertEquals(3000,frame.getHeight());
        }
    }

    @Test public void preloadedVideoOverscanCannotLeakIntoThePhotoAboveIt() {
        Assume.assumeTrue(Build.VERSION.SDK_INT>=33);
        Settings.BOTTOM_BAR_STYLE.save("glass");NativeGlassBar.resetForTests();
        FrameLayout mask=new FrameLayout(Utils.getContext());
        View bar=new View(Utils.getContext());
        FrameLayout nextCell=new FrameLayout(Utils.getContext());
        mask.addView(nextCell);mask.addView(bar);nextCell.layout(0,0,20,20);
        HoldVideoViewport.trackGlassCell(nextCell,bar);
        Bitmap pixels=Bitmap.createBitmap(20,40,Bitmap.Config.ARGB_8888);pixels.eraseColor(Color.BLACK);
        Canvas canvas=new Canvas(pixels);Paint paint=new Paint();paint.setColor(Color.GREEN);
        int save=canvas.save();canvas.translate(0,20);
        HoldVideoViewport.clipCell(nextCell,canvas);
        canvas.drawRect(0,-2,20,20,paint);canvas.restoreToCount(save);
        assertEquals("The prior photo's last two rows stay black",Color.BLACK,pixels.getPixel(10,18));
        assertEquals(Color.BLACK,pixels.getPixel(10,19));
        assertEquals("The video still fills its own cell from its first row",Color.GREEN,pixels.getPixel(10,20));
        // A recycled cell outside the main tabs must retain its native status-bar fill.
        mask.removeView(nextCell);
        FrameLayout detail=new FrameLayout(Utils.getContext());detail.addView(nextCell);
        pixels.eraseColor(Color.BLACK);save=canvas.save();canvas.translate(0,20);
        HoldVideoViewport.clipCell(nextCell,canvas);
        canvas.drawRect(0,-2,20,20,paint);canvas.restoreToCount(save);
        assertEquals(Color.GREEN,pixels.getPixel(10,18));
        pixels.recycle();
    }

    @Test public void livePhotoOnSecondPageKeepsNativePlacementInEveryFillStyle() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout player = new FrameLayout(activity);
            PhotoSlideViewPager pager = new PhotoSlideViewPager(activity);
            FrameLayout page = new FrameLayout(activity), slot = new FrameLayout(activity);
            TextureView live = new TextureView(activity);
            player.addView(pager); pager.addView(page); page.addView(slot); slot.addView(live);
            activity.setContentView(player);
            player.layout(0,0,1320,2868); pager.layout(0,0,1320,2868);
            page.layout(1320,0,2640,2868); slot.layout(-76,0,1398,2868);
            live.layout(0,0,1474,2868); pager.scrollTo(1295,0);
            live.setTranslationX(7); live.setTranslationY(13);
            for (String style : new String[]{Settings.STATUS_BAR_STYLE_SCALE, Settings.STATUS_BAR_STYLE_SHIFT,
                    Settings.STATUS_BAR_STYLE_SHIFT_SPLIT, Settings.STATUS_BAR_STYLE_GRADIENT}) {
                Settings.STATUS_BAR_STYLE.save(style);
                SeeThroughStatusBar.fill(player,true);
                player.getViewTreeObserver().dispatchOnPreDraw();
                assertEquals("A Live Photo is not centered as a feed video",7,live.getTranslationX(),0);
                assertEquals(13,live.getTranslationY(),0);
                assertEquals(1,live.getScaleX(),0); assertEquals(1,live.getScaleY(),0);
                assertEquals(1295,pager.getScrollX()); assertEquals(1320,page.getLeft());
                assertEquals(0,player.getTranslationY(),0);
            }
        } finally { Settings.STATUS_BAR_STYLE.resetToDefault(); }
    }

    @Test public void recycledVideoFillIsReleasedWhenLivePhotoPagerArrives() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout player = new FrameLayout(activity), page = new FrameLayout(activity);
            TextureView live = new TextureView(activity);
            player.addView(page); page.addView(live); activity.setContentView(player);
            player.layout(0,0,1320,2868); page.layout(1320,0,2640,2868); live.layout(-76,0,1398,2868);
            Settings.STATUS_BAR_STYLE.save(Settings.STATUS_BAR_STYLE_SCALE);
            Settings.FIT_VIDEO_TO_SCREEN.save(false);
            SeeThroughStatusBar.fill(player,true);
            assertEquals("Reproduces the displacement measured by ADB",-1321,live.getTranslationX(),0);
            player.removeView(page);
            PhotoSlideViewPager pager = new PhotoSlideViewPager(activity);
            player.addView(pager); pager.addView(page);
            SeeThroughStatusBar.fill(player,true);
            assertEquals(0,live.getTranslationX(),0); assertEquals(0,live.getTranslationY(),0);
            assertEquals(1,live.getScaleX(),0); assertEquals(1,live.getScaleY(),0);
            live.setTranslationX(19); // Native motion after the fallback listener is removed.
            player.getViewTreeObserver().dispatchOnPreDraw();
            assertEquals(19,live.getTranslationX(),0);
        } finally {
            Settings.STATUS_BAR_STYLE.resetToDefault(); Settings.FIT_VIDEO_TO_SCREEN.resetToDefault();
        }
    }

    @Test public void nativeLivePreviewUsesTextureForBlackFooterAndRestoresNativeBackendWhenGlassIsOff() {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        try {
            Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
            for (String mode : new String[]{"black", "live", "thumbnail"}) {
                Settings.GLASS_BACKGROUND_MODE.save(mode);
                for (String layout : new String[]{"blurred", "fullscreen"}) {
                    Settings.GLASS_VIDEO_LAYOUT.save(layout); NativeGlassBar.resetForTests();
                    assertTrue("LIVE is a backdrop source even with the black footer", NativeGlassPlayer.preferLiveTexture());
                }
            }
            Settings.BOTTOM_BAR_STYLE.save("black"); NativeGlassBar.resetForTests();
            assertFalse(NativeGlassPlayer.preferLiveTexture());
        } finally {
            Settings.BOTTOM_BAR_STYLE.resetToDefault(); Settings.GLASS_BACKGROUND_MODE.resetToDefault();
            Settings.GLASS_VIDEO_LAYOUT.resetToDefault(); NativeGlassBar.resetForTests();
        }
    }

    @Test public void liveTextureSelectionIsScopedToMainFeedAndBothSettings() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout mask = new FrameLayout(activity), cell = new FrameLayout(activity), player = new FrameLayout(activity);
            cell.setId(0x7f0a9ddb); player.setId(0x7f0a5f0c); cell.addView(player); mask.addView(cell);
            View bar = new View(activity); bar.setId(0x7f0a4ecc); mask.addView(bar);
            activity.setContentView(mask);
            var field = NativeBottomBar.class.getDeclaredField("IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:onp",bar.getId());
            field = NativeGlassPlayer.class.getDeclaredField("IDS"); field.setAccessible(true);
            var ids = (ResourceIdCache)field.get(null);
            ids.putForTests(activity.getPackageName(),"player_view",player.getId());
            ids.putForTests(activity.getPackageName(),"view_rootview",cell.getId());
            Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
            Settings.GLASS_LIVE_VIDEO_BACKGROUND.save(true);
            assertTrue(NativeGlassPlayer.preferTexture(player));
            assertTrue(NativeGlassPlayer.preferTexture(new PlayerConfiguration(player)));
            assertFalse(NativeGlassPlayer.preferTexture(mask));
            assertFalse(NativeGlassPlayer.preferTexture(null));
            mask.removeView(cell);
            assertTrue("Preloaded feed cells must choose their renderer before attach",NativeGlassPlayer.preferTexture(player));
            FrameLayout overlay = new FrameLayout(activity); activity.addContentView(overlay,new FrameLayout.LayoutParams(-1,-1));
            overlay.addView(cell);
            assertFalse("An attached detail/overlay outside the feed mask keeps its native renderer",NativeGlassPlayer.preferTexture(player));
            overlay.removeView(cell); mask.addView(cell);
            Settings.GLASS_LIVE_VIDEO_BACKGROUND.save(false);
            assertFalse(NativeGlassPlayer.preferTexture(player));
            for (String savedBackground:new String[]{"black","thumbnail"}) {
                Settings.GLASS_BACKGROUND_MODE.save(savedBackground);Settings.GLASS_VIDEO_LAYOUT.save("blurred");NativeGlassBar.resetForTests();
                assertFalse("Legacy opaque/thumbnail mode keeps the original backend",NativeGlassPlayer.preferTexture(player));
                Settings.GLASS_VIDEO_LAYOUT.save("fullscreen");NativeGlassBar.resetForTests();
                assertTrue("Fullscreen needs live texture regardless of the saved footer mode",NativeGlassPlayer.preferTexture(player));
            }
            Settings.GLASS_LIVE_VIDEO_BACKGROUND.save(true);
            Settings.BOTTOM_BAR_STYLE.save("black"); NativeGlassBar.resetForTests();
            assertFalse(NativeGlassPlayer.preferTexture(player));
        } finally {
            Settings.GLASS_LIVE_VIDEO_BACKGROUND.resetToDefault();Settings.GLASS_BACKGROUND_MODE.resetToDefault();
            Settings.GLASS_VIDEO_LAYOUT.resetToDefault();Settings.BOTTOM_BAR_STYLE.resetToDefault();NativeGlassBar.resetForTests();
        }
    }

    public static class DecoderHolder {
        final android.view.Surface surface;
        DecoderHolder(android.view.Surface surface) { this.surface = surface; }
        public android.view.Surface getSurface() { return surface; }
    }
    public static class DecoderView extends SurfaceView {
        final DecoderHolder decoder;
        DecoderView(android.content.Context context, android.view.Surface surface) {
            super(context); decoder = new DecoderHolder(surface);
        }
        public DecoderHolder getRelatedSurfaceHolder() { return decoder; }
    }
    @Test @Config(sdk = {35,37}) public void liveCopiesTheDecoderSurfaceAndFallsBackAfterItsRelease() {
        android.graphics.SurfaceTexture texture = new android.graphics.SurfaceTexture(0);
        // Robolectric has no decoder producer; model only its ready/released states.
        android.view.Surface surface = new android.view.Surface(texture) {
            private boolean ready = true;
            @Override public boolean isValid() { return ready; }
            @Override public void release() { ready = false; super.release(); }
        };
        try {
            DecoderView view = new DecoderView(Utils.getContext(),surface);
            assertTrue(surface.isValid());
            assertSame("SimKit's actual producer can differ from the View's holder",surface,
                    app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.decoderSurface(view));
            surface.release();
            assertSame("A released producer cannot replace the native display holder",view.getHolder().getSurface(),
                    app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.decoderSurface(view));
            SurfaceView ordinary = new SurfaceView(Utils.getContext());
            assertSame(ordinary.getHolder().getSurface(),
                    app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.decoderSurface(ordinary));
        } finally { surface.release(); texture.release(); }
    }

    @Test public void liveEdgeRequiresStatusAndSeekCoverageAndRejectsAnUnrelatedPage() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout root = new FrameLayout(activity);
            View player = new View(activity), bar = new View(activity);
            root.addView(player); root.addView(bar); ((ViewGroup)activity.getWindow().getDecorView()).addView(root,new ViewGroup.LayoutParams(400,600));
            root.layout(0,0,400,500); player.layout(0,40,400,400); bar.layout(0,400,400,500);
            Rect visible = new Rect();
            assertFalse("An unfilled status-bar gap must leave the native black row",
                    app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.eligibleEdge(bar,player,visible));
            player.layout(0,0,400,400);
            assertTrue(app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.eligibleEdge(bar,player,visible));
            player.layout(0,40,400,200);
            assertFalse(app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.eligibleEdge(bar,player,visible));
            View unrelated = new View(activity); unrelated.layout(0,0,400,500);
            assertFalse(app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.eligibleEdge(bar,unrelated,visible));
        }
    }

    @Test public void smartGlassRejectsEncodedLetterboxAndTextureInsetsWithoutReadingVideo() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get(); FrameLayout root=new FrameLayout(activity);
            TextureView player=new TextureView(activity) {
                @Override public Bitmap getBitmap(int w,int h) { throw new AssertionError("No live video readback"); }
            };
            View bar=new View(activity); root.addView(player);root.addView(bar);((ViewGroup)activity.getWindow().getDecorView()).addView(root,new ViewGroup.LayoutParams(400,600));
            root.layout(0,0,400,500);player.layout(0,0,400,400);bar.layout(0,400,400,500);
            Bitmap cover=Bitmap.createBitmap(64,128,Bitmap.Config.ARGB_8888); cover.eraseColor(Color.BLACK);
            Canvas canvas=new Canvas(cover);Paint paint=new Paint();paint.setColor(Color.GREEN);canvas.drawRect(0,8,64,120,paint);
            var content=app.morphe.extension.tiktok.interaction.NativeVideoAmbient.detectContent(cover);
            assertTrue(content.top>0 && content.bottom<1);
            app.morphe.extension.tiktok.interaction.NativeVideoAmbient.cover(player,cover,null,content);
            assertFalse("A full-size TextureView can still contain an encoded letterbox",
                    app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.eligibleEdge(bar,player,new Rect()));
            cover.eraseColor(Color.GREEN);
            content=app.morphe.extension.tiktok.interaction.NativeVideoAmbient.detectContent(cover);
            app.morphe.extension.tiktok.interaction.NativeVideoAmbient.cover(player,cover,null,content);
            assertTrue(app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.eligibleEdge(bar,player,new Rect()));
            Matrix inset=new Matrix();inset.setScale(1,.8f,200,200);player.setTransform(inset);
            assertFalse("The picture's internal texture transform matters too",
                    app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.eligibleEdge(bar,player,new Rect()));
            cover.eraseColor(Color.BLACK);
            assertEquals("Do not mistake an entirely dark scene for letterboxing",new RectF(0,0,1,1),
                    app.morphe.extension.tiktok.interaction.NativeVideoAmbient.detectContent(cover));
            cover.recycle();
        }
    }

    @Test public void shopPageExtendsUnderGlassAndRestoresItsNativeReserve() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout mask = new FrameLayout(activity), page = new FrameLayout(activity);
            page.setId(0x7f0a4e80);
            View list = new View(activity); list.setId(0x7f0a37c3); list.setBackgroundColor(Color.BLUE);
            page.addView(list,new FrameLayout.LayoutParams(-1,-1));
            FrameLayout.LayoutParams reserve = new FrameLayout.LayoutParams(-1,-1);
            int gap = Math.round(49 * activity.getResources().getDisplayMetrics().density);
            reserve.bottomMargin = gap; mask.addView(page,reserve);
            LinearLayout bar = new LinearLayout(activity); bar.setId(0x7f0a4ecc);
            View home = new View(activity), shop = new View(activity);
            app.morphe.extension.tiktok.navigation.BottomTabLabels.tabCreated(home,"HOME");
            bar.addView(home); bar.addView(shop); shop.setSelected(true);
            mask.addView(bar,new FrameLayout.LayoutParams(-1,88,Gravity.BOTTOM)); activity.setContentView(mask);
            var field = NativeBottomBar.class.getDeclaredField("IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:onp",bar.getId());
            field = NativeGlassBar.class.getDeclaredField("FOOTER_IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:oln",page.getId());
            mask.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(500,1073741824));
            mask.layout(0,0,400,500);
            assertTrue(NativeGlassBar.clearPageFooters(mask)); assertEquals(0,reserve.bottomMargin);
            mask.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(500,1073741824));
            mask.layout(0,0,400,500);
            Bitmap output = Bitmap.createBitmap(400,500,Bitmap.Config.ARGB_8888); mask.draw(new Canvas(output));
            assertEquals(Color.BLUE,output.getPixel(200,490)); output.recycle();
            reserve.bottomMargin = gap;
            assertTrue(NativeGlassBar.clearPageFooters(mask)); assertEquals(0,reserve.bottomMargin);
            shop.setSelected(false); home.setSelected(true);
            assertTrue(NativeGlassBar.isHome(bar));
            assertTrue(NativeGlassBar.clearPageFooters(mask)); assertEquals(gap,reserve.bottomMargin);
        }
    }

    @Test public void glassBackgroundDoesNotPaintOutsideItsFloatingPill() {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        View bar = new View(Utils.getContext()); bar.layout(0, 0, 1000, 240);
        Bitmap frame = Bitmap.createBitmap(1000, 240, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame); canvas.drawColor(Color.RED);
        NativeGlassRenderer.draw(bar, canvas, 60, false);
        assertEquals(Color.RED, frame.getPixel(0, 120));
        assertEquals(Color.RED, frame.getPixel(500, 239));
        assertEquals("A non-ViewGroup has no fake solid-color glass", Color.RED, frame.getPixel(500, 80));
        NativeGlassRenderer.release(bar); frame.recycle();
    }

    @Test public void pillTracksNativeTabsAndPreservesNativeClicks() {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            LinearLayout bar = new LinearLayout(activity);
            int[] clicks = new int[5];
            for (int i = 0; i < 5; i++) {
                final int idx = i;
                View tab = new View(activity);
                tab.setOnClickListener(v -> clicks[idx]++);
                bar.addView(tab, new LinearLayout.LayoutParams(100, 100));
            }
            activity.setContentView(bar);
            bar.layout(0, 0, 1000, 200);

            NativeGlassBar.prepare(bar);
            for (int i = 0; i < 5; i++) {
                assertTrue("Child " + i + " must perform native click", bar.getChildAt(i).performClick());
                assertEquals(1, clicks[i]);
            }
            NativeGlassBar.release(bar);
        }
    }

    @Test public void originalComposeComponentAttachesWithoutReplacingNativeTouchAndRestoresOnRelease() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            LinearLayout bar = new LinearLayout(activity) {
                @Override public int getChildCount() { return NativeGlassBar.nativeChildCount(this, super.getChildCount()); }
            };
            bar.setOrientation(LinearLayout.HORIZONTAL);
            int[] touches = {0}, clicks = {0};
            for (int i = 0; i < 5; i++) {
                View tab = new View(activity);
                tab.setOnClickListener(v -> clicks[0]++);
                tab.setOnTouchListener((v, event) -> { touches[0]++; return false; });
                bar.addView(tab, new LinearLayout.LayoutParams(0, 80, 1));
            }
            View first = bar.getChildAt(0); first.setSelected(true);
            activity.setContentView(bar);
            bar.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(240, View.MeasureSpec.EXACTLY));
            bar.layout(0, 0, 1000, 240);
            NativeGlassRenderer.draw(bar, new Canvas(), 0, false);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertNotNull("The original component is attached INSIDE the native tabs", bar.getChildAt(5));
            assertEquals(bar.getWidth(), bar.getChildAt(5).getWidth());
            assertEquals("The press/shadow area must not be clipped to a 56dp child", bar.getHeight(), bar.getChildAt(5).getHeight());
            assertFalse(bar.getClipChildren()); assertFalse(bar.getClipToPadding());
            assertEquals("Native measure/layout and tab controllers must still see five tabs", 5, bar.getChildCount());
            assertEquals(0f, first.getAlpha(), 0f);
            // TikTok rebinds tab alpha after navigation/fade animations. It must not bring
            // the original icon/label back underneath the visible Compose copy.
            first.setAlpha(1f);
            NativeGlassRenderer.draw(bar, new Canvas(), 0, false);
            assertEquals("A host rebind must not draw two copies of each tab", 0f, first.getAlpha(), 0f);
            assertEquals(View.VISIBLE, first.getVisibility());
            var fade = VideoOverlayHider.class.getDeclaredMethod("fadeTabIcons", View.class, int.class);
            fade.setAccessible(true);
            int width = first.getWidth(), height = first.getHeight();
            for (int level : new int[]{100, 0, 35, 100}) {
                fade.invoke(null, bar, level);
                assertEquals("Fading Glass must not reveal the native copy", 0f, first.getAlpha(), 0f);
                assertEquals(View.VISIBLE, first.getVisibility());
                assertEquals(width, first.getWidth()); assertEquals(height, first.getHeight());
            }
            assertEquals("The bridge never replaces the native touch listener", true, first.performClick());
            assertEquals(1, clicks[0]);
            for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
                android.view.MotionEvent event = android.view.MotionEvent.obtain(0, 10, action, 30, 20, 0);
                bar.dispatchTouchEvent(event);
                NativeGlassRenderer.touch(bar, event);
                event.recycle();
            }
            assertEquals(2, touches[0]);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals("Mirrored Compose taps must not navigate twice", 2, clicks[0]);
            for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
                android.view.MotionEvent event = android.view.MotionEvent.obtain(20, 30, action, 300, 20, 0);
                bar.dispatchTouchEvent(event);
                NativeGlassRenderer.touch(bar, event);
                event.recycle();
            }
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals("Selecting a different tab also navigates only once", 3, clicks[0]);
            NativeGlassRenderer.release(bar);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertEquals(5, bar.getChildCount());
            assertEquals(1f, first.getAlpha(), 0f);
            assertTrue(bar.getClipChildren()); assertTrue(bar.getClipToPadding());
        }
    }

    @Test public void backdropRecordsCurrentPageWithoutCapturingItselfOrDrawingThePlayer() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(Color.WHITE);
        View page = new View(activity); page.setBackgroundColor(Color.BLUE);
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        View stripe = new View(activity); stripe.setBackgroundColor(Color.GREEN);
        FrameLayout.LayoutParams stripeParams = new FrameLayout.LayoutParams(100, 100);
        stripeParams.leftMargin = 50; stripeParams.topMargin = 200;
        root.addView(stripe, stripeParams);
        int[] outsideDraws = {0};
        View outside = new View(activity) {
            @Override public void draw(Canvas canvas) { outsideDraws[0]++; super.draw(canvas); }
        };
        root.addView(outside, new FrameLayout.LayoutParams(100, 100));
        SurfaceView player = new SurfaceView(activity) {
            @Override public void draw(Canvas canvas) { throw new AssertionError("Backdrop must not draw a player surface"); }
        };
        FrameLayout.LayoutParams playerParams = new FrameLayout.LayoutParams(100, 100);
        playerParams.leftMargin = 200; playerParams.topMargin = 200;
        root.addView(player, playerParams);
        FrameLayout bar = new FrameLayout(activity); bar.setBackgroundColor(Color.BLACK);
        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(-1, 88);
        barParams.topMargin = 200; root.addView(bar, barParams);
        activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 300);
        int[] location = new int[2]; root.getLocationInWindow(location);
        Bitmap bitmap = Bitmap.createBitmap(400, 88, Bitmap.Config.ARGB_8888);
        int background = NativeGlassBackdrop.draw(root, bar, new Canvas(bitmap),
                new Rect(location[0], location[1]+200, location[0]+400, location[1]+288), null, null, Color.WHITE);
        assertEquals(Color.BLUE, bitmap.getPixel(25, 10));
        assertEquals(Color.GREEN, bitmap.getPixel(75, 10));
        assertEquals("A player without a copied frame leaves the page background", Color.BLUE, bitmap.getPixel(225, 10));
        assertEquals("The tab bar's own black background must never feed back into its glass", Color.BLUE, background);
        assertEquals("Views outside the small backdrop region must not be redrawn", 0, outsideDraws[0]);
        bitmap.recycle();
    }

    @Test public void themeProbeOnlyVisitsTheCenterPathWithoutDrawingNativeViews() {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();FrameLayout root=new FrameLayout(activity);
            root.setBackgroundColor(Color.BLUE);
            int[] reads={0},draws={0};
            FrameLayout side=new FrameLayout(activity) {
                @Override public android.graphics.drawable.Drawable getBackground() { reads[0]++;return super.getBackground(); }
                @Override public void draw(Canvas canvas) { draws[0]++;super.draw(canvas); }
            };
            side.setBackgroundColor(Color.RED);
            root.addView(side,new FrameLayout.LayoutParams(50,100));
            View overlay=new View(activity);overlay.setBackgroundColor(0x80ffffff);
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(100,100);p.leftMargin=100;
            root.addView(overlay,p);
            View bar=new View(activity);bar.setBackgroundColor(Color.BLACK);
            root.addView(bar,new FrameLayout.LayoutParams(-1,100));activity.setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(100,1073741824));
            root.layout(0,0,400,100);overlay.setTranslationX(50);
            int[] at=new int[2];root.getLocationInWindow(at);reads[0]=draws[0]=0;
            int color=NativeGlassBackdrop.draw(root,bar,new Canvas(),new Rect(at[0],at[1],at[0]+400,at[1]+100),
                    null,null,Color.WHITE,null,true);
            assertEquals(Color.rgb(128,128,255),color);
            assertEquals("Off-center subtrees do not need background inspection",0,reads[0]);
            assertEquals("Theme probing never calls native drawing",0,draws[0]);
        }
    }

    @org.robolectric.annotation.Implements(android.view.TextureView.class)
    public static class GpuTextureShadow extends org.robolectric.shadows.ShadowTextureView {
        static int draws;
        @org.robolectric.annotation.Implementation protected void draw(Canvas canvas) {
            assertTrue("Video must be recorded on the GPU",canvas.isHardwareAccelerated());
            draws++; canvas.drawColor(Color.GREEN);
        }
    }
    @Test @org.robolectric.annotation.Config(shadows = GpuTextureShadow.class)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void textureBackdropRecordsGpuLayerWithoutBitmapReadback() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        GpuTextureShadow.draws = 0;
        android.view.TextureView texture = new android.view.TextureView(activity) {
            @Override public Bitmap getBitmap(int width, int height) {
                throw new AssertionError("No synchronous video readback");
            }
        };
        View bar = new View(activity);
        root.addView(texture, new FrameLayout.LayoutParams(400,100));
        root.addView(bar, new FrameLayout.LayoutParams(400,100));
        activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(100,1073741824));
        root.layout(0,0,400,100);
        android.graphics.RenderNode node = new android.graphics.RenderNode("testGpuVideo");
        Canvas gpu = (Canvas)node.getClass().getMethod("beginRecording",int.class,int.class).invoke(node,400,100);
        try { NativeGlassBackdrop.draw(root,bar,gpu,new android.graphics.Rect(0,0,400,100),texture,null,Color.BLACK); }
        finally { node.endRecording(); }
        assertEquals(1,GpuTextureShadow.draws);
        Bitmap output = Bitmap.createBitmap(400,100,Bitmap.Config.ARGB_8888);
        NativeGlassBackdrop.draw(root,bar,new Canvas(output),new android.graphics.Rect(0,0,400,100),texture,null,Color.BLACK);
        assertEquals("Never fall back to a software video snapshot",1,GpuTextureShadow.draws);
        node.discardDisplayList(); output.recycle();
    }

    @Test @org.robolectric.annotation.Config(shadows = GpuTextureShadow.class)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void textureBackdropRecordsBothAdjacentVideosDuringPagerTransition() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        GpuTextureShadow.draws = 0;
        android.view.TextureView current = new android.view.TextureView(activity);
        android.view.TextureView adjacent = new android.view.TextureView(activity);
        FrameLayout.LayoutParams currentParams = new FrameLayout.LayoutParams(400, 50);
        FrameLayout.LayoutParams adjacentParams = new FrameLayout.LayoutParams(400, 50);
        adjacentParams.topMargin = 50;
        root.addView(current, currentParams);
        root.addView(adjacent, adjacentParams);
        View bar = new View(activity);
        root.addView(bar, new FrameLayout.LayoutParams(400, 100));
        activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 400, 100);
        int[] at = new int[2]; root.getLocationInWindow(at);
        android.graphics.RenderNode node = new android.graphics.RenderNode("testAdjacentGpuVideos");
        Canvas gpu = (Canvas)node.getClass().getMethod("beginRecording", int.class, int.class).invoke(node, 400, 100);
        try {
            NativeGlassBackdrop.draw(root, bar, gpu,
                    new Rect(at[0], at[1], at[0] + 400, at[1] + 100),
                    current, null, Color.BLACK, null, false, java.util.Arrays.<View>asList(current, adjacent));
        } finally { node.endRecording(); }
        assertEquals("Both visible player textures must cover their part of the lens backdrop", 2, GpuTextureShadow.draws);
        node.discardDisplayList();
    }

    @Test(timeout = 30000) public void nativeContentPassSkipsGlassAndDoesNotTraverseContentTwice() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            int[] sourceDraws = {0}, barDraws = {0};
            FrameLayout mask = new FrameLayout(activity);
            View source = new View(activity) {
                @Override public void draw(Canvas canvas) { sourceDraws[0]++; canvas.drawColor(Color.BLUE); }
            };
            LinearLayout bar = new LinearLayout(activity) {
                @Override public int getChildCount() { return NativeGlassBar.nativeChildCount(this,super.getChildCount()); }
                @Override public void draw(Canvas canvas) { barDraws[0]++; }
            };
            for (int i = 0; i < 5; i++) bar.addView(new View(activity),new LinearLayout.LayoutParams(80,60));
            bar.getChildAt(1).setSelected(true);
            bar.setId(0x7f0a4ecc);
            mask.addView(source,new FrameLayout.LayoutParams(400,400));
            mask.addView(bar,new FrameLayout.LayoutParams(400,88,Gravity.BOTTOM));
            activity.setContentView(mask);
            var idsField = NativeBottomBar.class.getDeclaredField("IDS"); idsField.setAccessible(true);
            ((ResourceIdCache)idsField.get(null)).putForTests(activity.getPackageName(),"47.4.3:onp",bar.getId());
            mask.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(400,1073741824));
            mask.layout(0,0,400,400);
            NativeGlassRenderer.draw(bar,new Canvas(),0,false);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500));
            sourceDraws[0] = 0;
            android.graphics.RenderNode output = new android.graphics.RenderNode("nativeMaskTest");
            Canvas gpu = (Canvas)output.getClass().getMethod("beginRecording",int.class,int.class).invoke(output,400,400);
            Canvas pass = NativeGlassRenderer.beginScene(mask,gpu);
            assertNotSame("Hardware content must be recorded into a shared display list",gpu,pass);
            assertFalse(NativeGlassRenderer.skipSceneChild(mask,source));
            assertTrue("Never capture the glass into its own background",NativeGlassRenderer.skipSceneChild(mask,bar));
            source.draw(pass); // Simulates the ORIGINAL parent's single content traversal.
            assertSame(bar,NativeGlassRenderer.endScene(mask,gpu));
            assertFalse(NativeGlassRenderer.skipSceneChild(mask,bar));
            bar.draw(gpu); // The original drawChild draws tabs once after the content.
            output.endRecording();
            assertEquals(1,sourceDraws[0]); assertEquals(1,barDraws[0]);
            android.view.SurfaceView surface = new android.view.SurfaceView(activity);
            mask.addView(surface,new FrameLayout.LayoutParams(400,200)); surface.layout(0,0,400,200);
            var layout = android.view.ViewTreeObserver.class.getDeclaredMethod("dispatchOnGlobalLayout");
            layout.setAccessible(true); layout.invoke(mask.getViewTreeObserver());
            android.graphics.RenderNode surfaceOutput = new android.graphics.RenderNode("surfaceSafety");
            Canvas surfaceCanvas = (Canvas)surfaceOutput.getClass().getMethod("beginRecording",int.class,int.class).invoke(surfaceOutput,400,400);
            assertSame("Never replay a SurfaceView compositor node into refracting glass",surfaceCanvas,NativeGlassRenderer.beginScene(mask,surfaceCanvas));
            assertNull(NativeGlassRenderer.endScene(mask,surfaceCanvas));
            surfaceOutput.endRecording(); surfaceOutput.discardDisplayList();
            Canvas software = new Canvas(Bitmap.createBitmap(400,400,Bitmap.Config.ARGB_8888));
            assertSame("Software rendering must keep the original native path",software,NativeGlassRenderer.beginScene(mask,software));
            assertNull(NativeGlassRenderer.endScene(mask,software));
            NativeGlassRenderer.release(bar); output.discardDisplayList();
        }
    }

    @Test public void otherTabsRemoveNativeFooterWhileHomeKeepsItsBlackSlot() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout mask = new FrameLayout(activity), page = new FrameLayout(activity);
            page.setBackgroundColor(Color.GREEN);
            View footer = new View(activity); footer.setId(0x7f0a7a11); footer.setBackgroundColor(Color.BLACK);
            page.addView(footer,new FrameLayout.LayoutParams(-1,80,Gravity.BOTTOM));
            mask.addView(page,new FrameLayout.LayoutParams(-1,-1));
            LinearLayout bar = new LinearLayout(activity); bar.setId(0x7f0a4ecc);
            View home = new View(activity), friends = new View(activity);
            home.setId(0x7f0a4ec4); bar.addView(home); bar.addView(friends);
            mask.addView(bar,new FrameLayout.LayoutParams(-1,88,Gravity.BOTTOM)); activity.setContentView(mask);
            var field = NativeBottomBar.class.getDeclaredField("IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:onp",bar.getId());
            field = NativeGlassBar.class.getDeclaredField("FOOTER_IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:wr4",footer.getId());
            field = app.morphe.extension.tiktok.blockauthor.FeedVisibility.class.getDeclaredField("IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:onh",home.getId());
            mask.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(500,1073741824));
            mask.layout(0,0,400,500);
            home.setSelected(true);
            assertFalse(NativeGlassBar.clearPageFooters(mask));
            assertEquals("Home must retain its black footer",80,footer.getLayoutParams().height);
            assertEquals(1f,footer.getAlpha(),0f);
            home.setSelected(false); friends.setSelected(true);
            assertTrue(NativeBottomBar.measureFeed(mask));
            assertEquals(0,footer.getLayoutParams().height); assertEquals(0f,footer.getAlpha(),0f);
            mask.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(500,1073741824));
            mask.layout(0,0,400,500);
            Bitmap output = Bitmap.createBitmap(400,500,Bitmap.Config.ARGB_8888);
            mask.draw(new Canvas(output));
            assertEquals("Content must continue below the middle of the floating bar",Color.GREEN,output.getPixel(200,470));
            assertFalse("An unchanged frame must not request another layout",NativeGlassBar.clearPageFooters(mask));
            // A late native writer can change params after layout has already cleared
            // the mask's request flag. The cached discovery must still enforce the slot.
            assertFalse(mask.isLayoutRequested());
            footer.getLayoutParams().height = 70; footer.setAlpha(1f);
            assertTrue(NativeGlassBar.clearPageFooters(mask));
            assertEquals(0,footer.getLayoutParams().height); assertEquals(0f,footer.getAlpha(),0f);
            ViewGroup.LayoutParams params = footer.getLayoutParams(); params.height = 90; footer.setLayoutParams(params);
            assertTrue("A native rebind must not bring the black slot back",NativeGlassBar.clearPageFooters(mask));
            friends.setSelected(false); home.setSelected(true);
            assertTrue(NativeGlassBar.clearPageFooters(mask));
            assertEquals("Home restores the latest native height",90,footer.getLayoutParams().height);
            assertEquals(1f,footer.getAlpha(),0f);
            assertFalse(NativeGlassBar.clearPageFooters(mask));
            output.recycle();
        }
    }

    @Test public void friendsListExtendsUnderBarAndSurvivesLateLayoutAndEmptySelection() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout mask = new FrameLayout(activity); mask.setBackgroundColor(Color.GREEN);
            FrameLayout list = new FrameLayout(activity); list.setId(0x7f0a28c2); list.setBackgroundColor(Color.BLUE);
            list.setPadding(0,0,0,70);
            FrameLayout.LayoutParams listParams = new FrameLayout.LayoutParams(-1,-1);
            listParams.topMargin = 50; listParams.bottomMargin = 58; mask.addView(list,listParams);
            LinearLayout bar = new LinearLayout(activity); bar.setId(0x7f0a4ecc);
            View home = new View(activity), friends = new View(activity); home.setId(0x7f0a4ec4);
            bar.addView(home); bar.addView(friends); friends.setSelected(true);
            mask.addView(bar,new FrameLayout.LayoutParams(-1,88,Gravity.BOTTOM)); activity.setContentView(mask);
            var field = NativeBottomBar.class.getDeclaredField("IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:onp",bar.getId());
            field = NativeGlassBar.class.getDeclaredField("FOOTER_IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:hj6",list.getId());
            field = app.morphe.extension.tiktok.blockauthor.FeedVisibility.class.getDeclaredField("IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:onh",home.getId());
            mask.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(500,1073741824));
            mask.layout(0,0,400,500);
            assertEquals(442,list.getBottom());
            assertTrue(NativeGlassBar.clearPageFooters(mask));
            mask.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(500,1073741824));
            mask.layout(0,0,400,500);
            Bitmap output = Bitmap.createBitmap(400,500,Bitmap.Config.ARGB_8888); mask.draw(new Canvas(output));
            assertEquals("The list's own background must continue below the bar centre",Color.BLUE,output.getPixel(200,470));
            assertEquals(50,list.getTop()); assertEquals(70,list.getPaddingBottom());
            assertFalse(mask.isLayoutRequested());
            listParams.bottomMargin = 58; // Late native mutation with no layout-request flag.
            assertTrue(NativeGlassBar.clearPageFooters(mask)); assertEquals(0,listParams.bottomMargin);
            friends.setSelected(false); // Native tab transaction has no selection for one frame.
            NativeGlassBar.clearPageFooters(mask);
            assertEquals("An empty selection must not restore a black gap",0,listParams.bottomMargin);
            home.setSelected(true); assertTrue(NativeGlassBar.clearPageFooters(mask));
            assertEquals("Home keeps native geometry",58,listParams.bottomMargin);
            output.recycle();
        }
    }

    @Test(timeout = 30000) public void glassOwnsPointerBeforeOverlappingSeekAndKeepsItOutsideTheCapsule() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout mask = new FrameLayout(activity) {
                @Override public boolean dispatchTouchEvent(MotionEvent event) {
                    if (NativeGlassBar.dispatchFromMask(this,event)) return true;
                    return super.dispatchTouchEvent(event);
                }
            };
            LinearLayout bar = new LinearLayout(activity) {
                @Override public int getChildCount() { return NativeGlassBar.nativeChildCount(this,super.getChildCount()); }
                @Override public boolean dispatchTouchEvent(MotionEvent event) {
                    return NativeGlassBar.consumeTouch(this,event) || super.dispatchTouchEvent(event);
                }
            };
            bar.setId(0x7f0a4ecc);
            int[] clicks = {0}, seeks = {0};
            for (int i = 0; i < 5; i++) {
                final int index = i;
                View tab = new View(activity);
                tab.setOnClickListener(v -> {
                    clicks[0]++;
                    for (int j = 0; j < 5; j++) bar.getChildAt(j).setSelected(j == index);
                });
                tab.setSelected(i == 0);
                bar.addView(tab,new LinearLayout.LayoutParams(80,56));
            }
            mask.addView(bar,new FrameLayout.LayoutParams(-1,NativeGlassBar.reserve(bar),Gravity.BOTTOM));
            View seek = new View(activity); seek.setOnTouchListener((v,event) -> { seeks[0]++; return true; });
            mask.addView(seek,new FrameLayout.LayoutParams(-1,180,Gravity.BOTTOM));
            activity.setContentView(mask);
            var field = NativeBottomBar.class.getDeclaredField("IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:onp",bar.getId());
            mask.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(500,1073741824));
            mask.layout(0,0,400,500);
            NativeGlassRenderer.draw(bar,new Canvas(),0,false);
            var looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
            looper.idleFor(java.time.Duration.ofMillis(500));
            long down = android.os.SystemClock.uptimeMillis();
            float density = bar.getResources().getDisplayMetrics().density;
            float homeX = bar.getLeft()+16*density+(bar.getWidth()-32*density)*0.1f;
            float capsuleY = bar.getTop()+36*density;
            float seekY = bar.getTop()-10*density;
            float beyondX = bar.getLeft()+bar.getWidth()+50;
            // The lowered capsule overlaps native seek. Claim it before native dispatch.
            MotionEvent event = MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,homeX,capsuleY,0);
            assertTrue(mask.dispatchTouchEvent(event)); event.recycle();
            looper.idleFor(java.time.Duration.ofMillis(160));
            for (float x : new float[]{bar.getWidth()*0.3f,bar.getWidth()*0.5f,bar.getWidth()*0.8f,beyondX}) {
                event = MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),MotionEvent.ACTION_MOVE,x,capsuleY,0);
                assertTrue("An owned drag stays with the pill outside its bounds",mask.dispatchTouchEvent(event)); event.recycle();
                looper.idleFor(java.time.Duration.ofMillis(16));
            }
            event = MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,beyondX,capsuleY,0);
            assertTrue(mask.dispatchTouchEvent(event)); event.recycle();
            looper.idleFor(java.time.Duration.ofMillis(250));
            assertEquals("No part of the capsule gesture may reach seek",0,seeks[0]);
            assertTrue("The original Compose drag must navigate through native actions",clicks[0] > 0);
            assertEquals("A drag must select only once",1,clicks[0]);
            float friendX = bar.getLeft()+16*density+(bar.getWidth()-32*density)*0.3f;
            down = android.os.SystemClock.uptimeMillis();
            event = MotionEvent.obtain(down,down,MotionEvent.ACTION_DOWN,friendX,capsuleY,0);
            assertTrue(mask.dispatchTouchEvent(event)); event.recycle();
            looper.idleFor(java.time.Duration.ofMillis(32));
            event = MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,friendX,capsuleY,0);
            assertTrue(mask.dispatchTouchEvent(event)); event.recycle();
            looper.idleFor(java.time.Duration.ofMillis(100));
            assertTrue("A plain tap must still select its native tab",bar.getChildAt(1).isSelected());
            assertEquals("A tap must invoke native navigation exactly once",2,clicks[0]);
            assertEquals(0,seeks[0]);
            event = MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),MotionEvent.ACTION_DOWN,homeX,seekY,0);
            assertTrue(mask.dispatchTouchEvent(event)); event.recycle();
            assertTrue("A down above the capsule must still reach the original seek",seeks[0] > 0);
            event = MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),MotionEvent.ACTION_CANCEL,homeX,seekY,0);
            mask.dispatchTouchEvent(event); event.recycle();
            NativeGlassRenderer.release(bar); looper.idle();
        }
    }

    @Test public void ambientBelongsOnlyToTheSelectedHomeTab() throws Exception {
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            LinearLayout bar = new LinearLayout(activity);
            View home = new View(activity), friends = new View(activity);
            home.setId(0x7f0a4eb7); friends.setId(0x7f0a4eb6);
            bar.addView(home); bar.addView(friends); activity.setContentView(bar);
            var field = app.morphe.extension.tiktok.blockauthor.FeedVisibility.class.getDeclaredField("IDS"); field.setAccessible(true);
            ((ResourceIdCache)field.get(null)).putForTests(activity.getPackageName(),"47.4.3:onh",home.getId());
            home.setSelected(true); assertTrue(NativeGlassBar.isHome(bar));
            home.setSelected(false); friends.setSelected(true);
            assertFalse("Friends must never receive the Home gradient",NativeGlassBar.isHome(bar));
            friends.setSelected(false); assertFalse(NativeGlassBar.isHome(bar));
        }
    }

    @Test public void backdropSleepsOnStaticPagesAndWakesOnScroll() throws Exception {
        Assume.assumeTrue(Build.VERSION.SDK_INT >= 33);
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            LinearLayout bar = new LinearLayout(activity) {
                @Override public int getChildCount() { return NativeGlassBar.nativeChildCount(this, super.getChildCount()); }
            };
            bar.addView(new View(activity), new LinearLayout.LayoutParams(100, 60));
            activity.setContentView(bar);
            bar.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(88, View.MeasureSpec.EXACTLY));
            bar.layout(0, 0, 400, 88);
            NativeGlassRenderer.draw(bar, new Canvas(), 0, false);
            var looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
            looper.idleFor(java.time.Duration.ofSeconds(2));
            var field = Class.forName("app.morphe.extension.tiktok.glass.NativeLiquidTabs").getDeclaredField("hosts");
            field.setAccessible(true);
            Object host = ((java.util.Map<?, ?>)field.get(null)).get(bar);
            var version = host.getClass().getDeclaredMethod("getBackdropVersion"); version.setAccessible(true);
            int idleVersion = (int)version.invoke(host);
            looper.idleFor(java.time.Duration.ofSeconds(2));
            assertEquals("Static pages must stop recording/invalidation", idleVersion, (int)version.invoke(host));
            var scroll = android.view.ViewTreeObserver.class.getDeclaredMethod("dispatchOnScrollChanged");
            scroll.setAccessible(true); scroll.invoke(bar.getViewTreeObserver());
            looper.idle();
            assertTrue("Scrolling must refresh the native page behind the glass", (int)version.invoke(host) > idleVersion);
            NativeGlassRenderer.release(bar);
            looper.idle();
        }
    }

    @Test @Config(sdk={35,37}) public void blackHomeSleepsAndLiveOrOtherTabsRestoreBackdrop() throws Exception {
        // A continuous vsync source needs a real frame interval in the virtual clock.
        var frameDelay = org.robolectric.shadows.ShadowChoreographer.getFrameDelay();
        boolean framePaused = org.robolectric.shadows.ShadowChoreographer.isPaused();
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        Settings.BOTTOM_BAR_STYLE.save("glass"); NativeGlassBar.resetForTests();
        Settings.GLASS_VIDEO_LAYOUT.save("blurred");NativeGlassBar.resetForTests();Settings.GLASS_BACKGROUND_MODE.save("black");
        LinearLayout bar = null;
        try (var controller = Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity = controller.get();
            FrameLayout content = new FrameLayout(activity);
            TextureView player = new TextureView(activity);
            bar = new LinearLayout(activity) {
                @Override public int getChildCount() { return NativeGlassBar.nativeChildCount(this, super.getChildCount()); }
            };
            bar.addView(new View(activity), new LinearLayout.LayoutParams(100,60));
            content.addView(player,new FrameLayout.LayoutParams(400,420));
            content.addView(bar,new FrameLayout.LayoutParams(400,88,Gravity.BOTTOM));
            activity.setContentView(content);
            content.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(500,View.MeasureSpec.EXACTLY));
            content.layout(0,0,400,500);
            NativeGlassRenderer.draw(bar,new Canvas(),0,true);
            var looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());
            looper.idleFor(java.time.Duration.ofSeconds(2));
            var hosts = Class.forName("app.morphe.extension.tiktok.glass.NativeLiquidTabs").getDeclaredField("hosts");
            hosts.setAccessible(true);
            Object host = ((java.util.Map<?,?>)hosts.get(null)).get(bar);
            assertNotNull(host);runGlassCaptureFrame(host);
            var scheduled = host.getClass().getDeclaredField("scheduled"); scheduled.setAccessible(true);
            var version = host.getClass().getDeclaredMethod("getBackdropVersion"); version.setAccessible(true);
            var black = host.getClass().getDeclaredMethod("blackFeedBackground"); black.setAccessible(true);
            var node = host.getClass().getDeclaredField("backdropNode"); node.setAccessible(true);
            assertEquals(true,black.invoke(host));
            assertFalse("Opaque Home must stop its sampler",scheduled.getBoolean(host));
            assertFalse("Opaque Home must not record the native tree",((RenderNode)node.get(host)).hasDisplayList());
            // Finish pending native layout pulses before checking steady-state idleness.
            for (int i=0;i<3;i++) {
                ((ViewTreeObserver.OnPreDrawListener)host).onPreDraw();
                looper.idleFor(java.time.Duration.ofMillis(200));runGlassCaptureFrame(host);
            }
            int idleVersion = (int)version.invoke(host);
            for (int i=0;i<5;i++) {
                ((ViewTreeObserver.OnPreDrawListener)host).onPreDraw();
                looper.idleFor(java.time.Duration.ofMillis(200));
            }
            assertEquals("Video redraws must not wake the opaque backdrop",idleVersion,(int)version.invoke(host));
            // A newly visible LIVE producer must wake even without a scroll event.
            var live = app.morphe.extension.tiktok.interaction.NativeLivePreview.class.getDeclaredField("FEED_LIVE");
            live.setAccessible(true);
            @SuppressWarnings("unchecked") var marked = (java.util.Map<View,java.lang.ref.WeakReference<View>>)live.get(null);
            marked.put(player,new java.lang.ref.WeakReference<>(content));
            ((ViewTreeObserver.OnPreDrawListener)host).onPreDraw();
            looper.idleFor(java.time.Duration.ofMillis(100));runGlassCaptureFrame(host);
            assertEquals("LIVE must keep its native backdrop in black mode",false,black.invoke(host));
            assertTrue("LIVE must resume the existing sampler",scheduled.getBoolean(host));
            marked.remove(player);
            ((ViewTreeObserver.OnPreDrawListener)host).onPreDraw();
            looper.idleFor(java.time.Duration.ofMillis(100));runGlassCaptureFrame(host);
            assertEquals(true,black.invoke(host));
            assertFalse("Returning to ordinary video must sleep again",scheduled.getBoolean(host));
            NativeGlassRenderer.draw(bar,new Canvas(),0,false);
            looper.idleFor(java.time.Duration.ofMillis(100));runGlassCaptureFrame(host);
            assertEquals("Other tabs must never take the opaque Home shortcut",false,black.invoke(host));
            assertTrue("Other tabs must record their own native content",((RenderNode)node.get(host)).hasDisplayList());
        } finally {
            if (bar != null) NativeGlassRenderer.release(bar);
            Settings.GLASS_VIDEO_LAYOUT.resetToDefault();Settings.GLASS_BACKGROUND_MODE.resetToDefault();
            Settings.BOTTOM_BAR_STYLE.resetToDefault(); NativeGlassBar.resetForTests();
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(frameDelay);
            org.robolectric.shadows.ShadowChoreographer.setPaused(framePaused);
        }
    }

    @Test @Config(sdk={35,37}) public void fullscreenGlassKeepsBackdropButDoesNotPaintBackgroundOrBuildBlur() throws Exception {
        // A continuous vsync source needs a real frame interval in the virtual clock.
        var frameDelay = org.robolectric.shadows.ShadowChoreographer.getFrameDelay();
        boolean framePaused = org.robolectric.shadows.ShadowChoreographer.isPaused();
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        org.robolectric.shadows.ShadowChoreographer.setFrameDelay(java.time.Duration.ofMillis(16));
        Settings.BOTTOM_BAR_STYLE.save("glass");NativeGlassBar.resetForTests();
        Settings.GLASS_VIDEO_LAYOUT.save("fullscreen");NativeGlassBar.resetForTests();Settings.GLASS_BACKGROUND_MODE.save("black");
        LinearLayout bar=null;
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();FrameLayout content=new FrameLayout(activity);
            TextureView player=new TextureView(activity);
            bar=new LinearLayout(activity) {
                @Override public int getChildCount() { return NativeGlassBar.nativeChildCount(this,super.getChildCount()); }
            };
            bar.addView(new View(activity),new LinearLayout.LayoutParams(100,60));
            content.addView(player,new FrameLayout.LayoutParams(400,500));
            FrameLayout dock=new FrameLayout(activity);
            dock.addView(bar,new FrameLayout.LayoutParams(400,88));
            content.addView(dock,new FrameLayout.LayoutParams(400,88,Gravity.BOTTOM));activity.setContentView(content);
            content.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(500,View.MeasureSpec.EXACTLY));
            content.layout(0,0,400,500);NativeGlassRenderer.draw(bar,new Canvas(),0,true);
            var looper=org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper());looper.idleFor(java.time.Duration.ofSeconds(1));
            var hosts=Class.forName("app.morphe.extension.tiktok.glass.NativeLiquidTabs").getDeclaredField("hosts");hosts.setAccessible(true);
            Object host=((java.util.Map<?,?>)hosts.get(null)).get(bar);assertNotNull(host);runGlassCaptureFrame(host);
            var selectedVideo=host.getClass().getDeclaredField("video");selectedVideo.setAccessible(true);
            assertSame("Player can be a sibling of the native tabs mask",player,((java.lang.ref.WeakReference<?>)selectedVideo.get(host)).get());
            TextureView incoming=new TextureView(activity);
            content.addView(incoming,0,new FrameLayout.LayoutParams(400,500));incoming.layout(0,0,400,500);
            player.setAlpha(0f); // Native preloaded/recycled views can remain attached and VISIBLE.
            looper.idleFor(java.time.Duration.ofMillis(250));runGlassCaptureFrame(host);
            assertSame("A periodic source probe must replace the retained old player",incoming,((java.lang.ref.WeakReference<?>)selectedVideo.get(host)).get());
            var black=host.getClass().getDeclaredMethod("blackFeedBackground");black.setAccessible(true);
            assertEquals("A saved black footer must not occlude fullscreen",false,black.invoke(host));
            var draw=host.getClass().getDeclaredMethod("drawVideoBackground",View.class,Canvas.class);draw.setAccessible(true);
            Bitmap pixels=Bitmap.createBitmap(400,88,Bitmap.Config.ARGB_8888);draw.invoke(host,bar,new Canvas(pixels));
            assertEquals("No black/blurred footer outside the glass",Color.TRANSPARENT,pixels.getPixel(200,40));
            var scheduled=host.getClass().getDeclaredField("scheduled");scheduled.setAccessible(true);
            assertTrue("Raw video still feeds the refracting lens",scheduled.getBoolean(host));
            var thumbnail=host.getClass().getDeclaredField("thumbnailBackdrop");thumbnail.setAccessible(true);
            Object cache=thumbnail.get(host);var ready=cache.getClass().getDeclaredMethod("ready");ready.setAccessible(true);
            assertEquals(false,ready.invoke(cache));
            var live=host.getClass().getDeclaredField("liveBackdrop");live.setAccessible(true);
            assertFalse(((app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop)live.get(host)).wantsFrames());
            pixels.recycle();
        } finally {
            if (bar!=null) NativeGlassRenderer.release(bar);
            Settings.GLASS_VIDEO_LAYOUT.resetToDefault();Settings.GLASS_BACKGROUND_MODE.resetToDefault();
            Settings.BOTTOM_BAR_STYLE.resetToDefault();NativeGlassBar.resetForTests();
            org.robolectric.shadows.ShadowChoreographer.setFrameDelay(frameDelay);
            org.robolectric.shadows.ShadowChoreographer.setPaused(framePaused);
        }
    }

    @Test public void allDynamicCapsulesFollowDisplayFramesWithoutTimerThrottling() {
        assertEquals(0L,app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.capsuleCopyIntervalMs(true,0));
        assertEquals(0L,app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.capsuleCopyIntervalMs(true,2));
        assertEquals(0L,app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.capsuleCopyIntervalMs(false,0));
        assertEquals(0L,app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.capsuleCopyIntervalMs(true,3));
        assertEquals(0L,app.morphe.extension.tiktok.glass.NativeGlassVideoBackdrop.capsuleCopyIntervalMs(false,3));
    }

    @Test public void surfaceBackdropKeepsSinglePixelDetailAtDisplayResolution() {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();FrameLayout root=new FrameLayout(activity);
            SurfaceView video=new SurfaceView(activity);View bar=new View(activity);
            root.addView(video,new FrameLayout.LayoutParams(400,100));
            root.addView(bar,new FrameLayout.LayoutParams(400,100));
            // Offscreen traversal tests pixel replay without creating a real native Surface.
            root.layout(0,0,400,100);video.layout(0,0,400,100);bar.layout(0,0,400,100);
            Bitmap frame=Bitmap.createBitmap(400,100,Bitmap.Config.ARGB_8888);
            for (int x=0;x<400;x++) for (int y=0;y<100;y++) frame.setPixel(x,y,x%2==0?Color.RED:Color.BLUE);
            Bitmap output=Bitmap.createBitmap(400,100,Bitmap.Config.ARGB_8888);
            NativeGlassBackdrop.draw(root,bar,new Canvas(output),new Rect(0,0,400,100),video,frame,Color.BLACK);
            for (int x=0;x<400;x++) assertEquals("Single-pixel detail at x="+x,frame.getPixel(x,50),output.getPixel(x,50));
            output.recycle();frame.recycle();
        }
    }

    @Test @Config(sdk={35,37}, shadows=GpuTextureShadow.class)
    public void idleTextureRefreshesGpuBackdropEvenWhenTimestampIsUnavailableAndSceneIsCached() throws Exception {
        boolean framePaused=org.robolectric.shadows.ShadowChoreographer.isPaused();
        org.robolectric.shadows.ShadowChoreographer.setPaused(true);
        Settings.BOTTOM_BAR_STYLE.save("glass");NativeGlassBar.resetForTests();
        Settings.GLASS_VIDEO_LAYOUT.save("fullscreen");NativeGlassBar.resetForTests();Settings.GLASS_BACKGROUND_MODE.save("black");
        LinearLayout bar=null;
        long[] timestamp={0L};
        android.graphics.SurfaceTexture pixels=new android.graphics.SurfaceTexture(0) {
            @Override public long getTimestamp() { return timestamp[0]; }
        };
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();FrameLayout mask=new FrameLayout(activity) {
                @Override protected boolean drawChild(Canvas canvas,View child,long time) {
                    if ("suppressed native footer".equals(child.getTag())) return false;
                    return super.drawChild(canvas,child,time);
                }
            };
            int[] footerDraws={0};
            View footer=new View(activity) {
                @Override public void draw(Canvas canvas) { footerDraws[0]++;canvas.drawColor(Color.RED); }
            };
            footer.setTag("suppressed native footer");
            TextureView player=new TextureView(activity) {
                @Override public boolean isAvailable() { return true; }
                @Override public android.graphics.SurfaceTexture getSurfaceTexture() { return pixels; }
                @Override public Bitmap getBitmap(int w,int h) { throw new AssertionError("Keep GPU replay"); }
            };
            bar=new LinearLayout(activity) {
                @Override public int getChildCount() { return NativeGlassBar.nativeChildCount(this,super.getChildCount()); }
            };
            bar.setId(0x7f0a4ecc);bar.addView(new View(activity),new LinearLayout.LayoutParams(100,60));
            mask.addView(player,new FrameLayout.LayoutParams(400,500));
            mask.addView(footer,new FrameLayout.LayoutParams(400,500));
            mask.addView(bar,new FrameLayout.LayoutParams(400,88,Gravity.BOTTOM));activity.setContentView(mask);
            var ids=NativeBottomBar.class.getDeclaredField("IDS");ids.setAccessible(true);
            ((ResourceIdCache)ids.get(null)).putForTests(activity.getPackageName(),"47.4.3:onp",bar.getId());
            mask.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(500,View.MeasureSpec.EXACTLY));
            mask.layout(0,0,400,500);NativeGlassRenderer.draw(bar,new Canvas(),0,true);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200));
            var hosts=Class.forName("app.morphe.extension.tiktok.glass.NativeLiquidTabs").getDeclaredField("hosts");hosts.setAccessible(true);
            Object host=((java.util.Map<?,?>)hosts.get(null)).get(bar);assertNotNull(host);
            var snapshot=host.getClass().getDeclaredMethod("snapshot",ViewGroup.class);snapshot.setAccessible(true);
            var record=host.getClass().getDeclaredMethod("recordBackdrop",ViewGroup.class);record.setAccessible(true);
            var dirty=host.getClass().getDeclaredField("backdropDirty");dirty.setAccessible(true);
            var node=host.getClass().getDeclaredField("backdropNode");node.setAccessible(true);
            RenderNode scene=new RenderNode("cachedNativeScene");
            Canvas gpu=(Canvas)scene.getClass().getMethod("beginRecording",int.class,int.class).invoke(scene,400,500);
            Canvas nativePass=NativeGlassRenderer.beginScene(mask,gpu);
            assertNotSame(gpu,nativePass);player.draw(nativePass);
            assertSame(bar,NativeGlassRenderer.endScene(mask,gpu));scene.endRecording();
            // No scroll, layout, native scene record or player invalidation follows.
            for (int i=0;i<6;i++) {
                timestamp[0]=i<3 ? 0L : 1000L;
                dirty.setBoolean(host,false);snapshot.invoke(host,bar);
                assertTrue("Exposed video must refresh with a zero or stalled positive timestamp",dirty.getBoolean(host));
                GpuTextureShadow.draws=0;footerDraws[0]=0;record.invoke(host,bar);
                assertEquals("The fullscreen lens must not resurrect a footer omitted by native drawChild",0,footerDraws[0]);
                assertEquals("Replay the current GPU layer instead of only the old scene",1,GpuTextureShadow.draws);
                assertTrue(((RenderNode)node.get(host)).hasDisplayList());
            }
            scene.discardDisplayList();
        } finally {
            if (bar!=null) NativeGlassRenderer.release(bar);pixels.release();
            Settings.GLASS_VIDEO_LAYOUT.resetToDefault();Settings.GLASS_BACKGROUND_MODE.resetToDefault();
            Settings.BOTTOM_BAR_STYLE.resetToDefault();NativeGlassBar.resetForTests();
            org.robolectric.shadows.ShadowChoreographer.setPaused(framePaused);
        }
    }

    @Test @Config(sdk={35,37})
    public void fullscreenPlayerPixelsStayAlignedBehindTheBarWithoutNativeFooterReplay() {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get();FrameLayout root=new FrameLayout(activity);
            SurfaceView player=new SurfaceView(activity);View bar=new View(activity);
            root.addView(player,new FrameLayout.LayoutParams(400,500));
            root.addView(bar,new FrameLayout.LayoutParams(400,88));
            root.layout(0,0,400,500);player.layout(0,0,400,500);bar.layout(0,412,400,500);
            Bitmap frame=Bitmap.createBitmap(400,88,Bitmap.Config.ARGB_8888);
            for (int x=0;x<400;x++) for (int y=0;y<88;y++) frame.setPixel(x,y,(x+y)%2==0?Color.BLUE:Color.GREEN);
            Bitmap output=Bitmap.createBitmap(400,88,Bitmap.Config.ARGB_8888);
            new app.morphe.extension.tiktok.glass.NativePlayerBackdrop().draw(bar,player,new Canvas(output),frame,new Rect(0,412,400,500));
            for (int x=0;x<400;x++) for (int y=0;y<88;y++)
                assertEquals("Displayed pixel "+x+","+y,frame.getPixel(x,y),output.getPixel(x,y));
            frame.recycle();output.recycle();
        }
    }

    /** Drive a display pulse explicitly while ShadowChoreographer is paused. */
    private static void runGlassCaptureFrame(Object host) throws Exception {
        var task=host.getClass().getDeclaredField("captureFrame");task.setAccessible(true);
        Runnable frame=(Runnable)task.get(host);
        var view=host.getClass().getDeclaredField("compose");view.setAccessible(true);
        ((View)view.get(host)).removeCallbacks(frame);
        var handler=host.getClass().getDeclaredField("handler");handler.setAccessible(true);
        ((android.os.Handler)handler.get(host)).removeCallbacks(frame);
        frame.run();
    }
}
