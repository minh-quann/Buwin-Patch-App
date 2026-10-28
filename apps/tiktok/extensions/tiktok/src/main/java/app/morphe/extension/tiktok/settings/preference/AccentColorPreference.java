package app.morphe.extension.tiktok.settings.preference;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.preference.DialogPreference;
import android.text.*;
import android.view.*;
import android.widget.*;
import app.morphe.extension.tiktok.settings.L10n;
import app.morphe.extension.tiktok.settings.Settings;
import app.morphe.extension.tiktok.theme.RuntimeAccent;
import java.util.Locale;

/** Visual color selection; edits stay local until Apply, including drags and optional HEX. */
@SuppressWarnings("deprecation")
public final class AccentColorPreference extends DialogPreference {
    private static final int[] COLORS = {0xfffe2c55,0xfff44336,0xfff26411,0xffffc107,0xff1da153,
            0xff0f9e8e,0xff00bcd4,0xff2d7ff9,0xff8b5cf6,0xffec4899};
    private static final String[] NAMES = {"TikTok original","Red","Orange","Yellow","Green",
            "Teal","Cyan","Blue","Purple","Pink"};
    private String draftMode;
    private int draftColor;
    private ColorPad pad;
    private SeekBar hue;
    private TextView preview;
    private EditText hex;
    private boolean updating;
    private final java.util.List<Button> swatches = new java.util.ArrayList<>();

