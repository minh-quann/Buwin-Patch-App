package app.hushgram.extension.instagram.navigation;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import app.hushgram.extension.instagram.glass.NativeGlassRenderer;
import app.hushgram.extension.instagram.settings.Settings;
import app.hushgram.extension.shared.SettingsContextRule;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeGlassHostTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    ActivityController<Activity> activity;
    FrameLayout root;
    LinearLayout bar;
    final View[] tabs = new View[3];
    ColorDrawable background;
    @Before public void setup() {
        Settings.GLASS_TAB_BAR.save(true);
        Settings.GLASS_TAB_BAR_LIQUID.save(true);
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
        Settings.GLASS_TAB_BAR_LIQUID.resetToDefault();
        Settings.GLASS_FEED_SCROLL.resetToDefault();
    }
    @Test public void releaseRestoresNativeTabsWithoutChangingInstagramLayout() {
        mount();
        assertSame(background, bar.getBackground());
        assertEquals(48, bar.getLayoutParams().height);
        NativeGlassRenderer.release(bar);
        assertFalse(NativeGlassRenderer.active(bar));
        for (View tab : tabs) assertEquals(1f, tab.getAlpha(), 0f);
    }
    @Test public void shrinkAndRestoreKeepEveryTabAndOriginalClickListener() throws Exception {
        mount();
        assertTrue(NativeGlassRenderer.shrink(bar, true, true));
        Class<?> bridge = Class.forName("app.hushgram.extension.instagram.glass.NativeLiquidTabs");
        var hosts = bridge.getDeclaredField("hosts"); hosts.setAccessible(true);
        Object host = ((java.util.Map<?, ?>) hosts.get(null)).get(bar);
        var progress = host.getClass().getDeclaredMethod("getCompactProgress"); progress.setAccessible(true);
        assertEquals(1f, ((Number)progress.invoke(host)).floatValue(), 0f);
        java.util.concurrent.atomic.AtomicInteger clicks = new java.util.concurrent.atomic.AtomicInteger();
        tabs[1].setOnClickListener(v -> clicks.incrementAndGet());
        var select = host.getClass().getDeclaredMethod("selectTab", int.class); select.setAccessible(true);
        select.invoke(host, 1);
        assertEquals(1, clicks.get());
        assertTrue(NativeGlassRenderer.shrink(bar, false, true));
        assertEquals(0f, ((Number)progress.invoke(host)).floatValue(), 0f);
        assertEquals(3, bar.getChildCount());
    }
    @Test public void detachRestoresIconsAndRemovesHost() {
        mount(); root.removeView(bar);
        assertFalse(NativeGlassRenderer.active(bar));
        for (View tab : tabs) assertEquals(1f, tab.getAlpha(), 0f);
    }
    @Test public void disabledSettingReleasesOverlayOnNextFrame() {
        mount(); Settings.GLASS_TAB_BAR_LIQUID.save(false);
        root.getViewTreeObserver().dispatchOnPreDraw();
        assertFalse(NativeGlassRenderer.active(bar));
        for (View tab : tabs) assertEquals(1f, tab.getAlpha(), 0f);
    }
    @Test @Config(sdk = 30) public void olderAndroidKeepsNativeTabsAvailable() {
        NativeGlassRenderer.attach(bar);
        assertFalse(NativeGlassRenderer.active(bar));
        assertFalse(NativeGlassRenderer.shrink(bar, true, true));
        for (View tab : tabs) assertEquals(1f, tab.getAlpha(), 0f);
    }
    @Test public void hiddenTabRebuildDoesNotAddNativeChildren() {
        mount(); tabs[1].setVisibility(View.GONE); NativeGlassRenderer.attach(bar);
        assertEquals(3, bar.getChildCount());
        assertEquals(1f, tabs[1].getAlpha(), 0f);
        assertEquals(0f, tabs[0].getAlpha(), 0f);
    }
}
