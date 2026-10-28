package app.hushmessenger.extension.navigation;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.AbsListView;
import android.widget.ScrollView;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.ArrayDeque;

/** Messenger's content and tab row are siblings in a vertical LinearLayout. Extend only
 * that content behind the row; never scale a SurfaceView, TextureView, text or the Activity. */
public final class NativeGlassViewport {
    private WeakReference<View> content = new WeakReference<>(null);
    private int nativeMargin, appliedMargin, nativeHeight, appliedHeight;
    private final ArrayList<ScrollState> scrolls = new ArrayList<>();

    public void update(View bar) {
        if (!(bar.getParent() instanceof LinearLayout parent)
                || parent.getOrientation() != LinearLayout.VERTICAL) return;
        int index = parent.indexOfChild(bar);
        if (index < 1) return;
        View page = parent.getChildAt(index - 1);
        if (!(page.getLayoutParams() instanceof ViewGroup.MarginLayoutParams params)) return;
        if (content.get() != page) {
            restore(); content = new WeakReference<>(page);
            nativeMargin = appliedMargin = params.bottomMargin;
            nativeHeight = appliedHeight = params.height;
        }
        if (params.bottomMargin != appliedMargin) nativeMargin = params.bottomMargin;
        if (params.height != appliedHeight) nativeHeight = params.height;
        int reserve = Math.max(bar.getHeight(), Math.round(80 * bar.getResources().getDisplayMetrics().density));
        appliedMargin = nativeMargin - reserve;
        // A 0dp weighted LinearLayout child ignores a negative margin in its first
        // measure pass. Give it the reserve as its base height so it actually fills
        // behind the row, while the negative margin keeps the tabs at the same Y.
        appliedHeight = nativeHeight >= 0 ? nativeHeight + reserve : nativeHeight;
        if (params.bottomMargin != appliedMargin || params.height != appliedHeight) {
            params.bottomMargin = appliedMargin; params.height = appliedHeight; page.setLayoutParams(params);
        }
        ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(page);
        int budget = 1600;
        while (!queue.isEmpty() && budget-- > 0) {
            View view = queue.removeFirst();
            if (view.getVisibility() != View.VISIBLE) continue;
            if (view instanceof ViewGroup group) {
                boolean scroll = view instanceof AbsListView || view instanceof ScrollView;
                for (Class<?> cls=view.getClass(); cls!=null && !scroll; cls=cls.getSuperclass()) {
                    String name=cls.getName();
                    scroll=name.equals("androidx.recyclerview.widget.RecyclerView") || name.equals("androidx.core.widget.NestedScrollView");
                }
                if (scroll) {
                    ScrollState state=null;
                    for (ScrollState existing:scrolls) if (existing.view.get()==group) { state=existing; break; }
                    if (state==null) { state=new ScrollState(group); scrolls.add(state); }
                    state.apply(reserve);
                } else for (int i=0;i<group.getChildCount();i++) queue.add(group.getChildAt(i));
            }
        }
    }
    /** Window coordinates to the native content for gestures outside the capsule. */
    public boolean dispatchTouch(android.view.MotionEvent event) {
        View page=content.get(); if(page==null || !page.isShown())return false;
        int[] at=new int[2];page.getLocationInWindow(at);
        android.view.MotionEvent copy=android.view.MotionEvent.obtain(event);
        try { copy.offsetLocation(-at[0],-at[1]); return page.dispatchTouchEvent(copy); }
        finally { copy.recycle(); }
    }
    public View contentView() { return content.get(); }
    public void restore() {
        View page=content.get();
        if (page!=null && page.getLayoutParams() instanceof ViewGroup.MarginLayoutParams params) {
            if (params.bottomMargin==appliedMargin) params.bottomMargin=nativeMargin;
            if (params.height==appliedHeight) params.height=nativeHeight;
            page.setLayoutParams(params);
        }
        for (ScrollState state:scrolls) state.restore();
        scrolls.clear(); content.clear();
    }
    private static final class ScrollState {
        final WeakReference<ViewGroup> view;
        final boolean clip;
        int nativePadding, applied;
        ScrollState(ViewGroup target) { view=new WeakReference<>(target); clip=target.getClipToPadding(); nativePadding=applied=target.getPaddingBottom(); }
        void apply(int reserve) {
            ViewGroup target=view.get(); if(target==null)return;
            if(target.getPaddingBottom()!=applied)nativePadding=target.getPaddingBottom();
            applied=nativePadding+reserve;
            if(target.getPaddingBottom()!=applied)target.setPadding(target.getPaddingLeft(),target.getPaddingTop(),target.getPaddingRight(),applied);
            if(target.getClipToPadding())target.setClipToPadding(false);
        }
        void restore() {
            ViewGroup target=view.get();if(target==null)return;
            if(target.getPaddingBottom()==applied)target.setPadding(target.getPaddingLeft(),target.getPaddingTop(),target.getPaddingRight(),nativePadding);
            target.setClipToPadding(clip);
        }
    }
}
