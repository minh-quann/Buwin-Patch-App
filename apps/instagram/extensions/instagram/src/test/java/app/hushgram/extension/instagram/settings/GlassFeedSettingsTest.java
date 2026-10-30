package app.hushgram.extension.instagram.settings;
import android.app.Activity;
import android.preference.*;
import app.hushgram.extension.shared.SettingsContextRule;
import app.hushgram.extension.instagram.misc.GlassFeedScroll;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, manifest = Config.NONE)
public class GlassFeedSettingsTest {
    public static class Probe extends PreferenceActivity { }
    @Rule public final SettingsContextRule context = new SettingsContextRule();
    @Test public void feedOffersExclusiveScrollModesAndDefaultsToShrink() {
        Settings.GLASS_FEED_SCROLL.resetToDefault();
        assertEquals(GlassFeedScroll.SHRINK, Settings.GLASS_FEED_SCROLL.get());
        try (var activity = Robolectric.buildActivity(Probe.class).setup()) {
            PreferenceManager manager = activity.get().getPreferenceManager();
            PreferenceScreen screen = manager.createPreferenceScreen(activity.get());
            FeedCategory.add(null, screen, activity.get(), java.util.Set.of(PatchFamily.GLASS_TAB_BAR));
            ListPreference row = (ListPreference) screen.findPreference(Settings.GLASS_FEED_SCROLL.key);
            assertNotNull(row);
            assertEquals("SHRINK", row.getValue());
            assertArrayEquals(new CharSequence[]{"SHRINK", "HIDE", "KEEP"}, row.getEntryValues());
        }
    }
}