    public AccentColorPreference(Context context) {
        super(context);
        setKey(Settings.ACCENT_COLOR.key);
        setPersistent(false);
        setTitle(t("Accent color"));
        setDialogTitle(t("Accent color"));
        setPositiveButtonText(t("Apply"));
        setNegativeButtonText(t("Cancel"));
        summary();
    }
    private String t(String text) { return L10n.t(getContext(),text); }
    private int dp(float value) { return Math.round(getContext().getResources().getDisplayMetrics().density*value); }
    private static String code(int color) { return String.format(Locale.ROOT,"#%06X",color & 0xffffff); }
    private void summary() {
        String mode=Settings.ACCENT_COLOR.get();
        String name="patched".equals(mode)?t("Use patched colors"):
                "wallpaper".equals(mode)?t("Follow the wallpaper"):t("Custom color");
        for(int i=0;i<COLORS.length;i++)if(code(COLORS[i]).equalsIgnoreCase(mode))name=t(NAMES[i]);
        setSummary(name+"\n"+t("Choose a color or drag to adjust it. Applies to native accent colors and the active Liquid Glass icon. Reopen other pages or restart TikTok to refresh cached colors."));
    }
    @Override protected void onBindView(View view) {
        summary();super.onBindView(view);
        app.morphe.extension.tiktok.Utils.setTitleAndSummaryColor(view);
    }
    private TextView label(String text) {
        TextView view=new TextView(getContext());view.setText(t(text));view.setTextColor(SettingsUi.textPrimary());
        view.setTextSize(14);view.setPadding(0,dp(10),0,dp(6));return view;
    }
    private Button button(String text) {
        Button view=new Button(getContext());view.setText(t(text));view.setTextColor(SettingsUi.textPrimary());
        view.setTextSize(13);view.setAllCaps(false);return view;
    }
    @Override protected void onPrepareDialogBuilder(AlertDialog.Builder builder) {
        super.onPrepareDialogBuilder(builder);
        draftMode=Settings.ACCENT_COLOR.get();
        Integer selected=RuntimeAccent.selected(getContext());
        String saved=Settings.ACCENT_CUSTOM_COLOR.get();
        draftColor=selected!=null?selected:RuntimeAccent.validCustom(saved)?Color.parseColor(saved.trim()):COLORS[0];
        swatches.clear();
        LinearLayout content=new LinearLayout(getContext());content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20),dp(4),dp(20),dp(12));
        content.addView(label("Main colors"));
        for(int row=0;row<2;row++) {
            LinearLayout line=new LinearLayout(getContext());
            for(int col=0;col<5;col++) {
                int index=row*5+col;
                Button swatch=button("");swatch.setTag("accent-swatch-"+index);
                swatch.setContentDescription(t(NAMES[index]));swatch.setMinWidth(0);swatch.setMinimumWidth(0);
                swatch.setPadding(0,0,0,0);
                GradientDrawable background=new GradientDrawable();background.setColor(COLORS[index]);background.setCornerRadius(dp(16));
                background.setStroke(dp(1),0x66808080);swatch.setBackground(background);
                LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,dp(48),1);size.setMargins(dp(3),dp(3),dp(3),dp(3));
                line.addView(swatch,size);swatches.add(swatch);
                swatch.setOnClickListener(v->choose(COLORS[index],code(COLORS[index])));
            }
            content.addView(line);
        }
        content.addView(label("Drag to choose a color"));
        pad=new ColorPad(getContext());pad.setTag("accent-color-pad");
        content.addView(pad,new LinearLayout.LayoutParams(-1,dp(170)));
        hue=new SeekBar(getContext());hue.setTag("accent-hue");hue.setMax(360);hue.setContentDescription(t("Hue"));
        GradientDrawable rainbow=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                new int[]{Color.RED,Color.YELLOW,Color.GREEN,Color.CYAN,Color.BLUE,Color.MAGENTA,Color.RED});
        rainbow.setCornerRadius(dp(8));hue.setProgressDrawable(rainbow);hue.setSplitTrack(false);
        GradientDrawable thumb=new GradientDrawable();thumb.setShape(GradientDrawable.OVAL);thumb.setColor(Color.WHITE);
        thumb.setStroke(dp(2),Color.DKGRAY);thumb.setSize(dp(22),dp(22));hue.setThumb(thumb);
        content.addView(hue,new LinearLayout.LayoutParams(-1,dp(48)));
        preview=label("");preview.setTag("accent-preview");preview.setGravity(Gravity.CENTER);
        content.addView(preview,new LinearLayout.LayoutParams(-1,dp(48)));
        hue.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar,int progress,boolean fromUser) {
                if(fromUser) { pad.hsv[0]=progress;chooseFromPad(); }
            }
            public void onStartTrackingTouch(SeekBar bar) { }
            public void onStopTrackingTouch(SeekBar bar) { }
        });
        Button wallpaper=button("Follow the wallpaper");wallpaper.setTag("accent-wallpaper");
        wallpaper.setEnabled(android.os.Build.VERSION.SDK_INT>=31);
        wallpaper.setOnClickListener(v->{draftMode="wallpaper";refresh();});content.addView(wallpaper);
        Button patched=button("Use patched colors");patched.setTag("accent-patched");
        patched.setOnClickListener(v->{draftMode="patched";refresh();});content.addView(patched);
        // HEX is last and collapsed; selecting/dragging never requires opening a keyboard.
        Button enter=button("Enter HEX code (optional)");enter.setTag("accent-enter-hex");content.addView(enter);
        hex=new EditText(getContext());hex.setTag("accent-hex");hex.setSingleLine(true);hex.setTextColor(SettingsUi.textPrimary());
        hex.setHint("#RRGGBB");hex.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setVisibility(View.GONE);content.addView(hex);
        enter.setOnClickListener(v->{hex.setVisibility(hex.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);validateButton();});
        hex.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence text,int start,int count,int after) { }
            public void onTextChanged(CharSequence text,int start,int before,int count) {
                if(updating)return;
                if(RuntimeAccent.validCustom(text.toString()))choose(Color.parseColor(text.toString().trim()),"custom");
                else hex.setError(t("Enter six hexadecimal digits, for example #2D7FF9."));
                validateButton();
            }
            public void afterTextChanged(Editable text) { }
        });
        refresh();
        ScrollView scroll=new ScrollView(getContext());scroll.setFillViewport(false);scroll.addView(content);builder.setView(scroll);
    }
    private void choose(int color,String mode) { draftColor=color;draftMode=mode;refresh(); }
    private void chooseFromPad() { draftColor=Color.HSVToColor(pad.hsv);draftMode="custom";refresh(false); }
    private void refresh() {refresh(true);}
    private void refresh(boolean resetHsv) {
        updating=true;
        try {
            if(resetHsv)Color.colorToHSV(draftColor,pad.hsv);pad.invalidate();hue.setProgress(Math.round(pad.hsv[0]));
            hex.setText(code(draftColor));hex.setError(null);
            Integer current="wallpaper".equals(draftMode)?wallpaperColor():"patched".equals(draftMode)?null:draftColor;
            int shown=current==null?SettingsUi.accent():current;
            GradientDrawable background=new GradientDrawable();background.setColor(shown);background.setCornerRadius(dp(12));
            preview.setBackground(background);preview.setPadding(dp(8),0,dp(8),0);
            preview.setText("patched".equals(draftMode)?t("Use patched colors"):"wallpaper".equals(draftMode)?t("Follow the wallpaper"):t("Preview"));
            preview.setTextColor(androidx.core.graphics.ColorUtils.calculateLuminance(shown)>.4?Color.BLACK:Color.WHITE);
            preview.setContentDescription(t("Preview")+" "+code(shown));
            for(int i=0;i<swatches.size();i++) {
                boolean selected=current!=null && current==COLORS[i] && !"wallpaper".equals(draftMode);
                Button swatch=swatches.get(i);swatch.setText(selected?"✓":"");swatch.setSelected(selected);
                swatch.setTextColor(androidx.core.graphics.ColorUtils.calculateLuminance(COLORS[i])>.4?Color.BLACK:Color.WHITE);
            }
        } finally {updating=false;}
        validateButton();
    }
    private Integer wallpaperColor() { return android.os.Build.VERSION.SDK_INT>=31?getContext().getColor(android.R.color.system_accent1_500):null; }
    private void validateButton() {
        if(getDialog() instanceof AlertDialog dialog && dialog.getButton(AlertDialog.BUTTON_POSITIVE)!=null)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(hex.getVisibility()!=View.VISIBLE || RuntimeAccent.validCustom(hex.getText().toString()));
    }
    @Override protected void showDialog(Bundle state) {
        super.showDialog(state);
        SettingsUi.styleStandardAlertDialog((AlertDialog)getDialog());
        View decor=getDialog().getWindow().getDecorView();
        for(String tag:new String[]{"accent-wallpaper","accent-patched","accent-enter-hex"})
            SettingsUi.styleActionButton(decor.findViewWithTag(tag),false);
        refresh();
    }
    @Override protected void onDialogClosed(boolean positive) {
        if(positive && callChangeListener(draftMode)) {
            if("custom".equals(draftMode))Settings.ACCENT_CUSTOM_COLOR.save(code(draftColor));
            Settings.ACCENT_COLOR.save(draftMode);summary();notifyChanged();
        }
        pad=null;hue=null;preview=null;hex=null;swatches.clear();
    }
    private final class ColorPad extends View {
        final float[] hsv=new float[3];
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        ColorPad(Context context) {super(context);setFocusable(true);setContentDescription(t("Color saturation and brightness. Drag to choose a color."));}
        @Override protected void onDraw(Canvas canvas) {
            float inset=dp(10),width=getWidth()-2*inset,height=getHeight()-2*inset;
            if(width<=0 || height<=0)return;
            paint.setShader(new ComposeShader(new LinearGradient(inset,0,inset+width,0,Color.WHITE,
                    Color.HSVToColor(new float[]{hsv[0],1,1}),Shader.TileMode.CLAMP),
                    new LinearGradient(0,inset,0,inset+height,Color.WHITE,Color.BLACK,Shader.TileMode.CLAMP),PorterDuff.Mode.MULTIPLY));
            canvas.drawRect(inset,inset,inset+width,inset+height,paint);paint.setShader(null);
            float x=inset+hsv[1]*width,y=inset+(1-hsv[2])*height;
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(4));paint.setColor(Color.BLACK);canvas.drawCircle(x,y,dp(7),paint);
            paint.setStrokeWidth(dp(2));paint.setColor(Color.WHITE);canvas.drawCircle(x,y,dp(7),paint);paint.setStyle(Paint.Style.FILL);
        }
        @Override public boolean onTouchEvent(MotionEvent event) {
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_CANCEL) {getParent().requestDisallowInterceptTouchEvent(false);return true;}
            if(action!=MotionEvent.ACTION_DOWN && action!=MotionEvent.ACTION_MOVE && action!=MotionEvent.ACTION_UP)return false;
            getParent().requestDisallowInterceptTouchEvent(action!=MotionEvent.ACTION_UP);
            float inset=dp(10);
            hsv[1]=Math.max(0,Math.min(1,(event.getX()-inset)/Math.max(1,getWidth()-2*inset)));
            hsv[2]=1-Math.max(0,Math.min(1,(event.getY()-inset)/Math.max(1,getHeight()-2*inset)));
            chooseFromPad();
            if(action==MotionEvent.ACTION_UP)performClick();return true;
        }
        @Override public boolean performClick() {super.performClick();return true;}
        @Override public boolean onKeyDown(int key,KeyEvent event) {
            switch(key) {
                case KeyEvent.KEYCODE_DPAD_LEFT -> hsv[1]=Math.max(0,hsv[1]-.02f);
                case KeyEvent.KEYCODE_DPAD_RIGHT -> hsv[1]=Math.min(1,hsv[1]+.02f);
                case KeyEvent.KEYCODE_DPAD_UP -> hsv[2]=Math.min(1,hsv[2]+.02f);
                case KeyEvent.KEYCODE_DPAD_DOWN -> hsv[2]=Math.max(0,hsv[2]-.02f);
                default -> {return super.onKeyDown(key,event);}
            }
            chooseFromPad();return true;
        }
    }
}
