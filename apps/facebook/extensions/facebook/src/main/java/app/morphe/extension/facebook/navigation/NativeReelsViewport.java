package app.morphe.extension.facebook.navigation;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.graphics.Rect;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.SeekBar;
import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;

/** Reels retains its native page stride. Only the current decoder fills the status inset. */
final class NativeReelsViewport {
    private final Map<ViewGroup, ClipState> clips = new IdentityHashMap<>();
    private final Map<View, LiftState> controls = new IdentityHashMap<>();
    private final Map<View, Float> statusScrims = new IdentityHashMap<>();
    private final Map<android.graphics.drawable.Drawable, ShadeState> shades=new IdentityHashMap<>();
    private final Map<Class<?>,java.lang.reflect.Method> drawableReaders=new java.util.HashMap<>();
    private boolean shadeReported;
    private long nextStatusScan;
    private final java.lang.ref.WeakReference<ViewGroup> noRoot = new java.lang.ref.WeakReference<>(null);
    private java.lang.ref.WeakReference<ViewGroup> knownRoot=noRoot, knownList=noRoot;
    private VideoState video;
    private Window window;
    private int statusColor;
    private boolean statusContrast;
    boolean active;

    ViewGroup resolveList(ViewGroup source) {
        ViewGroup held=knownList.get();Rect visible=new Rect();
        if(knownRoot.get()==source && held!=null && held.isShown() && held.getGlobalVisibleRect(visible)) {
            for(View v=held;v!=null;v=v.getParent() instanceof View?(View)v.getParent():null)if(v.getId()==android.R.id.list || v instanceof android.widget.AbsListView)break;else if(v==source)return held;
        }
        ViewGroup found=findList(source);
        knownRoot=new java.lang.ref.WeakReference<>(found==null?null:source);
        knownList=new java.lang.ref.WeakReference<>(found);
        return found;
    }
    static ViewGroup findList(ViewGroup root) {
        ArrayDeque<View> queue = new ArrayDeque<>();queue.add(root);
        Rect visible=new Rect();int budget=400;
        while(!queue.isEmpty() && budget-->0) {
            View v=queue.removeFirst();
            if(v.getVisibility()!=View.VISIBLE || !v.getGlobalVisibleRect(visible)) continue;
            if(!(v instanceof ViewGroup)) continue;
            ViewGroup g=(ViewGroup)v;
            // News Feed can embed full-height Reels with their own action rails.
            // Its Android list ID is semantic and survives app obfuscation.
            if(g.getId()==android.R.id.list || g instanceof android.widget.AbsListView)continue;
            if(inherits(g,"androidx.recyclerview.widget.RecyclerView") && g.getWidth()>=root.getWidth()*.9f
                    && g.getHeight()>=root.getHeight()*.6f) {
                for(int i=0;i<g.getChildCount();i++) {
                    View page=g.getChildAt(i);
                    if(page.getHeight()>=root.getHeight()*.6f && rail(page,8)) return g;
                }
            }
            for(int i=0;i<g.getChildCount();i++)queue.add(g.getChildAt(i));
        }
        return null;
    }
    private static boolean inherits(View v,String name) {
        for(Class<?> c=v.getClass();c!=null;c=c.getSuperclass())if(c.getName().equals(name))return true;
        return false;
    }
    private static View decoder(View v,int depth) {
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(v instanceof SurfaceView || v instanceof TextureView)return v;
        if(depth>0 && v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){View found=decoder(g.getChildAt(i),depth-1);if(found!=null)return found;}
        }
        return null;
    }
    private static boolean rail(View v,int depth) {
        if(!(v instanceof ViewGroup) || depth<=0)return false;
        ViewGroup g=(ViewGroup)v;
        for(int i=0;i<g.getChildCount();i++) {
            View child=g.getChildAt(i);if(child.getVisibility()!=View.VISIBLE)continue;
            if(child.getWidth()>0 && child.getWidth()<=g.getWidth()*.25f
                    && child.getRight()>=g.getWidth()*.9f && child.getHeight()>=g.getHeight()*.5f)return true;
            if(rail(child,depth-1))return true;
        }
        return false;
    }
    void update(ViewGroup source,ViewGroup list,View bar,int nativeBottom) {
        active=true;
        if(source.getPaddingBottom()!=nativeBottom)source.setPadding(source.getPaddingLeft(),source.getPaddingTop(),source.getPaddingRight(),nativeBottom);
        int[] at=new int[2];source.getLocationOnScreen(at);
        int inset=statusInset(source,at[1]);
        int[] barAt=new int[2];bar.getLocationOnScreen(barAt);
        float density=bar.getResources().getDisplayMetrics().density;
        // The capsule starts 8dp inside its 80dp host. Match TikTok's compact
        // seam, with a 12dp gap from the track center to the visible glass.
        int seam=barAt[1]+Math.round((8-12)*density);
        int[] listAt=new int[2];list.getLocationOnScreen(listAt);
        // The old generic list padding enlarged Reels' viewport, not its native
        // Litho items. Keep exactly one page visible, including during pause.
        int bottom=Math.min(list.getHeight(),Math.max(1,seam-listAt[1]));
        for(ClipState s:clips.values())s.seen=false;
        for(LiftState s:controls.values())s.seen=false;
        for(ShadeState s:shades.values())s.seen=false;
        clipPath(list,source.getRootView());
        clip(list).bounds(new Rect(0,-inset,list.getWidth(),bottom));
        clip(source).bounds(new Rect(0,-inset,source.getWidth(),Math.max(1,seam-at[1])));
        Rect rect=new Rect();View page=null;long largest=0;
        for(int i=0;i<list.getChildCount();i++) {
            View child=list.getChildAt(i);
            if(child.getHeight()<bottom*.6f || !child.getGlobalVisibleRect(rect) || decoder(child,8)==null)continue;
            long area=(long)rect.width()*rect.height();if(area>largest){largest=area;page=child;}
        }
        View player=page==null?null:decoder(page,8);
        if(video!=null && video.view!=player){video.restore();video=null;}
        if(player!=null) {
            clipPath(player,source.getRootView());
            if(video==null)video=new VideoState(player);
            video.apply(inset,seam,Math.round(bar.getHeight()+inset),page,list);
            clearStatusScrims(source.getRootView(),inset);

        }
        // The decoder can detach or become hidden during pause/resume. Keep
        // this page classified as Reels; never fall through to feed padding.
        // Do not translate Litho hosts, their caption/rail, or scrubber parents.
        View branch=list;
        while(branch.getParent() instanceof ViewGroup && branch.getParent()!=source)branch=(View)branch.getParent();
        if(player!=null) {
            alignShadeDrawables(branch,page,seam,inset,14);
        }
        if(page!=null)alignCaptionColumn(page,page,seam-Math.round(8*density),bar.getHeight(),12);
        View seek=findSeek(branch,12);
        if(seek!=null && seek.isShown()) {
            LiftState state=controls.get(seek);
            if(state==null){state=new LiftState(seek);controls.put(seek,state);}
            state.alignTrack((SeekBar)seek,seam);
            alignTimeRow((SeekBar)seek,seam,Math.round(8*density));
        }
        shades.entrySet().removeIf(e->{if(e.getValue().seen)return false;e.getValue().restore();return true;});
        controls.entrySet().removeIf(e->{if(e.getValue().seen)return false;e.getValue().restore();return true;});
        clips.entrySet().removeIf(e->{if(e.getValue().seen)return false;e.getValue().restore();return true;});
        if(window==null) {
            Context c=bar.getContext();
            for(int i=0;i<16 && c instanceof ContextWrapper;i++) {
                if(c instanceof Activity){window=((Activity)c).getWindow();break;}
                Context next=((ContextWrapper)c).getBaseContext();if(next==c)break;c=next;
            }
            if(window!=null){statusColor=window.getStatusBarColor();statusContrast=window.isStatusBarContrastEnforced();window.setStatusBarColor(Color.TRANSPARENT);window.setStatusBarContrastEnforced(false);}
        }
    }
    /** Remove only recognized native black shading over the filled Reels video.
     * Background/foreground properties are independent of Litho mounted content.
     * Never alter a host alpha, decoder, button circle, bitmap or text drawable. */
    private void alignShadeDrawables(View v,View page,int seam,int inset,int depth) {
        if(depth<=0 || !v.isShown())return;
        if(v instanceof ViewGroup && v.getWidth()>=page.getWidth()*.9f) {
            suppressShade(v,v.getBackground(),page,inset,"background");
            suppressShade(v,v.getForeground(),page,inset,"foreground");
            if(inherits(v,"com.facebook.litho.ComponentHost")) {
                Class<?> type=v.getClass();
                if(!drawableReaders.containsKey(type)) {
                    java.lang.reflect.Method reader=null;
                    try {reader=type.getMethod("A0X");}catch(ReflectiveOperationException ignored){}
                    drawableReaders.put(type,reader);
                }
                java.lang.reflect.Method reader=drawableReaders.get(type);
                try {
                    Object mounted=reader==null?null:reader.invoke(v);
                    if(mounted instanceof Iterable<?>)for(Object item:(Iterable<?>)mounted)
                        if(item instanceof android.graphics.drawable.Drawable)
                            suppressShade(v,(android.graphics.drawable.Drawable)item,page,inset,"mounted");
                }catch(ReflectiveOperationException | RuntimeException ignored) { }
            }
        }
        if(v instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)alignShadeDrawables(group.getChildAt(i),page,seam,inset,depth-1);
        }
    }
    private void suppressShade(View host,android.graphics.drawable.Drawable outer,View page,int inset,String origin) {
        if(outer==null)return;
        android.graphics.drawable.Drawable d=outer;
        try {
            // The verified native wrapper delegates getCurrent to its content.
            // Suppressing that shade does not require changing/cloning its matrix.
            if(outer.getClass().getName().equals("X.1QZ"))d=outer.getCurrent();
        }catch(RuntimeException ignored){return;}
        if(d==null)return;
        ShadeState existing=shades.get(d);
        boolean headerShape=d instanceof android.graphics.drawable.ShapeDrawable && nativeHeaderShape(host,page,inset);
        if(!headerShape && !blackShade(d) && !(existing!=null && d instanceof android.graphics.drawable.ColorDrawable
                && d.getAlpha()==0 && ((((android.graphics.drawable.ColorDrawable)d).getColor()&0x00ffffff)==0)))return;
        Rect bounds=outer.getBounds();
        if(bounds.width()<page.getWidth()*.9f)return;
        int[] at=new int[2];host.getLocationOnScreen(at);
        boolean full=bounds.height()>=video.view.getHeight()*.9f && host.getHeight()>=page.getHeight()*.9f;
        int top=at[1]+bounds.top;
        boolean header=headerShape || top>=0 && top<=inset+2 && bounds.height()>0 && bounds.height()<=page.getHeight()*.4f;
        if(!full && !header)return;
        if(existing==null){existing=new ShadeState(d);shades.put(d,existing);}
        existing.suppress();
        if(!shadeReported){shadeReported=true;android.util.Log.w("buwin: ReelsViewport","Suppressed native Reels shade: "+origin+" "+host.getClass().getName()+" "+outer.getClass().getName()+" -> "+d.getClass().getName());}
    }
    /** Observed on the Honor: two contiguous full-width ShapeDrawable strips
     * are the backgrounds of the Reels header's separate Litho branch. The
     * second strip starts below the inset, so matching only y=inset misses it. */
    private static boolean nativeHeaderShape(View host,View page,int inset) {
        for(View v=host;v!=null;v=v.getParent() instanceof View?(View)v.getParent():null)if(v==page)return false;
        View ancestor=host.getParent() instanceof View?(View)host.getParent():null;
        for(int depth=0;ancestor instanceof ViewGroup && depth<3;depth++) {
            ViewGroup group=(ViewGroup)ancestor;
            int[] at=new int[2];group.getLocationOnScreen(at);
            if(inherits(group,"com.facebook.litho.ComponentHost") && group.getWidth()>=page.getWidth()*.9f
                    && group.getHeight()<=page.getHeight()*.4f && at[1]>=0 && at[1]<=inset+2) {
                int previousBottom=-1,count=0;
                for(int i=0;i<group.getChildCount();i++) {
                    View strip=group.getChildAt(i);
                    if(!strip.isShown() || strip.getWidth()<page.getWidth()*.9f
                            || !(strip.getBackground() instanceof android.graphics.drawable.ShapeDrawable))continue;
                    android.graphics.drawable.ShapeDrawable d=(android.graphics.drawable.ShapeDrawable)strip.getBackground();
                    android.graphics.drawable.shapes.Shape shape=d.getShape();
                    if(shape!=null && !(shape instanceof android.graphics.drawable.shapes.RectShape))continue;
                    if(count==0 && strip.getTop()==0 || count==1 && Math.abs(strip.getTop()-previousBottom)<=2) {
                        count++;previousBottom=strip.getBottom();
                    }
                }
                if(count>=2)return true;
            }
            ancestor=group.getParent() instanceof View?(View)group.getParent():null;
        }
        return false;
    }
    /** Move only the left caption column paired with a native right action rail.
     * Include overflowing child hosts so the last description line clears the
     * clip, without translating the rail, page, decoder or scrubber parent. */
    private void alignCaptionColumn(View v,View page,int bottom,int maxLift,int depth) {
        if(depth<=0 || !v.isShown() || !(v instanceof ViewGroup))return;
        ViewGroup group=(ViewGroup)v;
        if(group.getWidth()>=page.getWidth()*.9f) {
            boolean right=false;
            for(int i=0;i<group.getChildCount();i++) {
                View child=group.getChildAt(i);
                if(child.isShown() && child.getWidth()>0 && child.getWidth()<=page.getWidth()*.25f
                        && child.getRight()>=page.getWidth()*.9f && child.getHeight()>=page.getHeight()*.3f)right=true;
            }
            if(right)for(int i=0;i<group.getChildCount();i++) {
                View child=group.getChildAt(i);
                if(!(child instanceof ViewGroup) || !child.isShown() || child.getLeft()>page.getWidth()*.1f
                        || child.getWidth()<page.getWidth()*.65f || child.getWidth()>page.getWidth()*.95f)continue;
                LiftState state=controls.get(child);
                if(state==null){state=new LiftState(child);controls.put(child,state);}
                state.clearBottom(visualBottom(child,6),bottom,maxLift);
            }
        }
        for(int i=0;i<group.getChildCount();i++)alignCaptionColumn(group.getChildAt(i),page,bottom,maxLift,depth-1);
    }
    private static int visualBottom(View v,int depth) {
        int[] at=new int[2];v.getLocationOnScreen(at);int bottom=at[1]+v.getHeight();
        if(depth>0 && v instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++)if(g.getChildAt(i).isShown())bottom=Math.max(bottom,visualBottom(g.getChildAt(i),depth-1));
        }
        return bottom;
    }
    private static boolean blackShade(android.graphics.drawable.Drawable d) {
        if(d instanceof android.graphics.drawable.GradientDrawable) {
            android.graphics.drawable.GradientDrawable g=(android.graphics.drawable.GradientDrawable)d;
            // Facebook also uses GradientDrawable for the round pause/skip buttons.
            if(g.getShape()!=android.graphics.drawable.GradientDrawable.RECTANGLE)return false;
            int[] colors=g.getColors();
            if(colors==null || colors.length==0) {
                android.content.res.ColorStateList color=g.getColor();
                return color!=null && translucentBlack(color.getColorForState(g.getState(),color.getDefaultColor()));
            }
            if(g.getGradientType()!=android.graphics.drawable.GradientDrawable.LINEAR_GRADIENT)return false;
            boolean visible=false,translucent=false;
            for(int color:colors) {
                if((color&0x00ffffff)!=0)return false;
                visible|=Color.alpha(color)>0;translucent|=Color.alpha(color)<255;
            }
            return visible && translucent;
        }
        return d instanceof android.graphics.drawable.ColorDrawable
            && translucentBlack(((android.graphics.drawable.ColorDrawable)d).getColor());
    }
    private static boolean translucentBlack(int color) {
        return (color&0x00ffffff)==0 && Color.alpha(color)>0 && Color.alpha(color)<255;
    }
    /** The native timeline's three TextViews are in their own sibling row,
     * separate from the caption. Keep that row next to the adjusted track. */
    private void alignTimeRow(SeekBar track,int center,int gap) {
        View parent=track.getParent() instanceof View?(View)track.getParent():null;
        if(parent==null || !(parent.getParent() instanceof ViewGroup))return;
        ViewGroup owner=(ViewGroup)parent.getParent();
        for(int i=0;i<owner.getChildCount();i++) {
            View v=owner.getChildAt(i);
            if(v==parent || !v.isShown() || !(v instanceof ViewGroup))continue;
            ViewGroup row=(ViewGroup)v;int times=0;int bottom=Integer.MIN_VALUE;boolean other=false;
            for(int j=0;j<row.getChildCount();j++) {
                View child=row.getChildAt(j);
                if(!(child instanceof android.widget.TextView)){other=true;break;}
                String text=((android.widget.TextView)child).getText().toString().trim();
                if(text.matches("\\d{1,3}:\\d{2}(?::\\d{2})?"))times++;
                else if(!text.equals("/") && !text.isEmpty()){other=true;break;}
                int[] at=new int[2];child.getLocationOnScreen(at);bottom=Math.max(bottom,at[1]+child.getHeight());
            }
            if(other || times!=2 || row.getChildCount()>3)continue;
            LiftState state=controls.get(row);
            if(state==null){state=new LiftState(row);controls.put(row,state);}
            state.alignBottom(bottom,center-gap);
        }
    }
    private static View findSeek(View v,int depth) {
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(v instanceof SeekBar)return v;
        if(depth>0 && v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=findSeek(((ViewGroup)v).getChildAt(i),depth-1);if(found!=null)return found;}
        return null;
    }
    private ClipState clip(ViewGroup v){ClipState s=clips.get(v);if(s==null){s=new ClipState(v);clips.put(v,s);}s.seen=true;v.setClipChildren(false);v.setClipToPadding(false);return s;}
    private void clipPath(View v,View root){while(v!=null){if(v instanceof ViewGroup)clip((ViewGroup)v);if(v==root)break;v=v.getParent() instanceof View?(View)v.getParent():null;}}
    void restore(){knownRoot=noRoot;knownList=noRoot;for(ShadeState s:shades.values())s.restore();shades.clear();drawableReaders.clear();shadeReported=false;for(Map.Entry<View,Float> e:statusScrims.entrySet())if(e.getKey().getAlpha()==0f)e.getKey().setAlpha(e.getValue());statusScrims.clear();nextStatusScan=0L;if(video!=null){video.restore();video=null;}for(LiftState s:controls.values())s.restore();controls.clear();for(ClipState s:clips.values())s.restore();clips.clear();if(window!=null){window.setStatusBarColor(statusColor);window.setStatusBarContrastEnforced(statusContrast);window=null;}active=false;}
    // Facebook draws a separate status-band View after its content. Making the
    // Window transparent cannot expose a decoder underneath that opaque sibling.
    // Never fade a header/container or SystemUI; only app-owned status-sized leaves.
    private void clearStatusScrims(View root,int inset) {
        if(inset<=0)return;
        statusScrims.entrySet().removeIf(e->!e.getKey().isAttachedToWindow());
        for(View scrim:statusScrims.keySet())if(scrim.getAlpha()!=0f)scrim.setAlpha(0f);
        if(!statusScrims.isEmpty())return;
        long now=android.os.SystemClock.uptimeMillis();if(now<nextStatusScan)return;
        nextStatusScan=now+250L;
        ArrayDeque<View> queue=new ArrayDeque<>();queue.add(root);int budget=400;
        int[] pos=new int[2];
        while(!queue.isEmpty() && budget-->0) {
            View v=queue.removeFirst();if(v.getVisibility()!=View.VISIBLE)continue;
            if(v instanceof ViewGroup) {
                ViewGroup g=(ViewGroup)v;
                for(int i=0;i<g.getChildCount();i++)queue.add(g.getChildAt(i));
            } else if(v.getWidth()>=root.getWidth()*.95f && Math.abs(v.getHeight()-inset)<=2) {
                v.getLocationOnScreen(pos);
                if(Math.abs(pos[1])<=2) {
                    if(!statusScrims.containsKey(v))statusScrims.put(v,v.getAlpha());
                    if(v.getAlpha()!=0f)v.setAlpha(0f);
                }
            }
        }
    }
    // Edge-to-edge containers can start at y=0 while their decoder still respects
    // the status inset. The container's position alone is not an inset measurement.
    static int statusInset(View source,int sourceTop) {
        WindowInsets insets=source.getRootWindowInsets();
        int status=insets==null?0:insets.getInsetsIgnoringVisibility(WindowInsets.Type.statusBars()).top;
        int limit=Math.round(source.getRootView().getHeight()*.12f);
        int top=sourceTop>0 && sourceTop<=limit?sourceTop:0;
        return Math.max(top,status>0 && status<=limit?status:0);
    }
    static float topFillFactor(int width,int height,float top,int inset){return width>0 && height>width && inset>0 && top>0 && top<=inset+2 ? (height+top)/height : 1f;}
    private static final class VideoState {
        final View view;float sx,sy,ty,ax,ay,at;
        VideoState(View v){view=v;sx=ax=v.getScaleX();sy=ay=v.getScaleY();ty=at=v.getTranslationY();}
        void apply(int inset,int seam,int maxExtension,View page,View list){
            float actualX=view.getScaleX(), actualY=view.getScaleY(), actualTranslation=view.getTranslationY();
            float ownScaleY=actualY==ay ? ay-sy : 0f;
            float ownTranslation=actualTranslation==at ? at-ty : 0f;
            if(actualX!=ax)sx=actualX;
            if(actualY!=ay)sy=actualY;
            if(actualTranslation!=at)ty=actualTranslation;
            int[] pos=new int[2];view.getLocationOnScreen(pos);
            float top=Math.round(pos[1]+view.getPivotY()*ownScaleY-ownTranslation);
            // A cell's current scroll offset is not part of its video crop policy.
            // Anchor the transform to the stationary RecyclerView across swipes.
            int[] pageAt=new int[2],listAt=new int[2];page.getLocationOnScreen(pageAt);list.getLocationOnScreen(listAt);
            top-=pageAt[1]-listAt[1];
            float factor=topFillFactor(view.getWidth(),view.getHeight(),top,inset);
            if(factor>1f) {
                float nativeBottom=top+view.getHeight()*sy;
                float extension=Math.max(0,Math.min(maxExtension,seam-nativeBottom));
                factor=1f+(top+extension)/(view.getHeight()*sy);
            }
            ax=sx*factor;ay=sy*factor;at=ty-(factor==1f?0:top)+view.getPivotY()*(ay-sy);
            view.setScaleX(ax);view.setScaleY(ay);view.setTranslationY(at);
        }
        void restore(){if(view.getScaleX()==ax)view.setScaleX(sx);if(view.getScaleY()==ay)view.setScaleY(sy);if(view.getTranslationY()==at)view.setTranslationY(ty);}
    }
    private static final class LiftState {
        final View view;float nativeY,applied;boolean seen;
        LiftState(View v){view=v;nativeY=applied=v.getTranslationY();}
        void alignTrack(SeekBar track,int center) {
            seen=true;if(view.getTranslationY()!=applied)nativeY=view.getTranslationY();
            int[] p=new int[2];track.getLocationOnScreen(p);
            android.graphics.drawable.Drawable drawable=track.getProgressDrawable();
            float local=drawable!=null && drawable.getBounds().height()>0
                ? track.getPaddingTop()+drawable.getBounds().exactCenterY()
                : track.getPaddingTop()+(track.getHeight()-track.getPaddingTop()-track.getPaddingBottom())*.5f;
            float originalCenter=p[1]+local-view.getTranslationY()+nativeY;
            applied=nativeY+center-originalCenter;view.setTranslationY(applied);
        }
        void clearBottom(int currentBottom,int target,int limit) {
            seen=true;if(view.getTranslationY()!=applied)nativeY=view.getTranslationY();
            float original=currentBottom-view.getTranslationY()+nativeY;
            applied=nativeY+Math.max(-limit,Math.min(0,target-original));
            if(view.getTranslationY()!=applied)view.setTranslationY(applied);
        }
        void alignBottom(int currentBottom,int target) {
            seen=true;if(view.getTranslationY()!=applied)nativeY=view.getTranslationY();
            applied=view.getTranslationY()+target-currentBottom;
            if(view.getTranslationY()!=applied)view.setTranslationY(applied);
        }
        void restore(){if(view.getTranslationY()==applied)view.setTranslationY(nativeY);}
    }
    private static final class ShadeState {
        final android.graphics.drawable.Drawable drawable;
        int nativeAlpha;boolean seen;
        ShadeState(android.graphics.drawable.Drawable d){drawable=d;nativeAlpha=d.getAlpha();}
        void suppress() {
            seen=true;
            // Preserve native animation/remount alpha rewrites for later restoration.
            if(drawable.getAlpha()!=0){nativeAlpha=drawable.getAlpha();drawable.setAlpha(0);}
        }
        void restore() {
            if(drawable.getAlpha()!=0)return;
            if(drawable instanceof android.graphics.drawable.ColorDrawable) {
                // ColorDrawable.getAlpha reports the COMPOSITED color alpha,
                // while setAlpha multiplies the base color's alpha. Passing the
                // getter back to the setter would darken future uses repeatedly.
                drawable.setAlpha(255);
                int base=drawable.getAlpha();
                for(int alpha=0;alpha<=255;alpha++) {
                    if((base*(alpha+(alpha>>7))>>8)==nativeAlpha){drawable.setAlpha(alpha);return;}
                }
            }
            drawable.setAlpha(nativeAlpha);
        }
    }
    private static final class ClipState {
        final ViewGroup view;final boolean children,padding;final Rect original;Rect applied;boolean seen;
        ClipState(ViewGroup v){view=v;children=v.getClipChildren();padding=v.getClipToPadding();original=v.getClipBounds();}
        void bounds(Rect r){applied=r;view.setClipBounds(r);}
        void restore(){view.setClipChildren(children);view.setClipToPadding(padding);if(applied!=null && applied.equals(view.getClipBounds()))view.setClipBounds(original);}
    }
}
