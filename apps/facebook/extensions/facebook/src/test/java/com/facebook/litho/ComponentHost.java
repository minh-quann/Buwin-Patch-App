package com.facebook.litho;

import android.content.Context;
import android.widget.FrameLayout;

/** Stands in for Litho's host view, whose name Redex keeps. */
public class ComponentHost extends FrameLayout {
    public final java.util.ArrayList<android.graphics.drawable.Drawable> mountedDrawables = new java.util.ArrayList<>();
    public java.util.ArrayList<android.graphics.drawable.Drawable> A0X() { return mountedDrawables; }
    public ComponentHost(Context context) {
        super(context);
    }
}
