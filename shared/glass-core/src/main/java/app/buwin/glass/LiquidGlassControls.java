package app.buwin.glass;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Populate a host settings page without taking ownership of its activity or theme. */
public final class LiquidGlassControls {
    private LiquidGlassControls() {}

    public static void add(LinearLayout parent, Runnable changed, LiquidGlass.Control... controls) {
        addStyled(parent, 0xff526779, 0xff065a84, changed, controls);
    }

    public static void addStyled(LinearLayout parent, int labelColor, int accentColor, Runnable changed, LiquidGlass.Control... controls) {
        Context context = parent.getContext();
        SharedPreferences settings = LiquidGlass.preferences(context);
        SharedPreferences wetype = context.getSharedPreferences("wetype_settings", Context.MODE_MULTI_PROCESS);
        for (LiquidGlass.Control control : controls.length == 0 ? LiquidGlass.Control.values() : controls) {
            TextView label = new TextView(context);
            label.setTextColor(labelColor);
            label.setTextSize(13);
            label.setPadding(0, dp(context, 8), 0, dp(context, 2));

            SeekBar slider = new SeekBar(context);
            slider.setMax(control.max);
            int current;
            if (control == LiquidGlass.Control.CORNER) {
                current = wetype.getInt("corner_radius", settings.getInt(control.name(), control.initial));
            } else if (control == LiquidGlass.Control.BLUR) {
                current = settings.getInt(control.name(), control.initial);
            } else {
                current = settings.getInt(control.name(), control.initial);
            }
            slider.setProgress(current);
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                ColorStateList tint = ColorStateList.valueOf(accentColor);
                slider.setProgressTintList(tint);
                slider.setThumbTintList(tint);
            }
            label.setText(label(control, slider.getProgress()));
            slider.setContentDescription(control.label);
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
                @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                    label.setText(label(control, value));
                    if (fromUser) {
                        settings.edit().putInt(control.name(), value).apply();
                        if (control == LiquidGlass.Control.CORNER) {
                            wetype.edit().putInt("corner_radius", value).apply();
                        } else if (control == LiquidGlass.Control.BLUR) {
                            wetype.edit().putInt("blur_radius", value * 4).apply();
                        }
                        changed.run();
                    }
                }
            });
            parent.addView(label);
            parent.addView(slider);
        }
    }

    private static String label(LiquidGlass.Control control, int value) {
        return control.label + " · " + value + (control == LiquidGlass.Control.DISPERSION ? "%" : " dp");
    }

    public static void restoreDefaults(Context context) {
        SharedPreferences.Editor edit = LiquidGlass.preferences(context).edit();
        for (LiquidGlass.Control control : LiquidGlass.Control.values()) edit.remove(control.name());
        edit.apply();
        context.getSharedPreferences("wetype_settings", Context.MODE_MULTI_PROCESS).edit()
            .putInt("corner_radius", 28)
            .putInt("blur_radius", 60)
            .apply();
    }

    public static void restoreDefaults(LinearLayout parent) {
        restoreDefaults(parent.getContext());
    }

    private static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
