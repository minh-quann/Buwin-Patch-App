package app.morphe.extension.tiktok.settings.preference;
import android.app.AlertDialog;
import android.preference.PreferenceActivity;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.tiktok.settings.Settings;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={30,35,37},manifest=Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@SuppressWarnings("deprecation")
public class AccentColorPreferenceTest {
    private org.robolectric.android.controller.ActivityController<PickerActivity> controller;
    public static class PickerActivity extends PreferenceActivity { }
    private AccentColorPreference row;
    private AlertDialog dialog;
    @Before public void setup() {
        Utils.setContext(RuntimeEnvironment.getApplication());Settings.ACCENT_COLOR.resetToDefault();Settings.ACCENT_CUSTOM_COLOR.resetToDefault();
        controller=Robolectric.buildActivity(PickerActivity.class).setup();
        var activity=controller.get();var screen=activity.getPreferenceManager().createPreferenceScreen(activity);
        activity.setPreferenceScreen(screen);row=new AccentColorPreference(activity);screen.addPreference(row);
        row.showDialog(null);dialog=(AlertDialog)row.getDialog();
    }
    @After public void cleanup() {
        if(dialog!=null && dialog.isShowing())dialog.cancel();if(controller!=null)controller.close();
        Settings.ACCENT_COLOR.resetToDefault();Settings.ACCENT_CUSTOM_COLOR.resetToDefault();
    }
    private <T extends View>T tag(String name){return dialog.getWindow().getDecorView().findViewWithTag(name);}
    @Test @Config(qualifiers="w360dp-h800dp-xhdpi") public void tenNamedColorsAndHexIsLastAndCollapsed() {
        for(int i=0;i<10;i++){Button swatch=tag("accent-swatch-"+i);assertNotNull(swatch);assertFalse(swatch.getContentDescription().toString().isBlank());}
        assertNull(tag("accent-swatch-10"));
        EditText hex=tag("accent-hex");assertEquals(View.GONE,hex.getVisibility());
        ViewGroup parent=(ViewGroup)hex.getParent();assertSame(hex,parent.getChildAt(parent.getChildCount()-1));
        assertNotNull(tag("accent-color-pad"));assertNotNull(tag("accent-hue"));
        String preview=System.getProperty("accent.picker.preview");
        if(preview!=null && android.os.Build.VERSION.SDK_INT==37) {
            View decor=dialog.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1400,View.MeasureSpec.AT_MOST));
            decor.layout(0,0,decor.getMeasuredWidth(),decor.getMeasuredHeight());
            Bitmap pixels=Bitmap.createBitmap(decor.getWidth(),decor.getHeight(),Bitmap.Config.ARGB_8888);decor.draw(new Canvas(pixels));
            try(var out=new java.io.FileOutputStream(preview)){pixels.compress(Bitmap.CompressFormat.PNG,100,out);}catch(java.io.IOException exception){throw new AssertionError(exception);}
        }
    }
    private void clickDialog(int which) {
        dialog.getButton(which).performClick();Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
    }
    @Test public void palettePreviewsWithoutSavingAndCancelKeepsOldColor() {
        tag("accent-swatch-8").performClick();
        assertEquals("patched",Settings.ACCENT_COLOR.get());
        assertEquals("#8B5CF6",((EditText)tag("accent-hex")).getText().toString());
        clickDialog(AlertDialog.BUTTON_NEGATIVE);assertEquals("patched",Settings.ACCENT_COLOR.get());
    }
    @Test public void applyPaletteSavesAndReopeningRestoresSelection() {
        tag("accent-swatch-9").performClick();clickDialog(AlertDialog.BUTTON_POSITIVE);
        assertEquals("#EC4899",Settings.ACCENT_COLOR.get());
        row.showDialog(null);dialog=(AlertDialog)row.getDialog();assertTrue(tag("accent-swatch-9").isSelected());
    }
    private void touchPad(float x,float y) {
        View pad=tag("accent-color-pad");pad.layout(0,0,300,170);
        long now=android.os.SystemClock.uptimeMillis();
        MotionEvent down=MotionEvent.obtain(now,now,MotionEvent.ACTION_DOWN,x,y,0);pad.dispatchTouchEvent(down);down.recycle();
        MotionEvent up=MotionEvent.obtain(now,now,MotionEvent.ACTION_UP,x,y,0);pad.dispatchTouchEvent(up);up.recycle();
    }
    @Test public void draggingSelectsArbitraryColorAndOnlyApplyPersistsIt() {
        tag("accent-swatch-7").performClick();touchPad(180,60);
        String picked=((EditText)tag("accent-hex")).getText().toString();
        assertNotEquals("#2D7FF9",picked);assertEquals("patched",Settings.ACCENT_COLOR.get());
        clickDialog(AlertDialog.BUTTON_POSITIVE);assertEquals("custom",Settings.ACCENT_COLOR.get());
        assertEquals(picked,Settings.ACCENT_CUSTOM_COLOR.get());
    }
    @Test public void hueCanChangeWithKeyboardAndSurvivesBlackEdge() {
        tag("accent-swatch-7").performClick();touchPad(290,170);
        SeekBar hue=tag("accent-hue");hue.setProgress(200);
        // Physical keyboard adjustments are real user progress changes, unlike setProgress.
        hue.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT));
        int chosenHue=hue.getProgress();assertTrue(chosenHue>200);
        touchPad(290,60);assertEquals(chosenHue,hue.getProgress());
    }
    @Test public void optionalHexRejectsInvalidInputAndPaletteRecoversIt() {
        tag("accent-enter-hex").performClick();EditText hex=tag("accent-hex");assertEquals(View.VISIBLE,hex.getVisibility());
        hex.setText("oops");assertFalse(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
        tag("accent-swatch-3").performClick();assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
        hex.setText("#123456");assertTrue(dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled());
        clickDialog(AlertDialog.BUTTON_POSITIVE);assertEquals("custom",Settings.ACCENT_COLOR.get());assertEquals("#123456",Settings.ACCENT_CUSTOM_COLOR.get());
    }
    @Test public void wallpaperIsUnavailableBeforeAndroid12() {
        assertEquals(android.os.Build.VERSION.SDK_INT>=31,tag("accent-wallpaper").isEnabled());
    }
}
