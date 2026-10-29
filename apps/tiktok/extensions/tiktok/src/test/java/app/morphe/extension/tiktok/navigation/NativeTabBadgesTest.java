package app.morphe.extension.tiktok.navigation;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import android.view.View;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 37, manifest = Config.NONE)
public class NativeTabBadgesTest {
    public static class Tab extends FrameLayout {
        TextView count;
        View dot;
        public Tab(Context c) { super(c); }
        public View getCountDotView() { return count; }
        public View getRedDotVIew() { return dot; }
    }
    private static class Fixture {
        Context context = ApplicationProvider.getApplicationContext();
        Tab tab = new Tab(context);
        ImageView icon = new ImageView(context);
        TextView count = new TextView(context);
        View dot = new View(context);
        Fixture() {
            tab.addView(icon); tab.addView(count); tab.addView(dot);
            tab.layout(0, 0, 80, 80); icon.layout(20, 20, 44, 44);
            count.layout(36, 12, 60, 28); dot.layout(40, 16, 48, 24);
            count.setText("12"); count.setBackgroundColor(Color.RED);
            dot.setBackgroundColor(Color.RED); dot.setVisibility(View.GONE);
            tab.count = count; tab.dot = dot; tab.setAlpha(0f);
        }
    }
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void nativeCountDrawsEvenWhenGlassHidesTab() {
        Fixture f = new Fixture(); NativeTabBadges adapter = new NativeTabBadges(f.tab);
        assertTrue(adapter.isBadge(f.count)); assertFalse(adapter.isBadge(f.icon));
        java.util.List<NativeTabBadges.Frame> frames = adapter.frames(f.icon);
        assertEquals(1, frames.size());
        Bitmap bitmap = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap); canvas.translate(20, 20);
        frames.get(0).draw(canvas, 24, 24);
        assertEquals(Color.RED, bitmap.getPixel(37, 13));
        assertEquals(Color.TRANSPARENT, bitmap.getPixel(10, 10));
    }
    @Test public void countChangesAndReadEventsUpdateVisualState() {
        Fixture f = new Fixture(); NativeTabBadges adapter = new NativeTabBadges(f.tab);
        java.util.List<NativeTabBadges.Frame> before = adapter.frames(f.icon);
        assertEquals(before, adapter.frames(f.icon));
        f.count.setText("99+"); assertNotEquals(before, adapter.frames(f.icon));
        f.count.setVisibility(View.GONE); assertTrue(adapter.frames(f.icon).isEmpty());
        f.count.setVisibility(View.VISIBLE); assertEquals(1, adapter.frames(f.icon).size());
    }
    @Test public void dotFollowsNativeVisibilityAndAlpha() {
        Fixture f = new Fixture(); NativeTabBadges adapter = new NativeTabBadges(f.tab);
        f.count.setVisibility(View.GONE); f.dot.setVisibility(View.VISIBLE);
        assertEquals(1, adapter.frames(f.icon).size());
        f.dot.setAlpha(0f); assertTrue(adapter.frames(f.icon).isEmpty());
        f.dot.setAlpha(1f); f.tab.setVisibility(View.INVISIBLE);
        assertTrue(adapter.frames(f.icon).isEmpty());
    }
    @Test public void badgesCreatedAfterMountAreDiscovered() {
        Fixture f = new Fixture(); f.tab.count = null;
        NativeTabBadges adapter = new NativeTabBadges(f.tab);
        assertTrue(adapter.frames(f.icon).isEmpty());
        f.tab.count = f.count; adapter.refresh();
        assertTrue(adapter.isBadge(f.count)); assertEquals(1, adapter.frames(f.icon).size());
    }
    @Test public void hiddenBadgeParentAndUnrelatedViewsStayHidden() {
        Fixture f = new Fixture(); f.tab.removeView(f.count);
        FrameLayout container = new FrameLayout(f.context);
        f.tab.addView(container); container.addView(f.count);
        container.layout(0,0,80,80); f.count.layout(36,12,60,28);
        NativeTabBadges adapter = new NativeTabBadges(f.tab);
        assertEquals(1, adapter.frames(f.icon).size());
        container.setVisibility(View.GONE); assertTrue(adapter.frames(f.icon).isEmpty());
        assertTrue(new NativeTabBadges(new FrameLayout(f.context)).frames(f.icon).isEmpty());
    }
}
