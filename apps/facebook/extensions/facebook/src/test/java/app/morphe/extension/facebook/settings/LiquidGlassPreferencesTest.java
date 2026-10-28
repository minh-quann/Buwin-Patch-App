package app.morphe.extension.facebook.settings;

import android.app.Activity;
import android.preference.PreferenceFragment;
import android.preference.PreferenceScreen;
import android.preference.SwitchPreference;
import app.morphe.extension.shared.SettingsContextRule;
import java.util.Collections;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, qualifiers = "vi")
@SuppressWarnings("deprecation")
public class LiquidGlassPreferencesTest {
    public static class TestPreferences extends PreferenceFragment { }
    @Rule public final SettingsContextRule settings = new SettingsContextRule();
    @After public void reset() {
        Settings.LIQUID_GLASS.resetToDefault();
        Settings.LIQUID_GLASS_KEEP_VISIBLE.resetToDefault();
        Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.resetToDefault();
    }
    @Test public void freshSettingsEnableGlassAndCompactModeByDefault() {
        Settings.LIQUID_GLASS.resetToDefault();
        Settings.LIQUID_GLASS_KEEP_VISIBLE.resetToDefault();
        Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.resetToDefault();
        assertTrue(Settings.LIQUID_GLASS.savedValue());
        assertTrue(Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.savedValue());
        assertFalse(Settings.LIQUID_GLASS_KEEP_VISIBLE.savedValue());
        Settings.LIQUID_GLASS.save(false);
        Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.save(false);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) { screen(activity.get()); }
        assertFalse(Settings.LIQUID_GLASS.savedValue());
        assertFalse(Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.savedValue());
    }
    private PreferenceScreen screen(Activity activity) {
        PreferenceFragment fragment = new TestPreferences();
        activity.getFragmentManager().beginTransaction().add(fragment, "test").commit();
        activity.getFragmentManager().executePendingTransactions();
        PreferenceScreen screen = fragment.getPreferenceManager().createPreferenceScreen(activity);
        HushfacebookPages.appearance(null, screen, activity, Collections.emptySet());
        return screen;
    }
    @Test public void selectingEitherScrollModeClearsTheOtherSavedModeAndSwitch() {
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            PreferenceScreen screen = screen(activity.get());
            SwitchPreference keep = (SwitchPreference) screen.findPreference(Settings.LIQUID_GLASS_KEEP_VISIBLE.key);
            SwitchPreference compact = (SwitchPreference) screen.findPreference(Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.key);
            Settings.LIQUID_GLASS_KEEP_VISIBLE.save(true); keep.setChecked(true);
            assertTrue(compact.getOnPreferenceChangeListener().onPreferenceChange(compact, true));
            Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.save(true); compact.setChecked(true);
            assertFalse(Settings.LIQUID_GLASS_KEEP_VISIBLE.savedValue()); assertFalse(keep.isChecked());
            assertTrue(keep.getOnPreferenceChangeListener().onPreferenceChange(keep, true));
            Settings.LIQUID_GLASS_KEEP_VISIBLE.save(true); keep.setChecked(true);
            assertFalse(Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.savedValue()); assertFalse(compact.isChecked());
        }
    }
    @Test public void oldConflictingSavedModesAreNormalizedAndVietnameseLabelsRemainTranslated() {
        Settings.LIQUID_GLASS_KEEP_VISIBLE.save(true);
        Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.save(true);
        try (var activity = Robolectric.buildActivity(Activity.class).setup()) {
            PreferenceScreen screen = screen(activity.get());
            assertFalse(Settings.LIQUID_GLASS_KEEP_VISIBLE.savedValue());
            assertTrue(Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.savedValue());
            assertEquals("Giữ thanh Liquid Glass khi cuộn", screen.findPreference(Settings.LIQUID_GLASS_KEEP_VISIBLE.key).getTitle());
            assertEquals("Thu nhỏ thanh Liquid Glass khi cuộn", screen.findPreference(Settings.LIQUID_GLASS_COLLAPSE_ON_SCROLL.key).getTitle());
        }
    }
}
