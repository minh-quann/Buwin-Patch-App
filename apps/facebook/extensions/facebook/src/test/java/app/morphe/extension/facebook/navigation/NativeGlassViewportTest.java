package app.morphe.extension.facebook.navigation;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.SurfaceView;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {35, 37}, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeGlassViewportTest {
    @Test public void reelsPageExtendsThroughNativeFooterReserveAndRestoresItsInsets() {
        for (int mode = 0; mode < 3; mode++) {
            try (var activity = Robolectric.buildActivity(Activity.class).setup().visible()) {
                FrameLayout root = new FrameLayout(activity.get());
                androidx.viewpager.widget.ViewPager pager = new androidx.viewpager.widget.ViewPager(activity.get());
                FrameLayout page = new FrameLayout(activity.get());
                FrameLayout content = new FrameLayout(activity.get());
                FrameLayout videoItem = new FrameLayout(activity.get());
                videoItem.addView(new SurfaceView(activity.get()), new FrameLayout.LayoutParams(-1, -1));
                FrameLayout overlay = new FrameLayout(activity.get());
                overlay.addView(new View(activity.get()), new FrameLayout.LayoutParams(60, 350, Gravity.RIGHT));
                videoItem.addView(overlay, new FrameLayout.LayoutParams(-1, 400, Gravity.BOTTOM));
                content.addView(videoItem, new FrameLayout.LayoutParams(-1, -1));
                FrameLayout.LayoutParams inset = new FrameLayout.LayoutParams(-1, mode == 2 ? 920 : -1);
                if (mode == 0) inset.bottomMargin = 80;
                if (mode == 1) page.setPadding(0, 0, 0, 80);
                page.addView(content, inset);
                pager.addView(page, new FrameLayout.LayoutParams(-1, -1));
                root.addView(pager, new FrameLayout.LayoutParams(-1, -1));
                View bar = new View(activity.get());
                root.addView(bar, new FrameLayout.LayoutParams(-1, 80, Gravity.BOTTOM));
                activity.get().setContentView(root);
                int width = View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY);
                int height = View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY);
                root.measure(width, height); root.layout(0, 0, 600, 1000);
                assertEquals(920, content.getHeight());
                NativeGlassViewport state = new NativeGlassViewport();
                state.update(bar);
                root.measure(width, height); root.layout(0, 0, 600, 1000);
                state.update(bar);
                assertEquals(0, inset.bottomMargin);
                assertEquals(0, page.getPaddingBottom());
                assertEquals(1000, content.getHeight());
                // Facebook can reapply its native reserve when changing tabs.
                if (mode == 0) inset.bottomMargin = 80;
                if (mode == 1) page.setPadding(0, 0, 0, 80);
                if (mode == 2) inset.height = 920;
                state.update(bar);
                assertEquals(0, inset.bottomMargin);
                assertEquals(0, page.getPaddingBottom());
                state.restore();
                assertEquals(mode == 0 ? 80 : 0, inset.bottomMargin);
                assertEquals(mode == 1 ? 80 : 0, page.getPaddingBottom());
                assertEquals(mode == 2 ? 920 : -1, inset.height);
            }
        }
    }
    @Test public void reelsCaptionAndActionsClearGlassWithoutMovingVideoOrAccumulatingOffsets() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup().visible()) {
            FrameLayout root = new FrameLayout(activity.get());
            androidx.viewpager.widget.ViewPager pager = new androidx.viewpager.widget.ViewPager(activity.get());
            FrameLayout item = new FrameLayout(activity.get());
            FrameLayout video = new FrameLayout(activity.get());
            video.addView(new SurfaceView(activity.get()), new FrameLayout.LayoutParams(-1, -1));
            item.addView(video, new FrameLayout.LayoutParams(-1, -1));
            FrameLayout overlay = new FrameLayout(activity.get());
            overlay.addView(new View(activity.get()), new FrameLayout.LayoutParams(60, 350, Gravity.RIGHT));
            FrameLayout.LayoutParams lower = new FrameLayout.LayoutParams(-1, 400, Gravity.BOTTOM);
            item.addView(overlay, lower);
            pager.addView(item, new FrameLayout.LayoutParams(-1, -1));
            View bar = new View(activity.get());
            root.addView(pager, new FrameLayout.LayoutParams(-1, -1));
            root.addView(bar, new FrameLayout.LayoutParams(-1, 80, Gravity.BOTTOM));
            activity.get().setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 600, 1000);
            NativeGlassViewport state = new NativeGlassViewport();
            for (int i = 0; i < 10; i++) state.update(bar);
            int[] location = new int[2]; overlay.getLocationOnScreen(location);
            int[] barLocation = new int[2]; bar.getLocationOnScreen(barLocation);
            assertTrue(location[1] + overlay.getHeight() <= barLocation[1] - 8);
            float translation = overlay.getTranslationY();
            assertTrue(translation < 0);
            assertEquals(0f, video.getTranslationY(), 0f);
            assertEquals(1000, video.getHeight());
            state.update(bar);
            assertEquals(translation, overlay.getTranslationY(), 0f);
            item.setVisibility(View.GONE);
            state.update(bar);
            assertEquals(0f, overlay.getTranslationY(), 0f);
            item.setVisibility(View.VISIBLE);
            state.update(bar);
            assertTrue(overlay.getTranslationY() < 0);
            state.restore();
            assertEquals(0f, overlay.getTranslationY(), 0f);
        }
    }
    @Test public void pageFillsBehindPillAndLastItemReserveMovesToScrollingContentWithoutAccumulation() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup().visible()) {
            FrameLayout root = new FrameLayout(activity.get());
            androidx.viewpager.widget.ViewPager pager = new androidx.viewpager.widget.ViewPager(activity.get());
            ScrollView list = new ScrollView(activity.get());
            list.setPadding(2, 3, 4, 5);
            list.setClipToPadding(true);
            pager.setPadding(0, 11, 0, 56);
            pager.addView(list, new FrameLayout.LayoutParams(-1, -1));
            View bar = new View(activity.get());
            root.addView(pager, new FrameLayout.LayoutParams(-1, -1));
            root.addView(bar, new FrameLayout.LayoutParams(-1, 80, Gravity.BOTTOM));
            activity.get().setContentView(root);
            root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 600, 1000);
            NativeGlassViewport state = new NativeGlassViewport();
            for (int i = 0; i < 10; i++) state.update(bar);
            assertEquals(0, pager.getPaddingBottom());
            assertEquals(11, pager.getPaddingTop());
            assertEquals(85, list.getPaddingBottom());
            assertFalse(list.getClipToPadding());
            state.restore();
            assertEquals(56, pager.getPaddingBottom());
            assertEquals(5, list.getPaddingBottom());
            assertTrue(list.getClipToPadding());
        }
    }
}
