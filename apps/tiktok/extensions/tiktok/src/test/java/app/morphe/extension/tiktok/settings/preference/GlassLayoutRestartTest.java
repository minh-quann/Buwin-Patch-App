package app.morphe.extension.tiktok.settings.preference;

import android.app.Activity;
import android.os.Bundle;
import android.os.Looper;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.settings.preference.AbstractPreferenceFragment;
import app.morphe.extension.tiktok.feed.NativeGlassBar;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=37, manifest=Config.NONE)
@SuppressWarnings("deprecation")
public class GlassLayoutRestartTest {
    private boolean overlays;
    private static void newLaunch() throws Exception {
        var reset = NativeGlassBar.class.getDeclaredMethod("resetForTests");
        reset.setAccessible(true); reset.invoke(null);
    }
    @Before public void setUp() throws Exception {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Settings.GLASS_VIDEO_LAYOUT.resetToDefault(); Settings.BOTTOM_BAR_STYLE.save("glass");
        overlays=SettingsStatus.videoOverlaysEnabled; SettingsStatus.videoOverlaysEnabled=true;
        AbstractPreferenceFragment.restartPending.clear(); newLaunch();
    }
    @After public void cleanUp() throws Exception {
        SettingsActionBanner.dismissForTests();
        Settings.GLASS_VIDEO_LAYOUT.resetToDefault(); Settings.BOTTOM_BAR_STYLE.resetToDefault();
        SettingsStatus.videoOverlaysEnabled=overlays;
        AbstractPreferenceFragment.restartPending.clear(); newLaunch();
    }
    @Test public void expandedPercentSummarySurvivesPendingAndRestore() {
        try (var activity=Robolectric.buildActivity(Activity.class).setup()) {
            ChoicePreference row=new ChoicePreference(activity.get(),"Layout",Settings.GLASS_VIDEO_LAYOUT,
                    new String[]{"Floating","Blurred"}, new String[]{"fullscreen","blurred"})
                    .withNote("Allows 16% crop, literal %s and %d.");
            String initial=row.getSummary().toString();
            row.setSummary(initial.replace(TogglePreference.RESTART_SENTENCE,"Restart pending."));
            assertTrue(row.getSummary().toString().contains("16% crop, literal %s and %d."));
            row.setSummary(row.getSummary().toString().replace("Restart pending.",TogglePreference.RESTART_SENTENCE));
            assertEquals(initial,row.getSummary().toString());
        }
    }
    @Test public void runningLayoutWaitsForRestartInBothDirections() throws Exception {
        assertFalse(Settings.glassFullscreenVideo());
        Settings.GLASS_VIDEO_LAYOUT.save("fullscreen");
        assertEquals("fullscreen",Settings.GLASS_VIDEO_LAYOUT.savedValue());
        assertFalse("A pending choice must not rebuild a live player",Settings.glassFullscreenVideo());
        newLaunch(); assertTrue(Settings.glassFullscreenVideo());
        Settings.GLASS_VIDEO_LAYOUT.save("blurred");
        assertTrue("The reverse choice must also wait",Settings.glassFullscreenVideo());
        newLaunch(); assertFalse(Settings.glassFullscreenVideo());
    }
    @Test public void firstStyleReadAlsoLatchesLayoutBeforeSettingsCanChangeIt() {
        assertEquals("glass",NativeGlassBar.style());
        Settings.GLASS_VIDEO_LAYOUT.save("fullscreen");
        assertFalse(Settings.glassFullscreenVideo());
    }
    @Test public void changingRealLayoutRowShowsRestartActionAndKeepsRunningLayout() throws Exception {
        try (var controller=Robolectric.buildActivity(Activity.class).setup()) {
            Activity activity=controller.get(); Utils.setContext(activity);
            activity.setTheme(android.R.style.Theme_Material_NoActionBar);
            FrameLayout root=new FrameLayout(activity); root.setTag(SettingsActionBanner.CONTENT_ROOT_TAG);
            FrameLayout container=new FrameLayout(activity); container.setId(View.generateViewId());
            root.addView(container,new FrameLayout.LayoutParams(-1,-1)); activity.setContentView(root);
            TikTokPreferenceFragment page=new TikTokPreferenceFragment();
            Bundle args=new Bundle();args.putString("morphe_settings_section","INTERFACE");page.setArguments(args);
            activity.getFragmentManager().beginTransaction().replace(container.getId(),page).commit();
            activity.getFragmentManager().executePendingTransactions(); Shadows.shadowOf(Looper.getMainLooper()).idle();
            ChoicePreference row=(ChoicePreference)page.findPreference(Settings.GLASS_VIDEO_LAYOUT.key);
            assertNotNull(row); assertFalse(Settings.glassFullscreenVideo());
            row.setValue("fullscreen"); Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertEquals("fullscreen",Settings.GLASS_VIDEO_LAYOUT.savedValue());
            assertTrue(AbstractPreferenceFragment.restartPending.contains(Settings.GLASS_VIDEO_LAYOUT.key));
            assertTrue(row.getSummary().toString().contains("16%"));
            assertTrue(row.getSummary().toString().contains("Restart pending"));
            TextView action=root.findViewWithTag(SettingsActionBanner.ACTION_TAG);
            assertNotNull("The restart offer must survive summary formatting",action);
            assertEquals("Restart now",action.getText().toString());
            assertFalse(Settings.glassFullscreenVideo());
            row.setValue("blurred");Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertFalse(AbstractPreferenceFragment.restartPending.contains(Settings.GLASS_VIDEO_LAYOUT.key));
            assertTrue(row.getSummary().toString().contains(TogglePreference.RESTART_SENTENCE));
        }
    }
}
