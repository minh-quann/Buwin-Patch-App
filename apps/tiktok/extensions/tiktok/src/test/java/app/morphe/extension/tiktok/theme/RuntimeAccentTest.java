package app.morphe.extension.tiktok.theme;
import android.graphics.Color;
import android.app.Activity;
import android.preference.PreferenceManager;
import android.util.TypedValue;
import android.content.res.Resources;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.shared.Utils;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={30,35,37},manifest=Config.NONE)
public class RuntimeAccentTest {
    @After public void cleanup(){Settings.ACCENT_COLOR.resetToDefault();Settings.ACCENT_CUSTOM_COLOR.resetToDefault();}
    @Test public void preferenceChangesApplyImmediatelyAndPatchedIsUntouched(){
        var context=RuntimeEnvironment.getApplication();Utils.setContext(context);
        Settings.ACCENT_COLOR.save("patched");assertNull(RuntimeAccent.selected(context));
        Settings.ACCENT_COLOR.save("#2D7FF9");assertEquals(Integer.valueOf(0xff2d7ff9),RuntimeAccent.selected(context));
        Settings.ACCENT_COLOR.save("custom");Settings.ACCENT_CUSTOM_COLOR.save("#1DA153");assertEquals(Integer.valueOf(0xff1da153),RuntimeAccent.selected(context));
        Settings.ACCENT_CUSTOM_COLOR.save("invalid");assertNull(RuntimeAccent.selected(context));
        Settings.ACCENT_COLOR.save("#FE2C55");assertEquals(Integer.valueOf(0xfffe2c55),RuntimeAccent.selected(context));
    }
    @Test public void shadesPreserveAlphaAndReplaceAnAlreadyPatchedBase(){
        assertEquals(0x802d7ff9,RuntimeAccent.shade(0x80fe2c55,0xff2d7ff9));
        assertEquals(0xff1da153,RuntimeAccent.shade(0xff2d7ff9,0xff1da153,0xff2d7ff9));
        assertEquals(Color.WHITE,RuntimeAccent.shade(Color.WHITE,Color.BLUE));
        assertEquals(Color.GRAY,RuntimeAccent.shade(Color.GRAY,Color.BLUE));
    }
    @Test public void onlySemanticAccentTokensAreAllowed(){
        for(String key:new String[]{"a0x","a0y","a0z","a10","a11","a2r","a2s","ah5","awd","aix","ay7"})assertTrue(key,RuntimeAccent.accentToken(key));
        for(String key:new String[]{"agt","aw2","e7","UITextDanger","unknown"})assertFalse(key,RuntimeAccent.accentToken(key));
    }
    @Test public void customInputRequiresOpaqueSixDigitHex(){
        assertTrue(RuntimeAccent.validCustom("#2D7ff9"));assertTrue(RuntimeAccent.validCustom(" #000000 "));
        for(String text:new String[]{"red","#123","#802d7ff9","#XYZXYZ","", "2D7FF9"})assertFalse(text,RuntimeAccent.validCustom(text));
    }
    @Test public void nativeResolverChangesOnlyColorValuesAndClearsStaleResourceId(){
        var context=RuntimeEnvironment.getApplication();Utils.setContext(context);Settings.ACCENT_COLOR.save("#2D7FF9");
        Resources resources=new Resources(context.getAssets(),context.getResources().getDisplayMetrics(),context.getResources().getConfiguration()) {
            @Override public String getResourceEntryName(int id){return id==123?"a0x":"agt";}
            @Override public String getResourcePackageName(int id){return "android";}
            @Override public int getIdentifier(String name,String type,String pkg){return 0;}
        };
        Resources.Theme theme=resources.newTheme();
        TypedValue value=new TypedValue();value.type=TypedValue.TYPE_INT_COLOR_ARGB8;value.data=0xfffe2c55;value.resourceId=123;
        RuntimeAccent.resolved(theme,123,value);assertEquals(0xff2d7ff9,value.data);assertEquals(0,value.resourceId);
        value.data=0xfffe2c55;value.resourceId=99;RuntimeAccent.resolved(theme,99,value);assertEquals(0xfffe2c55,value.data);assertEquals(99,value.resourceId);
        value.type=TypedValue.TYPE_REFERENCE;RuntimeAccent.resolved(theme,123,value);assertEquals(0xfffe2c55,value.data);
    }
    @Test public void wallpaperFallsBackBelowAndroid12(){
        var context=RuntimeEnvironment.getApplication();Utils.setContext(context);Settings.ACCENT_COLOR.save("wallpaper");
        if(android.os.Build.VERSION.SDK_INT<31)assertNull(RuntimeAccent.selected(context));
        else assertEquals(Integer.valueOf(context.getColor(android.R.color.system_accent1_500)),RuntimeAccent.selected(context));
    }
}
