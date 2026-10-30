package app.hushgram.extension.instagram.navigation;

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NativeTabArtworkTest {
    static final int PROFILE = 0x7f010001, PHOTO = 0x7f010002, HOME = 0x7f010003;
    Resources resources() {
        Resources base = RuntimeEnvironment.getApplication().getResources();
        return new Resources(base.getAssets(), base.getDisplayMetrics(), base.getConfiguration()) {
            @Override public String getResourceEntryName(int id) {
                if (id == PROFILE) return "profile_tab";
                if (id == PHOTO) return "profile_tab_icon_view";
                if (id == HOME) return "feed_tab";
                throw new NotFoundException();
            }
            @Override public int getIdentifier(String name, String type, String pkg) {
                return "profile_tab_icon_view".equals(name) && "id".equals(type) ? PHOTO : 0;
            }
        };
    }
    @Test public void profileUsesResourceIdentityAndSelectsPhotoInsteadOfFirstBadge() {
        Resources resources = resources();
        FrameLayout profile = new FrameLayout(RuntimeEnvironment.getApplication()) {
            @Override public Resources getResources() { return resources; }
        };
        profile.setId(PROFILE);
        profile.addView(new ImageView(profile.getContext())); // Badge precedes the photo.
        ImageView photo = new ImageView(profile.getContext()); photo.setId(PHOTO);
        profile.addView(photo);
        assertTrue(NativeTabArtwork.isProfileTab(profile));
        assertSame(photo, NativeTabArtwork.profileImage(profile));
        profile.setId(HOME);
        assertFalse(NativeTabArtwork.isProfileTab(profile));
        assertNull(NativeTabArtwork.profileImage(profile));
        profile.setId(View.NO_ID);
        assertFalse(NativeTabArtwork.isProfileTab(profile));
    }
    @Test public void capturesColorsAndNoticesAsyncChangesInsideSameDrawable() {
        ColorDrawable drawable = new ColorDrawable(Color.RED);
        drawable.setBounds(2, 3, 17, 19);
        Bitmap first = NativeTabArtwork.snapshot(drawable, 26);
        assertEquals(Color.RED, first.getPixel(12, 12));
        assertEquals(new android.graphics.Rect(2, 3, 17, 19), drawable.getBounds());
        Bitmap duplicate = NativeTabArtwork.snapshot(drawable, 26);
        assertSame(first, NativeTabArtwork.reuseUnchanged(first, duplicate));
        assertTrue(duplicate.isRecycled());
        drawable.setColor(Color.BLUE); // Same Drawable identity, no selection/state change.
        Bitmap updated = NativeTabArtwork.snapshot(drawable, 26);
        assertSame(updated, NativeTabArtwork.reuseUnchanged(first, updated));
        assertEquals(Color.BLUE, updated.getPixel(12, 12));
        assertFalse(first.isRecycled());
    }
}
