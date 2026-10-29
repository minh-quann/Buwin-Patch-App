package app.morphe.extension.tiktok.navigation;
import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.TextureView;
import android.widget.FrameLayout;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {35,37}, qualifiers = "w400dp-h1000dp-mdpi")
public class NativeGlassPlayerIndexTest {
    Activity activity; CountingRoot root; TextureView first, second; Rect band;
    NativeGlassPlayerIndex index;
    static class CountingRoot extends FrameLayout {
        int visits;
        CountingRoot(Activity context) { super(context); }
        @Override public View getChildAt(int i) { visits++; return super.getChildAt(i); }
    }
    @Before public void setUp() {
        activity=Robolectric.buildActivity(Activity.class).setup().get();
        root=new CountingRoot(activity); first=new TextureView(activity); second=new TextureView(activity);
        root.addView(first,new FrameLayout.LayoutParams(400,800));
        FrameLayout.LayoutParams next=new FrameLayout.LayoutParams(400,800);next.topMargin=800;root.addView(second,next);
        activity.setContentView(root);
        View decor=activity.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(800,1073741824));decor.layout(0,0,400,800);
        root.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(800,1073741824));root.layout(0,0,400,800);
        int[] at=new int[2];root.getLocationOnScreen(at);band=new Rect(at[0],at[1]+650,at[0]+400,at[1]+800);
        index=new NativeGlassPlayerIndex();
    }
    @Test public void scrollingSelectsTheIncomingPageWithoutWalkingUnchangedUiAgain() {
        assertSame(first,index.find(root,null,band,true));root.visits=0;
        first.setTranslationY(-800);second.setTranslationY(-800);
        for(int i=0;i<60;i++)assertSame(second,index.find(root,null,band,true));
        assertEquals(0,root.visits);
    }
    @Test public void layoutInvalidationFindsANewlyAttachedPlayerImmediately() {
        index.find(root,null,band,true);
        TextureView incoming=new TextureView(activity);root.removeAllViews();root.addView(incoming,new FrameLayout.LayoutParams(400,800));
        root.measure(View.MeasureSpec.makeMeasureSpec(400,1073741824),View.MeasureSpec.makeMeasureSpec(800,1073741824));root.layout(0,0,400,800);
        index.invalidate();assertSame(incoming,index.find(root,null,band,true));
    }
    @Test public void preloadedHiddenPlayersCanBecomeVisibleWithoutAFullLayout() {
        second.setAlpha(0);index.find(root,null,band,true);root.visits=0;
        first.setAlpha(0);second.setAlpha(1);second.setTranslationY(-800);
        assertSame(second,index.find(root,null,band,true));assertEquals(0,root.visits);
    }
    @Test public void movingSamplingBandAndNonCachedModesUseCurrentGeometry() {
        assertSame(first,index.find(root,null,band,true));first.layout(0,-400,400,400);second.layout(0,400,400,1200);
        Rect a=new Rect(),b=new Rect();first.getGlobalVisibleRect(a);second.getGlobalVisibleRect(b);
        assertSame("a="+a+" b="+b+" band="+band,second,index.find(root,null,band,true));
        root.visits=0;index.find(root,null,band,false);assertTrue(root.visits>0);
    }
    @Test public void closingReleasesAllPlayerReferences() {
        index.find(root,null,band,true);assertEquals(2,index.players().size());index.clear();assertTrue(index.players().isEmpty());
    }
}
