package app.morphe.extension.facebook.navigation;

import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;

/** Bounded layout/drawable diagnostics; never reads text, URLs, images or media. */
final class NativeReelsDiagnostics {
    private static final String TAG="BuwinReelsProbe";
    private long next;
    private int captures;
    void reset(){next=0;captures=0;}
    void report(View branch,View page,View player,int inset,int seam) {
        long now=android.os.SystemClock.uptimeMillis();
        if(captures>=6 || now<next)return;
        captures++;next=now+10000;
        try {
            Log.w(TAG,"BEGIN native-dimmer-probe-v1 capture="+captures+" inset="+inset+" seam="+seam);
            view("page",page);view("decoder",player);
            ArrayDeque<View> queue=new ArrayDeque<>();queue.add(branch);
            int budget=180,records=0;
            Rect visible=new Rect();
            while(!queue.isEmpty() && budget-->0 && records<40) {
                View v=queue.removeFirst();
                if(!v.isShown() || !v.getGlobalVisibleRect(visible))continue;
                if(v.getWidth()>=page.getWidth()*.85f && v.getHeight()>0) {
                    records++;view("host",v);
                    drawable("background",v.getBackground(),0);
                    drawable("foreground",v.getForeground(),0);
                    paints(v,3);
                    if(inherits(v,"com.facebook.litho.ComponentHost")) {
                        try {
                            Method reader=v.getClass().getMethod("A0X");Object mounted=reader.invoke(v);
                            if(mounted instanceof Iterable<?>) {
                                int count=0;
                                for(Object item:(Iterable<?>)mounted) {
                                    if(count++>=12)break;
                                    if(item instanceof Drawable)drawable("mounted",(Drawable)item,0);
                                    else if(item!=null)Log.w(TAG,"mounted-type="+item.getClass().getName());
                                }
                            }
                        }catch(ReflectiveOperationException | RuntimeException e){Log.w(TAG,"mounted-reader="+e.getClass().getSimpleName());}
                    }
                }
                if(v instanceof ViewGroup) {
                    ViewGroup group=(ViewGroup)v;
                    for(int i=0;i<group.getChildCount();i++)queue.add(group.getChildAt(i));
                }
            }
            Log.w(TAG,"END native-dimmer-probe-v1 hosts="+records+" remaining="+queue.size());
        }catch(RuntimeException e){Log.w(TAG,"probe-error="+e.getClass().getSimpleName());}
    }
    private static boolean inherits(View v,String name) {
        for(Class<?> c=v.getClass();c!=null;c=c.getSuperclass())if(c.getName().equals(name))return true;
        return false;
    }
    private static void view(String role,View v) {
        int[] at=new int[2];v.getLocationOnScreen(at);
        Log.w(TAG,role+"="+v.getClass().getName()+"#"+Integer.toHexString(System.identityHashCode(v))
            +" at="+at[0]+","+at[1]+" size="+v.getWidth()+"x"+v.getHeight()
            +" alpha="+v.getAlpha()+" scale="+v.getScaleX()+","+v.getScaleY()+" clip="+v.getClipBounds());
    }
    private static void drawable(String role,Drawable d,int depth) {
        if(d==null || depth>3)return;
        String value=role+"="+d.getClass().getName()+"#"+Integer.toHexString(System.identityHashCode(d))
            +" bounds="+d.getBounds()+" alpha="+d.getAlpha();
        if(d instanceof ColorDrawable)value+=" color="+Integer.toHexString(((ColorDrawable)d).getColor());
        if(d instanceof GradientDrawable) {
            GradientDrawable g=(GradientDrawable)d;value+=" shape="+g.getShape()+" gradient="+g.getGradientType();
            if(g.getColor()!=null)value+=" solid="+Integer.toHexString(g.getColor().getDefaultColor());
            int[] colors=g.getColors();
            if(colors!=null){value+=" stops=";for(int i=0;i<Math.min(colors.length,8);i++)value+=Integer.toHexString(colors[i])+",";}
        }
        Log.w(TAG,value);paints(d,3);
        try {
            Drawable current=d.getCurrent();
            if(current!=null && current!=d)drawable("current",current,depth+1);
            if(d instanceof android.graphics.drawable.LayerDrawable) {
                android.graphics.drawable.LayerDrawable layers=(android.graphics.drawable.LayerDrawable)d;
                for(int i=0;i<Math.min(layers.getNumberOfLayers(),4);i++)drawable("layer",layers.getDrawable(i),depth+1);
            }
        }catch(RuntimeException e){Log.w(TAG,"drawable-reader="+e.getClass().getSimpleName());}
    }
    private static void paints(Object owner,int depth) {
        Class<?> c=owner.getClass();int count=0;
        while(c!=null && depth-->0 && (c.getName().startsWith("X.") || c.getName().startsWith("com.facebook."))) {
            for(Field f:c.getDeclaredFields()) {
                if(count>=4)return;
                if(!Paint.class.isAssignableFrom(f.getType()) || java.lang.reflect.Modifier.isStatic(f.getModifiers()))continue;
                try {
                    f.setAccessible(true);Paint paint=(Paint)f.get(owner);if(paint==null)continue;count++;
                    Log.w(TAG,"paint="+c.getName()+"."+f.getName()+" color="+Integer.toHexString(paint.getColor())+" alpha="+paint.getAlpha()
                        +" shader="+(paint.getShader()==null?"none":paint.getShader().getClass().getName()));
                }catch(ReflectiveOperationException | RuntimeException ignored) { }
            }
            c=c.getSuperclass();
        }
    }
}
