package app.hushgram.extension.instagram.misc;
import android.app.Activity;
import android.graphics.Color;
import android.view.*;
import android.widget.FrameLayout;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={35,37},manifest=Config.NONE)
public class ReelsGlassHeaderTest {
 @Test public void headerBecomesTransparentWhileNativeControlsAndStatusIconsRemain() {
  try(var activity=Robolectric.buildActivity(Activity.class).setup().visible()) {
   var root=new FrameLayout(activity.get());var header=new FrameLayout(activity.get());header.setId(7654);header.setBackgroundColor(Color.BLACK);
   var icon=new View(activity.get());icon.setBackgroundColor(Color.BLUE);header.addView(icon,new FrameLayout.LayoutParams(30,30));
   root.addView(header,new FrameLayout.LayoutParams(-1,60));activity.get().setContentView(root);
   root.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY));root.layout(0,0,600,1000);
   var window=activity.get().getWindow();window.setStatusBarColor(Color.BLACK);int flags=root.getSystemUiVisibility();
   var background=header.getBackground();var state=new ReelsGlassHeader();
   for(int i=0;i<8;i++)state.update(root,activity.get(),true,7654);
   assertNull(header.getBackground());assertEquals(1f,icon.getAlpha(),0f);assertEquals(1f,header.getScaleY(),0f);
   assertEquals(Color.TRANSPARENT,window.getStatusBarColor());assertEquals(flags,root.getSystemUiVisibility());
   state.update(root,activity.get(),false,7654);assertSame(background,header.getBackground());assertEquals(0f,header.getTranslationY(),0f);assertEquals(Color.BLACK,window.getStatusBarColor());
  }
 }
 @Test public void nativeHeaderBackgroundRewritesAreRestoredOnRelease() {
  try(var activity=Robolectric.buildActivity(Activity.class).setup().visible()) {
   var root=new FrameLayout(activity.get());var header=new FrameLayout(activity.get());header.setId(7654);header.setBackgroundColor(Color.BLACK);root.addView(header,new FrameLayout.LayoutParams(-1,60));activity.get().setContentView(root);
   root.measure(View.MeasureSpec.makeMeasureSpec(600,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1000,View.MeasureSpec.EXACTLY));root.layout(0,0,600,1000);
   var state=new ReelsGlassHeader();state.update(root,activity.get(),true,7654);header.setBackgroundColor(Color.DKGRAY);var nativeBackground=header.getBackground();
   state.update(root,activity.get(),true,7654);assertNull(header.getBackground());state.restore();assertSame(nativeBackground,header.getBackground());
  }
 }
}
