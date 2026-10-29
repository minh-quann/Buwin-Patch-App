package app.hushmessenger.extension;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowApplication;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {35, 37})
public class FamilyLinksTest {
    private static final Uri LINK = Uri.parse("https://www.threads.com/@someone/post/1");
    private static final String THREADS = "com.instagram.barcelona";

    private Application app;
    private ShadowApplication shadow;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        shadow = shadowOf(app);
        shadow.clearNextStartedActivities();
    }

    private static Intent threadsView() {
        return new Intent(Intent.ACTION_VIEW, LINK).setPackage(THREADS);
    }

    private void install(String packageName, String activity) throws Exception {
        ComponentName component = new ComponentName(packageName, activity);
        shadowOf(app.getPackageManager()).addActivityIfNotPresent(component);
        IntentFilter filter = new IntentFilter(Intent.ACTION_VIEW);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        filter.addDataScheme("https");
        shadowOf(app.getPackageManager()).addIntentFilterForActivity(component, filter);
    }

    @Test public void aLaunchTheFamilyLauncherStartedIsLeftAlone() {
        FamilyLinks.launched(true, app, threadsView());
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void aRefusedLaunchOpensTheSameLinkInItsApp() {
        Activity chat = Robolectric.buildActivity(Activity.class).setup().get();
        Intent given = threadsView();
        FamilyLinks.launched(false, chat, given);
        Intent opened = shadowOf(chat).getNextStartedActivity();
        assertNotNull(opened);
        assertNotSame("Messenger's own intent isn't changed", given, opened);
        assertEquals(Intent.ACTION_VIEW, opened.getAction());
        assertEquals(LINK, opened.getData());
        assertEquals(THREADS, opened.getPackage());
        assertEquals("An activity keeps its task", 0, opened.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Test public void fromAnApplicationContextTheLinkGetsItsOwnTask() {
        FamilyLinks.launched(false, app, threadsView());
        Intent opened = shadow.getNextStartedActivity();
        assertEquals(THREADS, opened.getPackage());
        assertNotEquals(0, opened.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Test public void whenTheAppCantTakeItTheBrowserGetsTheLink() throws Exception {
        shadow.checkActivities(true);
        install("com.android.chrome", "com.google.android.apps.chrome.Main");
        FamilyLinks.launched(false, app, threadsView());
        Intent opened = shadow.getNextStartedActivity();
        assertNotNull(opened);
        assertNull(opened.getPackage());
        assertEquals(LINK, opened.getData());
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void withNothingToOpenItNothingThrows() {
        shadow.checkActivities(true);
        FamilyLinks.launched(false, app, threadsView());
        FamilyLinks.launched(false, app, new Intent(Intent.ACTION_VIEW, LINK));
        FamilyLinks.launched(false, null, threadsView());
        FamilyLinks.launched(false, app, null);
        assertNull(shadow.getNextStartedActivity());
    }
    private void selected(String url, String packageName, String activityName) {
        android.content.pm.ResolveInfo selected = new android.content.pm.ResolveInfo();
        selected.activityInfo = new android.content.pm.ActivityInfo();
        selected.activityInfo.packageName = packageName;
        selected.activityInfo.name = activityName;
        selected.activityInfo.exported = true;
        selected.activityInfo.enabled = true;
        shadowOf(app.getPackageManager()).addResolveInfoForIntent(
                new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE), selected);
    }

    @Test public void facebookSelectedByAndroidOpensTheExactSharedPostOnce() {
        String link = "https://www.facebook.com/share/p/AbCd/?mibextid=private#reply";
        selected(link, "com.facebook.katana", "com.facebook.deeplinking.aliasactivity.CatchAllUriAliasActivity");
        Intent original = new Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage("com.android.chrome");
        assertTrue(FamilyLinks.openFacebook(app, original));
        Intent launched = shadow.getNextStartedActivity();
        assertEquals(Uri.parse(link), launched.getData());
        assertEquals("com.facebook.katana", launched.getComponent().getPackageName());
        assertNotEquals(0, launched.getFlags() & Intent.FLAG_ACTIVITY_NEW_TASK);
        assertEquals("com.android.chrome", original.getPackage());
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void aRenamedFacebookInstallUsesItsActualPackage() {
        String link = "https://fb.watch/aBCd/";
        selected(link, "com.facebook.katana.buwin", "com.facebook.katana.IntentUriHandler");
        assertTrue(FamilyLinks.openFacebook(app, new Intent(Intent.ACTION_VIEW, Uri.parse(link))));
        assertEquals("com.facebook.katana.buwin", shadow.getNextStartedActivity().getComponent().getPackageName());
    }

    @Test public void browserSelectionOrDisabledAppLinksKeepTheNativeBrowserRoute() {
        String link = "https://www.facebook.com/share/p/123/";
        selected(link, "com.android.chrome", "com.google.android.apps.chrome.Main");
        assertFalse(FamilyLinks.openFacebook(app, new Intent(Intent.ACTION_VIEW, Uri.parse(link))));
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void unrelatedAndSpoofedHostsNeverLaunchFacebook() {
        for (String link : new String[] {"https://facebook.com.evil.test/post", "https://evilfacebook.com/post",
                "https://facebook.com@evil.test/post", "https://instagram.com/p/1", "https://shopee.vn/item",
                "fb://profile/123", "file:///facebook.com", "https://user@facebook.com/post"}) {
            assertFalse(link, FamilyLinks.facebookWebLink(Uri.parse(link)));
            assertFalse(FamilyLinks.openFacebook(app, new Intent(Intent.ACTION_VIEW, Uri.parse(link))));
        }
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void facebookDomainsAcceptSharedPostsReelsAndShortVideoLinks() {
        for (String link : new String[] {"https://facebook.com/share/p/123", "HTTPS://M.FACEBOOK.COM/reel/123",
                "https://www.fb.watch/123", "https://fb.me/123", "http://fb.com/post/123"}) {
            assertTrue(link, FamilyLinks.facebookWebLink(Uri.parse(link)));
        }
    }

    @Test public void anUninstalledOrRefusedFacebookLetsTheOriginalLaunchContinue() {
        String link = "https://facebook.com/post/123";
        Intent original = new Intent(Intent.ACTION_VIEW, Uri.parse(link));
        assertFalse(FamilyLinks.openFacebook(app, original));
        selected(link, "com.facebook.katana", "com.facebook.katana.IntentUriHandler");
        android.content.Context refusing = new android.content.ContextWrapper(app) {
            @Override public void startActivity(Intent intent) { throw new SecurityException("refused"); }
        };
        assertFalse(FamilyLinks.openFacebook(refusing, original));
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void missingAndNonViewIntentsAreLeftToMessenger() {
        assertFalse(FamilyLinks.openFacebook(null, threadsView()));
        assertFalse(FamilyLinks.openFacebook(app, null));
        assertFalse(FamilyLinks.openFacebook(app, new Intent(Intent.ACTION_SEND, Uri.parse("https://facebook.com/post/1"))));
        assertNull(shadow.getNextStartedActivity());
    }

}
