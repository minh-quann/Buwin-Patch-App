package app.hushmessenger.extension.navigation;
import android.os.Build;
import android.view.View;
import app.hushmessenger.extension.Settings;
import app.hushmessenger.extension.glass.NativeGlassRenderer;
public final class NativeGlassBar {
    private NativeGlassBar() { }
    public static boolean isGlass() { return Build.VERSION.SDK_INT>=31 && Settings.enabled("liquid_glass"); }
    public static void release(View bar) { NativeGlassRenderer.release(bar); }
}
