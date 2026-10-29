package app.hushmessenger.extension;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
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
     * Before Messenger's browser-only launcher: honor Android's selected Facebook handler.
     * Return true only after a successful start, so the caller can skip the browser exactly once.
     * No launch happens when the user selected a browser or disabled supported links.
     */
    public static boolean openFacebook(Context context, Intent original) {
        if (context == null || original == null || !Intent.ACTION_VIEW.equals(original.getAction())) return false;
        Uri uri = original.getData();
        if (!facebookWebLink(uri)) return false;
        try {
            Intent view = new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE);
            ResolveInfo resolved = context.getPackageManager().resolveActivity(view, PackageManager.MATCH_DEFAULT_ONLY);
            if (resolved == null || resolved.activityInfo == null || !resolved.activityInfo.exported
                    || !resolved.activityInfo.enabled) return false;
            String activity = resolved.activityInfo.name;
            // Class names survive "install beside" package renaming. A chooser or a browser is not Facebook.
            if (activity == null || !(activity.startsWith("com.facebook.katana.")
                    || activity.startsWith("com.facebook.deeplinking.")
                    || activity.startsWith("com.facebook.lite."))) return false;
            view.setClassName(resolved.activityInfo.packageName, activity);
            if (!(context instanceof Activity)) view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(view);
            return true;
        } catch (RuntimeException refused) {
            // Do not log the URL: it may contain a private post or signed query parameters.
            Log.w("Buwin", "Facebook link handler unavailable; keeping Messenger's browser route");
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
