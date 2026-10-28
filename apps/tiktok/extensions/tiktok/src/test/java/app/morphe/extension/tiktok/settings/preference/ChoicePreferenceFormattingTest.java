package app.morphe.extension.tiktok.settings.preference;

import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import app.morphe.extension.tiktok.settings.preference.categories.InterfacePreferenceCategory;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={30,35,37},manifest=Config.NONE)
@SuppressWarnings("deprecation")
public class ChoicePreferenceFormattingTest {
    public static class Page extends PreferenceActivity {
        @Override public void onCreate(Bundle state) {
            setTheme(android.R.style.Theme_Material_NoActionBar);super.onCreate(state);
        }
    }
    @Before public void context() { Utils.setContext(RuntimeEnvironment.getApplication()); }

    @Test public void percentInNotesIsLiteralAndSurvivesRefreshAndValueChanges() {
        try (var controller=Robolectric.buildActivity(Page.class).setup()) {
            var activity=controller.get();
            Settings.GLASS_VIDEO_LAYOUT.resetToDefault();
            var choice=new ChoicePreference(activity,"Layout",Settings.GLASS_VIDEO_LAYOUT,
                    new String[]{"Floating","Blurred"},new String[]{"fullscreen","blurred"})
                    .withNote("16% crop, 100% detail; literal %s and %d.");
            assertTrue(choice.getSummary().toString().startsWith("Blurred"));
            assertTrue(choice.getSummary().toString().contains("16% crop, 100% detail; literal %s and %d."));
            choice.showValue();choice.setValue("fullscreen");
            assertTrue(choice.getSummary().toString().startsWith("Floating"));
            assertFalse(choice.getSummary().toString().contains("16%%"));
        } finally { Settings.GLASS_VIDEO_LAYOUT.resetToDefault(); }
    }
    private void readEverySummary(Preference preference) {
        preference.getSummary();
        if (preference instanceof PreferenceGroup) {
            var group=(PreferenceGroup)preference;
            for (int i=0;i<group.getPreferenceCount();i++) readEverySummary(group.getPreference(i));
        }
    }
    @Test public void feedScreenOpensWithBothGlassLayoutsAndTheirCropNote() {
        boolean before=SettingsStatus.videoOverlaysEnabled;SettingsStatus.videoOverlaysEnabled=true;
        try (var controller=Robolectric.buildActivity(Page.class).setup()) {
            var activity=controller.get();
            var screen=activity.getPreferenceManager().createPreferenceScreen(activity);
            new InterfacePreferenceCategory(activity,screen);
            assertNotNull(screen.findPreference(Settings.GLASS_VIDEO_LAYOUT.key));
            assertNotNull(screen.findPreference(Settings.GLASS_BACKGROUND_MODE.key));
            readEverySummary(screen);
            var layout=(ChoicePreference)screen.findPreference(Settings.GLASS_VIDEO_LAYOUT.key);
            assertEquals(2,layout.getEntries().length);
            assertTrue(layout.getSummary().toString().contains("16%"));
            layout.setValue("fullscreen");readEverySummary(screen);
        } finally { SettingsStatus.videoOverlaysEnabled=before; }
    }
}
