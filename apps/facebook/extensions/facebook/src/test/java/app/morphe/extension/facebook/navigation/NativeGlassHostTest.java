package app.morphe.extension.facebook.navigation;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import app.morphe.extension.facebook.glass.NativeGlassRenderer;
import app.morphe.extension.facebook.settings.Settings;
import app.morphe.extension.shared.SettingsContextRule;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {35, 37}, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeGlassHostTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    ActivityController<Activity> activity;
    FrameLayout root;
    LinearLayout bar;
    final View[] tabs = new View[3];
    ColorDrawable background;
    @Before public void setup() {
        Settings.LIQUID_GLASS.save(true);
        activity = Robolectric.buildActivity(Activity.class).setup().visible();
        root = new FrameLayout(activity.get());
        bar = new LinearLayout(activity.get());
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setClipChildren(true);
        bar.setClipToPadding(true);
        background = new ColorDrawable(0xFF18191A);
        bar.setBackground(background);
        for (int i = 0; i < tabs.length; i++) {
            ImageView tab = new ImageView(activity.get());
            tab.setImageDrawable(new ColorDrawable(0xFF1877F2));
            tab.setContentDescription("Tab " + i);
            bar.addView(tab, new LinearLayout.LayoutParams(0, 48, 1f));
            tabs[i] = tab;
        }
        root.addView(bar, new FrameLayout.LayoutParams(-1, 48, Gravity.BOTTOM));
        activity.get().setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 600, 1000);
    }
    void mount() {
        NativeGlassRenderer.attach(bar);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals("decoration never enters the native tab list", 3, bar.getChildCount());
        assertEquals("native artwork is mirrored", 0f, tabs[0].getAlpha(), 0f);
    }
    @After public void close() {
        if (bar != null) NativeGlassRenderer.release(bar);
        if (activity != null) activity.close();
        Settings.LIQUID_GLASS.resetToDefault();
        Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.resetToDefault();
    }
    @Test public void releasingHostRestoresTabsChromeAndHeight() {
        mount();
        assertNull(bar.getBackground());
        for (View tab : tabs) assertEquals(0f, tab.getAlpha(), 0f);
        assertTrue(bar.getLayoutParams().height >= 80);
        NativeGlassRenderer.release(bar);
        assertEquals(3, bar.getChildCount());
        assertSame(background, bar.getBackground());
        assertTrue(bar.getClipChildren());
        assertTrue(bar.getClipToPadding());
        assertEquals(48, bar.getLayoutParams().height);
        for (View tab : tabs) assertEquals(1f, tab.getAlpha(), 0f);
    }
    @Test public void footerAddedAfterMountLosesItsFillIncludingDecorativeChildrenAndRestoresOnRelease() {
        root.removeView(bar);
        FrameLayout footer = new FrameLayout(activity.get());
        ColorDrawable footerFill = new ColorDrawable(0xFFD0D2D5);
        footer.setBackground(footerFill);
        footer.addView(bar, new FrameLayout.LayoutParams(-1, 80));
        root.addView(footer, new FrameLayout.LayoutParams(-1, 80, Gravity.BOTTOM));
        // The native holder has not been measured when the glass initially mounts.
        mount();
        FrameLayout decoration = new FrameLayout(activity.get());
        View paintedChild = new View(activity.get());
        paintedChild.setBackgroundColor(0xFFCCCCCC);
        decoration.addView(paintedChild, new FrameLayout.LayoutParams(-1, -1));
        footer.addView(decoration, new FrameLayout.LayoutParams(-1, 56));
        root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 600, 1000);
        root.getViewTreeObserver().dispatchOnPreDraw();
        assertNull(footer.getBackground());
        assertEquals(0f, decoration.getAlpha(), 0f);
        assertEquals(1f, bar.getAlpha(), 0f);
        NativeGlassRenderer.release(bar);
        assertSame(footerFill, footer.getBackground());
        assertEquals(1f, decoration.getAlpha(), 0f);
    }
    @Test public void compactScrollReversesSmoothlyAndKeepsEveryNativeTab() throws Exception {
        Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.save(true);
        mount();
        Class<?> bridge = Class.forName("app.morphe.extension.facebook.glass.NativeLiquidTabs");
        var hostsField = bridge.getDeclaredField("hosts");
        hostsField.setAccessible(true);
        Object host = ((java.util.Map<?, ?>) hostsField.get(null)).get(bar);
        var animationField = host.getClass().getDeclaredField("compactAnimator");
        animationField.setAccessible(true);
        var progress = host.getClass().getDeclaredMethod("getCompactProgress");
        progress.setAccessible(true);
        NativeGlassRenderer.scrollAway(100);
        ((android.animation.ValueAnimator) animationField.get(host)).end();
        assertEquals(1f, ((Number) progress.invoke(host)).floatValue(), 0f);
        assertEquals(3, bar.getChildCount());
        NativeGlassRenderer.scrollAway(60);
        ((android.animation.ValueAnimator) animationField.get(host)).end();
        assertEquals(0f, ((Number) progress.invoke(host)).floatValue(), 0f);
        NativeGlassRenderer.scrollAway(100);
        ((android.animation.ValueAnimator) animationField.get(host)).end();
        NativeGlassRenderer.scrollAway(0);
        ((android.animation.ValueAnimator) animationField.get(host)).end();
        assertEquals(0f, ((Number) progress.invoke(host)).floatValue(), 0f);
    }
    @Test public void nativeDetachDisposesHostWithoutLeavingMirrorOrHiddenIcons() {
        mount();
        root.removeView(bar);
        assertEquals(3, bar.getChildCount());
        assertSame(background, bar.getBackground());
        for (View tab : tabs) assertEquals(1f, tab.getAlpha(), 0f);
    }
    @Test public void hiddenTabsRebuildHostWithoutDuplicateComposeChildren() {
        mount();
        tabs[1].setVisibility(View.GONE);
        NativeGlassRenderer.attach(bar);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(3, bar.getChildCount());
        assertEquals(0f, tabs[0].getAlpha(), 0f);
        assertEquals(1f, tabs[1].getAlpha(), 0f);
        assertEquals(0f, tabs[2].getAlpha(), 0f);
        NativeGlassRenderer.release(bar);
        assertEquals(3, bar.getChildCount());
    }
    @Test public void queuedAttachCannotMountAfterSettingIsDisabled() {
        bar.layout(0, 0, 0, 0);
        NativeGlassRenderer.attach(bar);
        Settings.LIQUID_GLASS.save(false);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
        assertEquals(3, bar.getChildCount());
        assertSame(background, bar.getBackground());
    }
    @Test public void laidOutRowMountsBeforeTheFirstFrameCanDrawNativeChrome() {
        NativeGlassRenderer.attach(bar);
        assertEquals("no posted-frame gap", 0f, tabs[0].getAlpha(), 0f);
        assertNull(bar.getBackground());
    }
    @Test public void tabAddedAfterInitialScanDoesNotWaitForRetryTimer() {
        root.removeView(bar);
        var scanner = new TranslucentBars.Bars(root, "unused.TopBar", bar.getClass().getName());
        try {
            scanner.update();
            root.addView(bar, new FrameLayout.LayoutParams(-1, 48, Gravity.BOTTOM));
            bar.layout(0, 952, 600, 1000);
            // No clock advancement: the tab must be discovered before drawing.
            scanner.update();
            assertEquals(0f, tabs[0].getAlpha(), 0f);
            assertNull(bar.getBackground());
        } finally {
            scanner.stop();
        }
    }
    @Test public void nativeRemeasureCannotShrinkTheAlreadyLaidOutGlassForOneFrame() throws Exception {
        mount();
        int floatingHeight=bar.getLayoutParams().height;
        var field=Class.forName("app.morphe.extension.facebook.glass.NativeLiquidTabs").getDeclaredField("hosts");field.setAccessible(true);
        Object host=((java.util.Map<?,?>)field.get(null)).get(bar);
        var overlayField=host.getClass().getDeclaredField("compose");overlayField.setAccessible(true);
        View overlay=(View)overlayField.get(host);
        for(int nativeHeight:new int[]{56,48,56}) {
            var params=bar.getLayoutParams();params.height=nativeHeight;bar.setLayoutParams(params);
            bar.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(nativeHeight,View.MeasureSpec.EXACTLY));
            bar.layout(0,1000-nativeHeight,600,1000);
            // The next traversal has not happened. The current frame must already
            // have 80dp available, not native 56dp minus the 24dp floating margins.
            NativeGlassRenderer.layout(bar);
            assertEquals("LayoutParams alone do not repair this frame",floatingHeight,bar.getHeight());
            assertEquals(floatingHeight,bar.getMeasuredHeight());
            assertEquals(floatingHeight,overlay.getMeasuredHeight());
            assertEquals(floatingHeight,overlay.getHeight());
            assertEquals("bottom anchor must stay put",1000,bar.getBottom());
        }
    }
    @Test public void tabSwitchCannotReplaceFloatingHeightWithNativeHeight() {
        mount();
        int floatingHeight = bar.getLayoutParams().height;
        // Facebook resets the row's LayoutParams on tab changes, not just mount.
        for (int nativeHeight : new int[] {56, 48, 56}) {
            var params = bar.getLayoutParams();
            params.height = nativeHeight;
            bar.setLayoutParams(params);
            NativeGlassRenderer.layout(bar);
            assertEquals(floatingHeight, bar.getLayoutParams().height);
            root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 600, 1000);
            NativeGlassRenderer.layout(bar);
            assertEquals(floatingHeight, bar.getHeight());
        }
        NativeGlassRenderer.release(bar);
        assertEquals(48, bar.getLayoutParams().height);
    }
}
