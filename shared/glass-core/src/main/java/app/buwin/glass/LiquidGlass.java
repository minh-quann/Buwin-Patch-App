package app.buwin.glass;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Matrix;
import android.graphics.Path;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.view.View;

/** Rounded liquid lens over an explicit image source. All settings are in dp except dispersion. */
public final class LiquidGlass extends View {
    public enum Control {
        CORNER("Bo góc", 26, 64),
        BLUR("Bán kính làm mờ", 5, 24),
        HEIGHT("Chiều cao vùng khúc xạ", 16, 48),
        AMOUNT("Độ khúc xạ", 22, 64),
        DISPERSION("Tán sắc màu", 12, 100);

        public final String label;
        public final int initial, max;
        Control(String label, int initial, int max) {
            this.label = label;
            this.initial = initial;
            this.max = max;
        }
    }

    private final SharedPreferences settings;
    private final Paint backdropPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix transform = new Matrix();
    private final Path outline = new Path();
    private final RuntimeShader lens, dispersedLens, highlight;
    private final RenderNode backdropNode;
    private Bitmap bitmap;
    private BitmapShader sampler;
    private int width, height, displayWidth, displayHeight;
    private boolean preview;
    private View backdropAnchor;
    private int nativeCorner = -1, nativeBlur = -1;
    private final int[] location = new int[2];
    private final float[] effect = new float[7];

