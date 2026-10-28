package app.morphe.extension.facebook.navigation;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.view.Surface;
import android.view.SurfaceView;
import android.view.View;
import android.widget.FrameLayout;
import app.morphe.extension.facebook.glass.NativeGlassBackdrop;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {35, 37}, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeGlassBackdropTest {
    @Test public void compactCapsuleCropsTheSceneWithoutPullingOutsideControlsInside() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            FrameLayout root = new FrameLayout(activity.get());
            View picture = new View(activity.get()) {
                @Override public void draw(Canvas canvas) {
                    canvas.drawColor(Color.GREEN);
                    android.graphics.Paint paint = new android.graphics.Paint();
                    paint.setColor(Color.RED);
                    // A volume control near the right edge of the unscaled scene.
                    canvas.drawRect(940, 900, 980, 990, paint);
                }
            };
            View bar = new View(activity.get());
            root.addView(picture, new FrameLayout.LayoutParams(1000, 1000));
            root.addView(bar, new FrameLayout.LayoutParams(1000, 1000));
            root.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 1000, 1000);
            var bounds = NativeGlassGeometry.bounds(1000, 1000, 1f, 1f);
            assertFalse(bounds.contains(950, 950));
            Rect region = new Rect(); bounds.roundOut(region);
            Bitmap bitmap = Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888);
            NativeGlassBackdrop.draw(root, bar, new Canvas(bitmap), region, null, null, Color.BLACK);
            assertEquals("outside speaker must not be squeezed into the compact glass", Color.GREEN,
                    bitmap.getPixel(bitmap.getWidth() - 1, bitmap.getHeight() / 2));
            assertEquals(45.92f, bounds.height(), 0.001f);
            assertEquals(984f, bounds.bottom, 0f);
        }
    }
    public static class ReadySurface extends Surface {
        ReadySurface(SurfaceTexture texture) { super(texture); }
        @Override public boolean isValid() { return true; }
    }
    public static class DecoderVideoSurface extends SurfaceView {
        Surface decoder;
        DecoderVideoSurface(Activity activity) { super(activity); }
        // Facebook exposes the separate producer through this inherited public API.
        public Surface getSurface() { return decoder; }
    }

    @Test public void copiesFacebookDecoderInsteadOfTheEmptyDisplayHolder() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            DecoderVideoSurface video = new DecoderVideoSurface(activity.get());
            SurfaceTexture texture = new SurfaceTexture(0);
            Surface producer = new ReadySurface(texture);
            try {
                video.decoder = producer;
                assertTrue(producer.isValid());
                assertNotSame(video.getHolder().getSurface(), producer);
                assertSame("use the surface with decoded video, not the holder's blank BLAST layer",
                        producer, NativeVideoSurface.producer(video));
                video.decoder = null;
                assertSame(video.getHolder().getSurface(), NativeVideoSurface.producer(video));
            } finally { producer.release(); texture.release(); }
        }
    }

    @Test public void paintsTheDecodedFrameBehindGlassWithoutRedrawingTheSurface() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            FrameLayout root = new FrameLayout(activity.get());
            VideoSurface video = new VideoSurface(activity.get());
            View bar = new View(activity.get());
            root.addView(video, new FrameLayout.LayoutParams(100, 100));
            root.addView(bar, new FrameLayout.LayoutParams(100, 100));
            root.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 100, 100);
            Bitmap decoded = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888);
            decoded.eraseColor(Color.MAGENTA);
            Bitmap output = Bitmap.createBitmap(100, 20, Bitmap.Config.ARGB_8888);
            NativeGlassBackdrop.draw(root, bar, new Canvas(output), new Rect(0, 80, 100, 100),
                    video, decoded, Color.BLACK, new Rect(0, 0, 100, 100));
            assertEquals(Color.MAGENTA, output.getPixel(50, 10));
            assertEquals(0, video.draws);
        }
    }
    static class Scene extends FrameLayout {
        Scene(Activity activity) { super(activity); setWillNotDraw(false); }
        @Override protected void onDraw(Canvas canvas) { canvas.drawColor(Color.GREEN); }
    }
    static class VideoSurface extends SurfaceView {
        int draws;
        VideoSurface(Activity activity) { super(activity); }
        @Override public void draw(Canvas canvas) { draws++; super.draw(canvas); }
    }
    @Test public void capturesCustomContainerDrawingAndExcludesTheBar() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            FrameLayout root = new FrameLayout(activity.get());
            Scene feed = new Scene(activity.get());
            View bar = new View(activity.get());
            bar.setBackgroundColor(Color.BLUE);
            root.addView(feed, new FrameLayout.LayoutParams(100, 100));
            root.addView(bar, new FrameLayout.LayoutParams(100, 100));
            root.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 100, 100);
            Bitmap bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
            NativeGlassBackdrop.draw(root, bar, new Canvas(bitmap), new Rect(0, 0, 100, 100), null, null, Color.WHITE);
            assertEquals(Color.GREEN, bitmap.getPixel(50, 50));
            assertEquals(Color.BLUE, ((android.graphics.drawable.ColorDrawable) bar.getBackground()).getColor());
        }
    }
    @Test public void neverRedrawsSurfaceViewsWhileCapturingSiblingContent() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            FrameLayout root = new FrameLayout(activity.get());
            FrameLayout feed = new FrameLayout(activity.get());
            VideoSurface surface = new VideoSurface(activity.get());
            Scene content = new Scene(activity.get());
            View bar = new View(activity.get());
            root.addView(feed, new FrameLayout.LayoutParams(100, 100));
            root.addView(bar, new FrameLayout.LayoutParams(100, 100));
            feed.addView(surface, new FrameLayout.LayoutParams(100, 100));
            feed.addView(content, new FrameLayout.LayoutParams(100, 100));
            root.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 100, 100);
            Bitmap bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
            NativeGlassBackdrop.draw(root, bar, new Canvas(bitmap), new Rect(0, 0, 100, 100), null, null, Color.WHITE);
            assertEquals(0, surface.draws);
            assertEquals(Color.GREEN, bitmap.getPixel(50, 50));
        }
    }
    static class DirtyFrame extends FrameLayout {
        boolean dirty;
        DirtyFrame(Activity activity) { super(activity); }
        @Override public boolean isDirty() { return dirty; }
    }
    @Test public void delayedNativeInvalidationRefreshesBackdropButGlassInvalidationDoesNot() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            DirtyFrame root = new DirtyFrame(activity.get());
            DirtyFrame feed = new DirtyFrame(activity.get());
            DirtyFrame image = new DirtyFrame(activity.get());
            DirtyFrame glass = new DirtyFrame(activity.get());
            DirtyFrame mirror = new DirtyFrame(activity.get());
            root.addView(feed, new FrameLayout.LayoutParams(100, 100));
            root.addView(glass, new FrameLayout.LayoutParams(100, 100));
            feed.addView(image, new FrameLayout.LayoutParams(100, 100));
            glass.addView(mirror, new FrameLayout.LayoutParams(100, 100));
            root.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 100, 100);
            DirtyFrame window = new DirtyFrame(activity.get());
            DirtyFrame systemBar = new DirtyFrame(activity.get());
            root.setId(android.R.id.content);
            window.addView(root, new FrameLayout.LayoutParams(100, 100));
            window.addView(systemBar, new FrameLayout.LayoutParams(100, 10));
            window.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
            window.layout(0, 0, 100, 100);
            systemBar.dirty = true;
            root.dirty = true;
            glass.dirty = true;
            mirror.dirty = true;
            assertFalse("glass/ancestor redraw must not keep capturing itself", NativeGlassBackdrop.needsRefresh(window, glass));
            image.dirty = true;
            assertTrue("late image update needs a fresh backdrop even without scrolling", NativeGlassBackdrop.needsRefresh(window, glass));
            image.setVisibility(View.GONE);
            assertFalse("hidden/preloaded updates do not animate visible glass", NativeGlassBackdrop.needsRefresh(window, glass));
        }
    }
    @Test public void backdropUsesVisiblePageAfterNativePagerScrollsHorizontally() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            FrameLayout root = new FrameLayout(activity.get());
            FrameLayout pager = new FrameLayout(activity.get());
            View firstPage = new View(activity.get());
            firstPage.setBackgroundColor(Color.RED);
            View secondPage = new View(activity.get());
            secondPage.setBackgroundColor(Color.GREEN);
            pager.addView(firstPage, new FrameLayout.LayoutParams(100, 100));
            FrameLayout.LayoutParams next = new FrameLayout.LayoutParams(100, 100);
            next.leftMargin = 100;
            pager.addView(secondPage, next);
            View bar = new View(activity.get());
            root.addView(pager, new FrameLayout.LayoutParams(100, 100));
            root.addView(bar, new FrameLayout.LayoutParams(100, 100));
            root.measure(View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, 100, 100);
            pager.scrollTo(100, 0);
            Bitmap bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888);
            NativeGlassBackdrop.draw(root, bar, new Canvas(bitmap), new Rect(0, 0, 100, 100), null, null, Color.WHITE);
            assertEquals("glass must sample the visible green page, not the red first page", Color.GREEN, bitmap.getPixel(50, 50));
        }
    }
}
