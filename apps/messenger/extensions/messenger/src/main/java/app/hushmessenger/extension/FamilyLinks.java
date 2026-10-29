package app.hushmessenger.extension;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.pm.ActivityInfo;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.net.Uri;
import java.util.Locale;
import android.util.Log;

/**
 * Helper for the Threads and Instagram link part of "Restore screens on re-signed builds".
 *
 * <p>Messenger opens a Threads link, or an Instagram video link, by building a view intent for that
 * app and handing it to Meta's family launcher. That launcher starts only apps it finds signed with
 * Meta's keys, and Messenger ignores its answer. A Threads or Instagram the user patched and signed
 * themselves gets nothing at all: the app doesn't open, the browser doesn't either, and nothing is
 * logged. Once the launcher reports it started nothing, the same intent goes to Android the ordinary
 * way, and if no app takes it there, the link opens without a package, which is the browser.
 */
public final class FamilyLinks {

    private FamilyLinks() {}

    /**
     * Facebook must be tried before either Messenger browser (including BrowserLite).
     * Resolve Facebook's exported handlers directly: the homepage need not match an
     * implicit App Link filter, and an icon alias may override manifest enabled=false.
     */
    public static boolean openFacebook(Context context, Intent original) {
        if (original == null || (original.getAction() != null
                && !Intent.ACTION_VIEW.equals(original.getAction()))) return false;
        return openFacebookUri(context, original.getData());
    }

    public static boolean openFacebookUri(Context context, Uri uri) {
        if (context == null || !facebookWebLink(uri)) return false;
        PackageManager packages = context.getPackageManager();
        String[] handlers = {"com.facebook.katana.IntentUriHandler",
                "com.facebook.deeplinking.aliasactivity.CatchAllUriAliasActivity"};
        for (String handler : handlers) {
            ComponentName component = new ComponentName("com.facebook.katana", handler);
            try {
                ActivityInfo info = packages.getActivityInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS);
                if (usable(packages, info) && start(context, component, uri)) return true;
            } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
                // This Facebook build may expose another alias. Keep looking.
            }
        }
        try {
            Intent view = new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE);
            ResolveInfo resolved = packages.resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY);
            if (resolved == null || !facebookActivity(resolved.activityInfo) || !usable(packages, resolved.activityInfo)) return false;
            return start(context, new ComponentName(resolved.activityInfo.packageName, resolved.activityInfo.name), uri);
        } catch (RuntimeException refused) {
            return false;
        }
    }

    private static boolean facebookActivity(ActivityInfo info) {
        return info != null && info.name != null && (info.name.startsWith("com.facebook.katana.")
                || info.name.startsWith("com.facebook.deeplinking.") || info.name.startsWith("com.facebook.lite."));
    }

    private static boolean usable(PackageManager packages, ActivityInfo info) {
        if (info == null || !info.exported || info.packageName == null || info.name == null) return false;
        int setting = packages.getComponentEnabledSetting(new ComponentName(info.packageName, info.name));
        if (setting != PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                && (setting != PackageManager.COMPONENT_ENABLED_STATE_DEFAULT || !info.enabled)) return false;
        int appSetting = packages.getApplicationEnabledSetting(info.packageName);
        return appSetting == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                || (appSetting == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                && (info.applicationInfo == null || info.applicationInfo.enabled));
    }

    private static boolean start(Context context, ComponentName component, Uri uri) {
        Intent view = new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE).setComponent(component);
        if (!(context instanceof Activity)) view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(view);
            return true;
        } catch (RuntimeException refused) {
            Log.w("Buwin", "Facebook handler refused the link; keeping Messenger's fallback");
            return false;
        }
    }

    static boolean facebookWebLink(Uri uri) {
        if (uri == null || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) return false;
        String host = uri.getHost();
        if (host == null || uri.getUserInfo() != null) return false;
        host = host.toLowerCase(Locale.ROOT);
        return host.equals("facebook.com") || host.endsWith(".facebook.com")
                || host.equals("fb.watch") || host.endsWith(".fb.watch")
                || host.equals("fb.com") || host.equals("fb.me") || host.equals("www.fb.me");
    }

    /** Called right after the family launcher, with its answer and the intent it was given. */
    public static void launched(boolean started, Context context, Intent intent) {
        if (started || context == null || intent == null) return;
        Intent view = new Intent(intent);
        if (!(context instanceof Activity)) view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(view);
            return;
        } catch (Throwable error) {
            if (view.getPackage() == null) {
                Log.w("Buwin", "Can't open the link", error);
                return;
            }
            Log.w("Buwin", "Can't open the link in " + view.getPackage() + ", trying the browser", error);
        }
        view.setPackage(null);
        try {
            context.startActivity(view);
        } catch (Throwable error) {
            Log.w("Buwin", "Can't open the link", error);
        }
    }
}