    public LiquidGlass(Context context) {
        super(context);
        settings = preferences(context);
        RuntimeShader[] shaders = android.os.Build.VERSION.SDK_INT >= 33 ? createShaders() : null;
        lens = shaders == null ? null : shaders[0];
        dispersedLens = shaders == null ? null : shaders[1];
        highlight = shaders == null ? null : shaders[2];
        backdropNode = lens == null ? null : new RenderNode("Buwin Kyant backdrop");
        edgePaint.setStyle(Paint.Style.STROKE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private static RuntimeShader[] createShaders() {
        try {
            return new RuntimeShader[]{new RuntimeShader(KyantLensShaders.LENS),
                new RuntimeShader(KyantLensShaders.DISPERSION), new RuntimeShader(KyantLensShaders.HIGHLIGHT)};
        } catch (IllegalArgumentException error) {
            android.util.Log.e("BuwinGlass", "Cannot compile Kyant liquid lens", error);
            return null;
        }
    }

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("buwin_liquid_glass", Context.MODE_MULTI_PROCESS);
    }

    public static boolean refractionEnabled(Context context) {
        return preferences(context).getBoolean("refraction_enabled", false);
    }

    public void setBackdropAnchor(View anchor) {
        backdropAnchor = anchor;
    }

    public void setAppearance(int cornerDp, int blurPx) {
        nativeCorner = Math.max(0, Math.min(56, cornerDp));
        nativeBlur = Math.max(0, Math.min(100, blurPx));
        invalidate();
    }

    public boolean available() { return lens != null; }

    public void backdrop(Bitmap frame, int width, int height, int displayWidth, int displayHeight, boolean preview) {
        if (frame != bitmap) {
            sampler = frame == null ? null : new BitmapShader(frame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            if (sampler != null && android.os.Build.VERSION.SDK_INT >= 33) {
                sampler.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
            }
            backdropPaint.setShader(sampler);
            if (frame == null && backdropNode != null) backdropNode.discardDisplayList();
        }
        bitmap = frame;
        this.width = width;
        this.height = height;
        this.displayWidth = displayWidth;
        this.displayHeight = displayHeight;
        this.preview = preview;
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        if (sampler == null) return;
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;

        if (backdropAnchor != null) {
            backdropAnchor.getLocationOnScreen(location);
            int[] thisLoc = new int[2];
            getLocationOnScreen(thisLoc);
            transform.setScale((float) (preview ? backdropAnchor.getWidth() : displayWidth) / width,
                (float) (preview ? backdropAnchor.getHeight() : displayHeight) / height);
            transform.postTranslate(location[0] - thisLoc[0], location[1] - thisLoc[1]);
        } else {
            if (!preview) getLocationOnScreen(location);
            transform.setScale((float) (preview ? w : displayWidth) / width,
                (float) (preview ? h : displayHeight) / height);
            if (!preview) transform.postTranslate(-location[0], -location[1]);
        }
        sampler.setLocalMatrix(transform);

        float density = getResources().getDisplayMetrics().density;
        float corner = Math.min((nativeCorner >= 0 ? nativeCorner : value(Control.CORNER)) * density, Math.min(w, h) / 2f);
        float blur = nativeBlur >= 0 ? nativeBlur : value(Control.BLUR) * density;
        float height = value(Control.HEIGHT) * density;
        float amount = value(Control.AMOUNT) * density;
        float dispersion = value(Control.DISPERSION) / 100f;

        outline.rewind();
        outline.addRoundRect(0, 0, w, h, corner, corner, Path.Direction.CW);
        boolean dark = (getResources().getConfiguration().uiMode & 48) == 32;

        if (lens != null && backdropNode != null && canvas.isHardwareAccelerated()) {
            updateEffect(w, h, corner, blur, height, amount, dispersion);
            android.graphics.RecordingCanvas recording = backdropNode.beginRecording(w, h);
            recording.drawRect(0, 0, w, h, backdropPaint);
            backdropNode.endRecording();

            canvas.save();
            canvas.clipPath(outline);
            canvas.drawRenderNode(backdropNode);
            canvas.drawColor(dark ? 0x26000000 : 0x26ffffff);
            canvas.drawPath(outline, edgePaint);
            canvas.restore();
        } else {
            canvas.save();
            canvas.clipPath(outline);
            canvas.drawRect(0, 0, w, h, backdropPaint);
            canvas.drawColor(dark ? 0x33000000 : 0x33ffffff);
            edgePaint.setColor(dark ? 0x44ffffff : 0x22000000);
            edgePaint.setStrokeWidth(2 * density);
            canvas.drawPath(outline, edgePaint);
            canvas.restore();
        }
    }

    private void updateEffect(int w, int h, float corner, float blur, float height, float amount, float dispersion) {
        if (effect[0] == w && effect[1] == h && effect[2] == corner && effect[3] == blur
            && effect[4] == height && effect[5] == amount && effect[6] == dispersion) return;
        effect[0] = w;
        effect[1] = h;
        effect[2] = corner;
        effect[3] = blur;
        effect[4] = height;
        effect[5] = amount;
        effect[6] = dispersion;
        outline.rewind();
        outline.addRoundRect(0, 0, w, h, corner, corner, Path.Direction.CW);
        backdropNode.setPosition(0, 0, w, h);
        RenderEffect chain = blur > 0 ? RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP) : null;
        if (height > 0 && amount > 0) {
            RuntimeShader shader = dispersion > 0 ? dispersedLens : lens;
            shader.setFloatUniform("size", w, h);
            shader.setFloatUniform("offset", 0f, 0f);
            shader.setFloatUniform("cornerRadii", corner, corner, corner, corner);
            shader.setFloatUniform("refractionHeight", height);
            shader.setFloatUniform("refractionAmount", -amount);
            shader.setFloatUniform("depthEffect", 0f);
            if (dispersion > 0) shader.setFloatUniform("chromaticAberration", dispersion);
            RenderEffect refraction = RenderEffect.createRuntimeShaderEffect(shader, "content");
            chain = chain == null ? refraction : RenderEffect.createChainEffect(refraction, chain);
        }
        backdropNode.setRenderEffect(chain);

        highlight.setFloatUniform("size", w, h);
        highlight.setFloatUniform("cornerRadii", corner, corner, corner, corner);
        highlight.setColorUniform("color", 0xaaffffff);
        highlight.setFloatUniform("angle", (float) (Math.PI / 4));
        highlight.setFloatUniform("falloff", 3f);
        edgePaint.setStrokeWidth(2 * getResources().getDisplayMetrics().density);
        edgePaint.setShader(highlight);
    }

    private int value(Control control) {
        return Math.max(0, Math.min(control.max, settings.getInt(control.name(), control.initial)));
    }
}
