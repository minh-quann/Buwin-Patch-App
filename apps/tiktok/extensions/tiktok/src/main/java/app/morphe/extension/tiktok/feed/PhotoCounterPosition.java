/* Copyright 2026 Buwin contributors. */
package app.morphe.extension.tiktok.feed;

import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import app.morphe.extension.shared.ResourceIdCache;
import app.morphe.extension.shared.settings.BuwinPause;
import app.morphe.extension.tiktok.settings.SettingsStatus;

/** Keeps the native photo-number badge below the actual header, without moving photo content. */
public final class PhotoCounterPosition {
    private PhotoCounterPosition() { }
    private static final ResourceIdCache IDS=new ResourceIdCache();
    private static final Map<View,Binding> ROOTS=new WeakHashMap<>();
    // PhotoNumIndicatorAssem.onViewCreated / onViewAttached and its 0EFk layout listener,
    // read from 47.4.3: r_m is the number badge, uwq/j1z are its native header anchors.
    private static final String COUNTER="47.4.3:r_m";
    private static final String[] HEADERS={"47.4.3:uwq","47.4.3:j1z"};

    public static void apply(View root) {
        if(root==null)return;
        Binding binding=ROOTS.get(root);
        if(!SettingsStatus.videoOverlaysEnabled || BuwinPause.isPaused()) {
            if(binding!=null)binding.restore();return;
        }
        int id=id(root,COUNTER),cellId=id(root,"view_rootview");
        if(id==0 || cellId==0 || root.findViewById(id)==null) {
            if(binding!=null)binding.restore();return;
        }
        if(binding==null) {binding=new Binding(root);ROOTS.put(root,binding);root.addOnAttachStateChangeListener(binding);}
        binding.cellId=cellId;
        binding.headers=java.util.List.of(new WeakReference<>(header(root,HEADERS[0])),new WeakReference<>(header(root,HEADERS[1])));
        binding.collect(root,id);
        binding.watch();binding.onPreDraw();
    }
    private static int id(View root,String name) {
        return IDS.resolve(root.getResources(),root.getContext().getPackageName(),name,false);
    }
    private static View header(View root,String name) {
        int id=id(root,name);return id==0?null:root.findViewById(id);
    }
    private static final class Position {
        float base,last;
        Position(View view){base=last=view.getTranslationY();}
        void move(View view,float extra) {
            float current=view.getTranslationY();
            if(current!=last)base=current; // Adopt native animations/rebinds, never accumulate our shift.
            float wanted=base+extra;
            if(current!=wanted)view.setTranslationY(wanted);
            last=wanted;
        }
        void restore(View view) {if(view.getTranslationY()==last && last!=base)view.setTranslationY(base);last=base;}
    }
    private static final class Binding implements ViewTreeObserver.OnPreDrawListener,View.OnAttachStateChangeListener {
        final WeakReference<View> root;
        final Map<View,Position> counters=new WeakHashMap<>();
        java.util.List<WeakReference<View>> headers=java.util.List.of();
        final int[] headerAt=new int[2],originAt=new int[2];
        int cellId;
        ViewTreeObserver observer;
        Binding(View root){this.root=new WeakReference<>(root);}
        void collect(View view,int id) {
            if(view.getId()==id)counters.computeIfAbsent(view,Position::new);
            if(view instanceof ViewGroup group)for(int i=0;i<group.getChildCount();i++)collect(group.getChildAt(i),id);
        }
        void watch() {
            View view=root.get();
            if(observer==null && !counters.isEmpty() && view!=null && view.isAttachedToWindow()) {
                observer=view.getViewTreeObserver();observer.addOnPreDrawListener(this);
            }
        }
        void unwatch(){if(observer!=null && observer.isAlive())observer.removeOnPreDrawListener(this);observer=null;}
        void restore(){counters.forEach((view,state)->state.restore(view));counters.clear();unwatch();}
        public void onViewAttachedToWindow(View view){watch();}
        public void onViewDetachedFromWindow(View view){restore();}
        public boolean onPreDraw() {
            if(!SettingsStatus.videoOverlaysEnabled || BuwinPause.isPaused()){restore();return true;}
            View activeHeader=null;
            for(WeakReference<View> ref:headers) {
                View candidate=ref.get();
                if(candidate!=null && candidate.isShown() && candidate.getHeight()>0) {activeHeader=candidate;break;}
            }
            View owner=root.get();
            if(owner==null)return true;
            if(activeHeader!=null)activeHeader.getLocationInWindow(headerAt);
            float gap=12*owner.getResources().getDisplayMetrics().density;
            var iterator=counters.entrySet().iterator();
            while(iterator.hasNext()) {
                var entry=iterator.next();View counter=entry.getKey();Position state=entry.getValue();
                if(!counter.isAttachedToWindow() || counter.getRootView()!=owner.getRootView()) {state.restore(counter);iterator.remove();continue;}
                View cell=cell(counter,cellId);
                if(activeHeader==null || cell==null || !(cell.getParent() instanceof View pager) || !counter.isShown()) {state.restore(counter);continue;}
                // The cell's own top/translation can belong to a preloaded or scrolling page.
                // Its pager is the fixed origin, so the badge travels WITH the cell during a swipe.
                pager.getLocationInWindow(originAt);
                float safeTop=headerAt[1]+activeHeader.getHeight()-originAt[1]+gap;
                if(counter.getTranslationY()!=state.last)state.base=counter.getTranslationY();
                float localTop=topInCell(counter,cell,state.base);
                state.move(counter,Math.max(0,safeTop-localTop));
            }
            if(counters.isEmpty())unwatch();
            return true;
        }
    }
    private static View cell(View view,int id) {
        for(View current=view;current!=null;current=current.getParent() instanceof View parent?parent:null)
            if(current.getId()==id)return current;
        return null;
    }
    private static float topInCell(View counter,View cell,float baseTranslation) {
        float top=baseTranslation;
        for(View current=counter;current!=cell;current=(View)current.getParent()) {
            top+=current.getTop();
            if(current!=counter)top+=current.getTranslationY();
            ViewParent parent=current.getParent();
            if(parent instanceof View view)top-=view.getScrollY();
        }
        return top;
    }
}
