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
    private final Map<View, DecorationState> decorations = new IdentityHashMap<>();
    private long nextStatusScan;
    private VideoState video;
    private Window window;
    private int statusColor;
    private boolean statusContrast;
    boolean active;

    static ViewGroup findList(ViewGroup root) {
        ArrayDeque<View> queue = new ArrayDeque<>();queue.add(root);
        Rect visible=new Rect();int budget=400;
        while(!queue.isEmpty() && budget-->0) {
            View v=queue.removeFirst();
            if(v.getVisibility()!=View.VISIBLE || !v.getGlobalVisibleRect(visible)) continue;
            if(!(v instanceof ViewGroup)) continue;
            ViewGroup g=(ViewGroup)v;
            if(inherits(g,"androidx.recyclerview.widget.RecyclerView") && g.getWidth()>=root.getWidth()*.9f
                    && g.getHeight()>=root.getHeight()*.6f) {
                for(int i=0;i<g.getChildCount();i++) {
                    View page=g.getChildAt(i);
                    if(page.getHeight()>=root.getHeight()*.6f && decoder(page,8)!=null && rail(page,8)) return g;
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
        for(DecorationState s:decorations.values())s.seen=false;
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
            alignVideoDecorations(page,page,8);
        }
        int safe=seam-Math.round(8*density);
        if(page!=null) {
            liftLower(page,page,safe,8);
            alignMetadata(page,page,safe,8);
        }
        // Pause scrubbing lives beside the RecyclerView, not inside its page.
        View branch=list;
        while(branch.getParent() instanceof ViewGroup && branch.getParent()!=source)branch=(View)branch.getParent();
        View seek=findSeek(branch,12);
        if(seek!=null) {
            View candidate=seek;
            while(candidate.getParent() instanceof ViewGroup && candidate.getParent()!=branch) {
                View parent=(View)candidate.getParent();
                if(parent.getHeight()>source.getHeight()*.6f || decoder(parent,5)!=null)break;
                candidate=parent;
            }
            LiftState state=controls.get(candidate);
            if(state==null){state=new LiftState(candidate);controls.put(candidate,state);}
            state.alignTrack((SeekBar)seek,seam);
        }
        decorations.entrySet().removeIf(e->{if(e.getValue().seen)return false;e.getValue().restore();return true;});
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
    private void liftLower(View v,View page,int safe,int depth) {
        if(depth<=0 || !(v instanceof ViewGroup))return;
        ViewGroup g=(ViewGroup)v;
        for(int i=0;i<g.getChildCount();i++) {
            View child=g.getChildAt(i);if(child.getVisibility()!=View.VISIBLE)continue;
            int[] p=new int[2],q=new int[2];child.getLocationOnScreen(p);page.getLocationOnScreen(q);
            if(child instanceof ViewGroup && child.getWidth()>=page.getWidth()*.9f
                    && p[1]>=q[1]+page.getHeight()/3 && decoder(child,5)==null && rail(child,5)) {
                lift(child,safe); // Keep the rail grouped; metadata has its own bottom anchor.
            } else liftLower(child,page,safe,depth-1);
        }
    }
    /** Only passive full-page Litho leaves: native video shade/poster drawing,
     * never the Reels header, action rail, caption or clickable touch overlays. */
    private void alignVideoDecorations(View v,View page,int depth) {
        if(depth<=0 || !(v instanceof ViewGroup) || v.getVisibility()!=View.VISIBLE)return;
        ViewGroup group=(ViewGroup)v;
        if(v!=page && isPassiveLithoLeaf(v)
                && v.getWidth()>=page.getWidth()*.95f && v.getHeight()>=page.getHeight()*.9f
                && v.getHeight()<=page.getHeight()+Math.round(4*v.getResources().getDisplayMetrics().density)) {
            DecorationState state=decorations.get(v);
            if(state==null){state=new DecorationState(v);decorations.put(v,state);}
            state.apply(video);
            return;
        }
        for(int i=0;i<group.getChildCount();i++)alignVideoDecorations(group.getChildAt(i),page,depth-1);
    }
    private static boolean isPassiveLithoLeaf(View view) {
        return view instanceof ViewGroup && ((ViewGroup)view).getChildCount()==0
            && inherits(view,"com.facebook.litho.ComponentHost") && !view.isClickable()
            && !view.isFocusable() && view.getContentDescription()==null;
    }
    /** The left name/music block is separate from the taller right action rail.
     * Its painted descendants can overflow Litho's nominal host bounds. */
    private void alignMetadata(View v,View page,int safe,int depth) {
        if(depth<=0 || !(v instanceof ViewGroup) || v.getVisibility()!=View.VISIBLE)return;
        ViewGroup group=(ViewGroup)v;
        for(int i=0;i<group.getChildCount();i++) {
            View child=group.getChildAt(i);if(child.getVisibility()!=View.VISIBLE || !(child instanceof ViewGroup))continue;
            if(rail(group,2) && child.getWidth()>=page.getWidth()*.6f && child.getRight()<=page.getWidth()*.94f
                    && child.getHeight()>24*child.getResources().getDisplayMetrics().density
                    && child.getHeight()<page.getHeight()*.3f && child.getBottom()>=group.getHeight()*.7f
                    && decoder(child,5)==null && !rail(child,3)) {
                LiftState state=controls.get(child);
                if(state==null){state=new LiftState(child);controls.put(child,state);}
                clipPath(child,page);
                state.alignVisualBottom(safe);
            } else if(rail(group,2) && isPassiveLithoLeaf(child)
                    && child.getWidth()>=page.getWidth()*.95f
                    && child.getHeight()>=32*child.getResources().getDisplayMetrics().density
                    && child.getHeight()<page.getHeight()*.3f && child.getBottom()>=group.getHeight()*.6f) {
                // Facebook's short bottom shade is a sibling of the name/rail
                // container. Its old lower edge must end at the new video seam.
                LiftState state=controls.get(child);
                if(state==null){state=new LiftState(child);controls.put(child,state);}
                clipPath(child,page);
                state.alignVisualBottom(safe+Math.round(8*child.getResources().getDisplayMetrics().density));
            } else alignMetadata(child,page,safe,depth-1);
        }
    }
    private static float visualBottom(View v,int depth) {
        int[] pos=new int[2];v.getLocationOnScreen(pos);float result=pos[1]+v.getHeight();
        if(depth>0 && v instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++)if(group.getChildAt(i).getVisibility()==View.VISIBLE)
                result=Math.max(result,visualBottom(group.getChildAt(i),depth-1));
        }
        return result;
    }
    private static View findSeek(View v,int depth) {
        if(v.getVisibility()!=View.VISIBLE)return null;
        if(v instanceof SeekBar)return v;
        if(depth>0 && v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=findSeek(((ViewGroup)v).getChildAt(i),depth-1);if(found!=null)return found;}
        return null;
    }
    private void lift(View v,int safe){LiftState s=controls.get(v);if(s==null){s=new LiftState(v);controls.put(v,s);}s.apply(safe);}
    private ClipState clip(ViewGroup v){ClipState s=clips.get(v);if(s==null){s=new ClipState(v);clips.put(v,s);}s.seen=true;v.setClipChildren(false);v.setClipToPadding(false);return s;}
    private void clipPath(View v,View root){while(v!=null){if(v instanceof ViewGroup)clip((ViewGroup)v);if(v==root)break;v=v.getParent() instanceof View?(View)v.getParent():null;}}
    void restore(){for(DecorationState s:decorations.values())s.restore();decorations.clear();for(Map.Entry<View,Float> e:statusScrims.entrySet())if(e.getKey().getAlpha()==0f)e.getKey().setAlpha(e.getValue());statusScrims.clear();nextStatusScan=0L;if(video!=null){video.restore();video=null;}for(LiftState s:controls.values())s.restore();controls.clear();for(ClipState s:clips.values())s.restore();clips.clear();if(window!=null){window.setStatusBarColor(statusColor);window.setStatusBarContrastEnforced(statusContrast);window=null;}active=false;}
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
        final View view;float sx,sy,ty,ax,ay,at,nativeLeft,nativeTop;
        VideoState(View v){view=v;sx=ax=v.getScaleX();sy=ay=v.getScaleY();ty=at=v.getTranslationY();}
        void apply(int inset,int seam,int maxExtension,View page,View list){
            float actualX=view.getScaleX(), actualY=view.getScaleY(), actualTranslation=view.getTranslationY();
            float ownScaleY=actualY==ay ? ay-sy : 0f;
            float ownTranslation=actualTranslation==at ? at-ty : 0f;
            if(actualX!=ax)sx=actualX;
            if(actualY!=ay)sy=actualY;
            if(actualTranslation!=at)ty=actualTranslation;
            int[] pos=new int[2];view.getLocationOnScreen(pos);
            nativeLeft=pos[0]+view.getPivotX()*(actualX==ax?ax-sx:0f);
            nativeTop=pos[1]+view.getPivotY()*ownScaleY-ownTranslation;
            float top=Math.round(nativeTop);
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
        void apply(int safe){seen=true;if(view.getTranslationY()!=applied)nativeY=view.getTranslationY();int[] p=new int[2];view.getLocationOnScreen(p);float bottom=p[1]+view.getHeight()-view.getTranslationY()+nativeY;applied=nativeY-Math.max(0,bottom-safe);view.setTranslationY(applied);}
        void alignVisualBottom(int bottom) {
            seen=true;if(view.getTranslationY()!=applied)nativeY=view.getTranslationY();
            float original=visualBottom(view,6)-view.getTranslationY()+nativeY;
            applied=nativeY+bottom-original;view.setTranslationY(applied);
        }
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
        void restore(){if(view.getTranslationY()==applied)view.setTranslationY(nativeY);}
    }
    private static final class DecorationState {
        final View view;
        float sx,sy,tx,ty,px,py,ax,ay,atx,aty,apx,apy;
        boolean seen;
        DecorationState(View v) {
            view=v;sx=ax=v.getScaleX();sy=ay=v.getScaleY();tx=atx=v.getTranslationX();ty=aty=v.getTranslationY();
            px=apx=v.getPivotX();py=apy=v.getPivotY();
        }
        void apply(VideoState video) {
            seen=true;
            float ownX=view.getScaleX()==ax?ax-sx:0f,ownY=view.getScaleY()==ay?ay-sy:0f;
            float ownTX=view.getTranslationX()==atx?atx-tx:0f,ownTY=view.getTranslationY()==aty?aty-ty:0f;
            int[] pos=new int[2];view.getLocationOnScreen(pos);
            float left=pos[0]+view.getPivotX()*ownX-ownTX,top=pos[1]+view.getPivotY()*ownY-ownTY;
            if(view.getScaleX()!=ax)sx=view.getScaleX();if(view.getScaleY()!=ay)sy=view.getScaleY();
            if(view.getTranslationX()!=atx)tx=view.getTranslationX();if(view.getTranslationY()!=aty)ty=view.getTranslationY();
            if(view.getPivotX()!=apx)px=view.getPivotX();if(view.getPivotY()!=apy)py=view.getPivotY();
            float factor=video.sy==0f?1f:video.ay/video.sy;
            apx=video.nativeLeft+video.view.getPivotX()-left;apy=video.nativeTop+video.view.getPivotY()-top;
            ax=sx*factor;ay=sy*factor;atx=tx;aty=ty+video.at-video.ty;
            view.setPivotX(apx);view.setPivotY(apy);view.setScaleX(ax);view.setScaleY(ay);
            view.setTranslationX(atx);view.setTranslationY(aty);
        }
        void restore() {
            if(view.getScaleX()==ax)view.setScaleX(sx);if(view.getScaleY()==ay)view.setScaleY(sy);
            if(view.getTranslationX()==atx)view.setTranslationX(tx);if(view.getTranslationY()==aty)view.setTranslationY(ty);
            if(view.getPivotX()==apx)view.setPivotX(px);if(view.getPivotY()==apy)view.setPivotY(py);
        }
    }
    private static final class ClipState {
        final ViewGroup view;final boolean children,padding;final Rect original;Rect applied;boolean seen;
        ClipState(ViewGroup v){view=v;children=v.getClipChildren();padding=v.getClipToPadding();original=v.getClipBounds();}
        void bounds(Rect r){applied=r;view.setClipBounds(r);}
        void restore(){view.setClipChildren(children);view.setClipToPadding(padding);if(applied!=null && applied.equals(view.getClipBounds()))view.setClipBounds(original);}
    }
}
