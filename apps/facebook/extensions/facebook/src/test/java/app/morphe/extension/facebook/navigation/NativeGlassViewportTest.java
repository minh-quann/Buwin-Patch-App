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
    private static final class ReelsFixture implements AutoCloseable {
        final org.robolectric.android.controller.ActivityController<Activity> activity=Robolectric.buildActivity(Activity.class).setup().visible();
        final FrameLayout root=new FrameLayout(activity.get());
        android.view.WindowInsets reportedInsets;
        final androidx.viewpager.widget.ViewPager pager=new androidx.viewpager.widget.ViewPager(activity.get()) {
            @Override public android.view.WindowInsets getRootWindowInsets() {
                return reportedInsets == null ? super.getRootWindowInsets() : reportedInsets;
            }
        };
        final FrameLayout tab=new FrameLayout(activity.get());
        final androidx.recyclerview.widget.RecyclerView list=new androidx.recyclerview.widget.RecyclerView(activity.get(),true);
        final FrameLayout page=new FrameLayout(activity.get());
        final FrameLayout next=new FrameLayout(activity.get());
        final FrameLayout overlay=new FrameLayout(activity.get());
        final View rail=new View(activity.get());
        final android.view.TextureView player=new android.view.TextureView(activity.get());
        final FrameLayout pause=new FrameLayout(activity.get());
        final android.widget.SeekBar seek=new android.widget.SeekBar(activity.get());
        final View bar=new View(activity.get());
        final NativeGlassViewport state=new NativeGlassViewport();
        ReelsFixture() {
            root.setBackgroundColor(android.graphics.Color.BLACK);
            pager.setPadding(0,0,0,56);
            page.setBackgroundColor(android.graphics.Color.RED);next.setBackgroundColor(android.graphics.Color.BLUE);
            page.addView(player,new FrameLayout.LayoutParams(-1,-1));
            overlay.addView(rail,new FrameLayout.LayoutParams(60,350,Gravity.RIGHT));
            page.addView(overlay,new FrameLayout.LayoutParams(-1,400,Gravity.BOTTOM));
            list.addView(page,new FrameLayout.LayoutParams(-1,944));
            var following=new FrameLayout.LayoutParams(-1,944);following.topMargin=944;
            list.addView(next,following);
            tab.addView(list,new FrameLayout.LayoutParams(-1,-1));
            pause.addView(seek,new FrameLayout.LayoutParams(-1,40,Gravity.BOTTOM));
            pause.setVisibility(View.GONE);tab.addView(pause,new FrameLayout.LayoutParams(-1,400,Gravity.BOTTOM));
            pager.addView(tab,new FrameLayout.LayoutParams(-1,-1));
            var frame=new FrameLayout.LayoutParams(-1,1000);frame.topMargin=24;root.addView(pager,frame);
            root.addView(bar,new FrameLayout.LayoutParams(-1,80,Gravity.BOTTOM));
            activity.get().setContentView(root);layout();
        }
        void layout(){
            View decor=activity.get().getWindow().getDecorView();
            decor.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1024,View.MeasureSpec.EXACTLY));
            decor.layout(0,0,600,1024);
            root.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1024,View.MeasureSpec.EXACTLY));root.layout(0,0,600,1024);
        }
        public void close(){state.restore();activity.close();}
    }
    @Test public void reelsKeepsNativeStrideAndClipsThePreloadedPageUnderFloatingTabs() {
        try(var f=new ReelsFixture()) {
            assertSame(f.list,NativeReelsViewport.findList(f.pager));
            for(int i=0;i<5;i++){f.state.update(f.bar);f.layout();}
            assertEquals("native page reserve must not be cleared for Reels",56,f.pager.getPaddingBottom());
            assertEquals("not a feed list: no synthetic glass padding",0,f.list.getPaddingBottom());
            assertEquals(944,f.page.getHeight());assertEquals(944,f.next.getTop());
            int[] pagerAt=new int[2];f.pager.getLocationOnScreen(pagerAt);
            assertTrue(pagerAt[1]>0);
            assertEquals(new android.graphics.Rect(0,-pagerAt[1],600,944),f.list.getClipBounds());
            var bitmap=android.graphics.Bitmap.createBitmap(600,1024,android.graphics.Bitmap.Config.ARGB_8888);
            f.root.draw(new android.graphics.Canvas(bitmap));
            assertEquals("footer must not paint the next reel blue",android.graphics.Color.BLACK,bitmap.getPixel(10,990));
        }
    }
    @Test public void reelsPausePanelAndCaptionMoveAsGroupsWithoutChangingVideoOrPageStride() {
        try(var f=new ReelsFixture()) {
            f.state.update(f.bar);float scale=f.player.getScaleY();float videoY=f.player.getTranslationY();
            float caption=f.overlay.getTranslationY();assertTrue(caption<0);
            assertEquals("do not translate individual rail buttons",0f,f.rail.getTranslationY(),0f);
            f.pause.setVisibility(View.VISIBLE);f.layout();
            for(int i=0;i<10;i++)f.state.update(f.bar);
            int[] at=new int[2];f.seek.getLocationOnScreen(at);
            int[] barAt=new int[2];f.bar.getLocationOnScreen(barAt);
            assertTrue("pause seek must clear the glass",at[1]+f.seek.getHeight()<=barAt[1]-8);
            assertEquals(scale,f.player.getScaleY(),0.001f);assertEquals(videoY,f.player.getTranslationY(),1f);
            assertEquals(944,f.page.getHeight());
            f.pause.setVisibility(View.GONE);f.state.update(f.bar);
            assertEquals("hidden pause panel releases its offset",0f,f.pause.getTranslationY(),0f);
            assertEquals(caption,f.overlay.getTranslationY(),0.001f);
        }
    }
    @Test public void edgeToEdgeReelsUsesStatusInsetsWhenPagerStartsAtZero() {
        try(var f=new ReelsFixture()) {
            f.reportedInsets=new android.view.WindowInsets.Builder()
                .setInsetsIgnoringVisibility(android.view.WindowInsets.Type.statusBars(),android.graphics.Insets.of(0,24,0,0)).build();
            ((FrameLayout.LayoutParams)f.pager.getLayoutParams()).topMargin=0;
            ((FrameLayout.LayoutParams)f.player.getLayoutParams()).topMargin=24;
            f.layout();
            int[] rootAt=new int[2];f.root.getLocationOnScreen(rootAt);
            f.root.setTranslationY(-rootAt[1]); // Remove the test Activity theme's own top inset.
            int[] before=new int[2];f.player.getLocationOnScreen(before);assertEquals(24,before[1]);
            assertEquals(24,NativeReelsViewport.statusInset(f.pager,0));
            f.state.update(f.bar);float scale=f.player.getScaleY();assertTrue(scale>1f);
            int[] after=new int[2];f.player.getLocationOnScreen(after);
            assertEquals("decoder must reach screen top",0,after[1]);
            for(int i=0;i<10;i++)f.state.update(f.bar);
            assertEquals(scale,f.player.getScaleY(),0.001f);
            assertEquals("page stride stays native",944,f.page.getHeight());
            f.state.restore();assertEquals(1f,f.player.getScaleY(),0f);
            assertEquals(0f,f.player.getTranslationY(),0f);
        }
    }

    @Test public void reelsTopFillIsVideoOnlyAndRestoresOnLeavingTheReelsTab() {
        try(var f=new ReelsFixture()) {
            f.state.update(f.bar);float scale=f.player.getScaleY();
            assertTrue("video reaches into status inset",scale>1f);
            for(int i=0;i<10;i++)f.state.update(f.bar);
            assertEquals("no accumulated crop/scale",scale,f.player.getScaleY(),0.001f);
            assertEquals(0f,f.page.getTranslationY(),0f);assertEquals(0f,f.list.getTranslationY(),0f);
            f.tab.setVisibility(View.GONE);f.state.update(f.bar);
            assertEquals(1f,f.player.getScaleX(),0f);assertEquals(1f,f.player.getScaleY(),0f);
            assertEquals(0f,f.player.getTranslationY(),0f);assertNull(f.list.getClipBounds());
            assertTrue(f.list.getClipChildren());assertTrue(f.list.getClipToPadding());
        }
        assertEquals(1f,NativeReelsViewport.topFillFactor(1000,600,24,24),0f);
        assertEquals(1f,NativeReelsViewport.topFillFactor(600,1000,300,24),0f);
        assertEquals(1.024f,NativeReelsViewport.topFillFactor(600,1000,24,24),0.0001f);
    }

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
