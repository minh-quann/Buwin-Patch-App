package app.morphe.extension.facebook.navigation;

import android.app.Activity;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import app.morphe.extension.facebook.settings.Settings;
import app.morphe.extension.shared.SettingsContextRule;
import app.morphe.extension.shared.settings.PauseForTests;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {30, 35, 37}, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeGlassBarTest {
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    static class NativeBar extends FrameLayout {
        final Paint selection = new Paint();
        final Path path = new Path();
        final Drawable icon = new ColorDrawable(0xFF1877F2);
        NativeBar(Activity activity) { super(activity); selection.setColor(0xCC1877F2); }
    }
    @After public void restore() {
        Settings.LIQUID_GLASS.resetToDefault();
        Settings.TRANSLUCENT_BARS.resetToDefault();
        Settings.BOTTOM_TAB_BAR.resetToDefault();
        Settings.TOP_TAB_BAR.resetToDefault();
        PauseForTests.resume();
    }
    @Test public void suppressesOnlyContainerChromeAndRestoresItExactly() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            NativeBar bar = new NativeBar(activity.get());
            Drawable fill = new ColorDrawable(0xFF242526);
            Drawable foreground = new ColorDrawable(0x11000000);
            bar.setBackground(fill);
            bar.setForeground(foreground);
            bar.setClipChildren(true);
            bar.setClipToPadding(true);
            ImageView child = new ImageView(activity.get());
            child.setImageDrawable(bar.icon);
            bar.addView(child);
            NativeGlassBar.SurfaceState state = new NativeGlassBar.SurfaceState(bar, true);
            state.apply();
            state.apply();
            assertNull(bar.getBackground());
            assertNull(bar.getForeground());
            assertEquals(0, bar.selection.getAlpha());
            assertNotNull(bar.path);
            assertSame(bar.icon, child.getDrawable());
            assertEquals(255, bar.icon.getAlpha());
            assertFalse(bar.getClipChildren());
            state.restore();
            assertSame(fill, bar.getBackground());
            assertSame(foreground, bar.getForeground());
            assertEquals(0xCC, bar.selection.getAlpha());
            assertTrue(bar.getClipChildren());
            assertTrue(bar.getClipToPadding());
        }
    }
    @Test public void nativeThemeUpdatesBecomeTheRestoredState() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            NativeBar bar = new NativeBar(activity.get());
            bar.setBackgroundColor(0xFFFFFFFF);
            NativeGlassBar.SurfaceState state = new NativeGlassBar.SurfaceState(bar, true);
            state.apply();
            Drawable newFill = new ColorDrawable(0xFF18191A);
            bar.setBackground(newFill);
            bar.selection.setColor(0x88123456);
            state.apply();
            state.restore();
            assertSame(newFill, bar.getBackground());
            assertEquals(0x88123456, bar.selection.getColor());
        }
    }
    @Test public void ancestorPaintAndDrawableFieldsAreNeverSuppressed() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            NativeBar parent = new NativeBar(activity.get());
            NativeGlassBar.SurfaceState state = new NativeGlassBar.SurfaceState(parent, false);
            state.apply();
            assertEquals(0xCC, parent.selection.getAlpha());
            assertNotNull(parent.icon);
            state.restore();
        }
    }
    @Test public void disabledGlassKeepsNativeMeasureSpecAndBarsOff() {
        Settings.LIQUID_GLASS.save(false);
        Settings.TRANSLUCENT_BARS.save(false);
        View view = new View(RuntimeEnvironment.getApplication());
        int spec = View.MeasureSpec.makeMeasureSpec(123, View.MeasureSpec.EXACTLY);
        assertEquals(spec, NativeGlassBar.heightSpec(view, spec));
        assertFalse(TranslucentBars.on());
    }
    @Test public void supportedGlassReservesCapsuleHeightAndHonorsPause() {
        Settings.LIQUID_GLASS.save(true);
        Settings.TRANSLUCENT_BARS.save(false);
        boolean supported = android.os.Build.VERSION.SDK_INT >= 31;
        assertEquals(supported, NativeGlassBar.isGlass());
        assertEquals(supported, TranslucentBars.on());
        View view = new View(RuntimeEnvironment.getApplication());
        int spec = View.MeasureSpec.makeMeasureSpec(48, View.MeasureSpec.EXACTLY);
        int expected = supported ? Math.round(80 * view.getResources().getDisplayMetrics().density) : 48;
        assertEquals(expected, View.MeasureSpec.getSize(NativeGlassBar.heightSpec(view, spec)));
        PauseForTests.pause(app.morphe.extension.shared.settings.HushfacebookPause.Reason.SWITCH);
        assertFalse(NativeGlassBar.isGlass());
        assertFalse(TranslucentBars.on());
    }
    @Test public void supportedGlassTakesPriorityOverTheTopTabOverride() {
        Settings.LIQUID_GLASS.save(true);
        Settings.BOTTOM_TAB_BAR.save(false);
        Settings.TOP_TAB_BAR.save(true);
        int expected = android.os.Build.VERSION.SDK_INT >= 31
                ? com.facebook.common.util.TriState.YES.ordinal()
                : com.facebook.common.util.TriState.NO.ordinal();
        assertEquals(expected, BottomTabBar.override(com.facebook.common.util.TriState.UNSET.ordinal()));
    }
    static class FacebookLayout extends FrameLayout {
        Drawable nativeForeground;
        FacebookLayout(Activity activity) { super(activity); }
        @Override public void setForeground(Drawable drawable) { nativeForeground = drawable; }
    }
    static class FacebookTab extends View {
        final Drawable glyph = new ColorDrawable(0xFF123456);
        FacebookTab(Activity activity) { super(activity); glyph.setCallback(this); }
    }
    @Test public void privateFacebookForegroundIsSuppressedAndRestoredWithoutDeletingIt() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            FacebookLayout layout = new FacebookLayout(activity.get());
            Drawable fill = new ColorDrawable(0xFFEEEEEE);
            layout.setForeground(fill);
            assertNull(layout.getForeground());
            NativeGlassBar.SurfaceState state = new NativeGlassBar.SurfaceState(layout, false);
            state.apply();
            assertSame(fill, layout.nativeForeground);
            assertEquals(0, fill.getAlpha());
            state.restore();
            assertSame(fill, layout.nativeForeground);
            assertEquals(255, fill.getAlpha());
        }
    }
    @Test public void facebookCustomTabArtworkIsCapturedWithoutImageViewAndWithNativeAlphaZero() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            FacebookTab tab = new FacebookTab(activity.get());
            tab.setBackgroundColor(0xFFE4E6EB);
            tab.setAlpha(0f);
            Drawable glyph = NativeTabArtwork.drawable(tab);
            assertSame(tab.glyph, glyph);
            glyph.setBounds(10, 20, 40, 50);
            android.graphics.Bitmap bitmap = NativeTabArtwork.snapshot(glyph, 26);
            assertEquals(0xFF123456, bitmap.getPixel(13, 13));
            assertEquals(new android.graphics.Rect(10, 20, 40, 50), glyph.getBounds());
            assertEquals(0f, tab.getAlpha(), 0f);
        }
    }
}
