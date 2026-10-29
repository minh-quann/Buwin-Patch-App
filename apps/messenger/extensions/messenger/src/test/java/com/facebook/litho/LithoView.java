package com.facebook.litho;
public class LithoView extends android.widget.LinearLayout {
    // Reproduce the real ComponentHost -> sparse store -> mount item -> Drawable
    // structure. Clickable child ImageViews deliberately own no drawable.
    private final MountStore drawableItems = new MountStore();
    private static final class MountStore { private Object[] values = new Object[0]; }
    private static final class MountItem {
        private final Object content;
        MountItem(Object content) { this.content=content; }
    }
    public LithoView(android.content.Context context) { super(context); setOrientation(HORIZONTAL); }
    public void mountDrawables(android.graphics.drawable.Drawable... drawables) {
        drawableItems.values=new Object[drawables.length+4];
        for(int i=0;i<drawables.length;i++) {
            drawableItems.values[i]=new MountItem(drawables[i]);drawables[i].setCallback(this);
        }
        invalidate();
    }
}
