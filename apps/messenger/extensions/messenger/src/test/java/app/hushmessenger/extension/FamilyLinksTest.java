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
        shadowOf(app.getPackageManager()).addActivityIfNotPresent(new ComponentName(packageName, activityName));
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

    private static final String FB = "com.facebook.katana";
    private static final String ALIAS = "com.facebook.deeplinking.aliasactivity.FacebookLoggedInUsersDeeplinkAliasActivity";

    private ComponentName facebookAlias(boolean enabled, boolean exported) {
        android.content.pm.PackageInfo info = new android.content.pm.PackageInfo();
        info.packageName = FB;
        info.applicationInfo = new android.content.pm.ApplicationInfo();
        info.applicationInfo.packageName = FB;
        info.applicationInfo.enabled = true;
        android.content.pm.ActivityInfo activity = new android.content.pm.ActivityInfo();
        activity.packageName = FB;
        activity.name = ALIAS;
        activity.applicationInfo = info.applicationInfo;
        activity.enabled = enabled;
        activity.exported = exported;
        info.activities = new android.content.pm.ActivityInfo[] {activity};
        shadowOf(app.getPackageManager()).installPackage(info);
        return new ComponentName(FB, ALIAS);
    }

    @Test public void homepageOpensInstalledFacebookEvenWhenImplicitResolutionIsAChooser() {
        ComponentName alias = facebookAlias(true, true);
        // The real Facebook homepage has no implicit match on this phone.
        assertTrue(FamilyLinks.openFacebookUri(app, Uri.parse("https://m.facebook.com/?log_join_id=kept")));
        Intent opened = shadow.getNextStartedActivity();
        assertEquals(alias, opened.getComponent());
        assertEquals("https://m.facebook.com/?log_join_id=kept", opened.getDataString());
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void facebookAliasEnabledAtRuntimeOverridesManifestDisabled() {
        ComponentName alias = facebookAlias(false, true);
        app.getPackageManager().setComponentEnabledSetting(alias,
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                android.content.pm.PackageManager.DONT_KILL_APP);
        assertTrue(FamilyLinks.openFacebookUri(app, Uri.parse("https://www.facebook.com/share/p/abc/")));
        assertEquals(alias, shadow.getNextStartedActivity().getComponent());
    }

    @Test public void facebookAliasDisabledAtRuntimeIsNotStarted() {
        ComponentName alias = facebookAlias(true, true);
        app.getPackageManager().setComponentEnabledSetting(alias,
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                android.content.pm.PackageManager.DONT_KILL_APP);
        assertFalse(FamilyLinks.openFacebookUri(app, Uri.parse("https://facebook.com/share/p/abc/")));
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void nonExportedAliasIsNotUsed() {
        facebookAlias(true, false);
        assertFalse(FamilyLinks.openFacebookUri(app, Uri.parse("https://facebook.com/share/p/abc/")));
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void browserLiteIntentWithoutActionStillKeepsItsExactPost() {
        facebookAlias(true, true);
        Intent browserLite = new Intent().setClassName("com.facebook.orca", "com.facebook.browser.lite.BrowserLiteActivity")
                .setData(Uri.parse("https://www.facebook.com/share/p/AbCd/?mibextid=kept"));
        assertTrue(FamilyLinks.openFacebook(app, browserLite));
        assertEquals(browserLite.getData(), shadow.getNextStartedActivity().getData());
        assertNull(browserLite.getAction());
        assertEquals("com.facebook.orca", browserLite.getComponent().getPackageName());
    }

    @Test public void messengerFacebookPreferenceDoesNotCaptureInstagramOrShopee() {
        facebookAlias(true, true);
        assertFalse(FamilyLinks.openFacebookUri(app, Uri.parse("https://instagram.com/p/abc/")));
        assertFalse(FamilyLinks.openFacebookUri(app, Uri.parse("https://shopee.vn/item/abc")));
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void silentCatchAllRouterIsNotMistakenForAVisibleFacebookLaunch() {
        String url="https://www.facebook.com/share/p/example/";
        android.content.pm.ResolveInfo silent=new android.content.pm.ResolveInfo();
        silent.activityInfo=new android.content.pm.ActivityInfo();
        silent.activityInfo.packageName=FB;
        silent.activityInfo.name="com.facebook.deeplinking.aliasactivity.CatchAllUriAliasActivity";
        silent.activityInfo.targetActivity="com.facebook.silentapp.SilentAppActivity";
        silent.activityInfo.exported=true;silent.activityInfo.enabled=true;
        shadowOf(app.getPackageManager()).addResolveInfoForIntent(new Intent(Intent.ACTION_VIEW,Uri.parse(url))
                .addCategory(Intent.CATEGORY_BROWSABLE),silent);
        assertFalse(FamilyLinks.openFacebookUri(app,Uri.parse(url)));
        assertNull(shadow.getNextStartedActivity());
    }

    @Test public void nativeCrossAppLastMilePreservesExactPostAndExtrasWithoutLaunchingAgain() {
        ComponentName foreground=facebookAlias(true,true);
        Uri uri=Uri.parse("https://www.facebook.com/share/p/exact/?token=kept#reply");
        Intent nativeIntent=new Intent(Intent.ACTION_VIEW,uri).setPackage(FB)
                .setClassName(FB,"com.facebook.deeplinking.aliasactivity.CatchAllUriAliasActivity")
                .putExtra("native_payload","kept").addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        FamilyLinks.prepareFacebookIntent(app,nativeIntent);
        assertEquals(foreground,nativeIntent.getComponent());assertEquals(uri,nativeIntent.getData());
        assertEquals("kept",nativeIntent.getStringExtra("native_payload"));
        assertNotEquals(0,nativeIntent.getFlags() & Intent.FLAG_ACTIVITY_CLEAR_TOP);
        assertNull(shadow.getNextStartedActivity());
    }
    @Test public void nativeCrossAppOtherAppsAndUnavailableFacebookAreUnchanged() {
        Intent unavailable=new Intent(Intent.ACTION_VIEW,Uri.parse("https://facebook.com/share/p/1"))
                .setClassName(FB,"com.facebook.deeplinking.aliasactivity.CatchAllUriAliasActivity");
        Intent copy=new Intent(unavailable);FamilyLinks.prepareFacebookIntent(app,unavailable);
        assertEquals(copy.getComponent(),unavailable.getComponent());
        facebookAlias(true,true);
        Intent other=new Intent(Intent.ACTION_VIEW,Uri.parse("https://instagram.com/p/1"))
                .setPackage("com.instagram.android");
        FamilyLinks.prepareFacebookIntent(app,other);assertEquals("com.instagram.android",other.getPackage());
        assertNull(other.getComponent());assertNull(shadow.getNextStartedActivity());
    }

}
