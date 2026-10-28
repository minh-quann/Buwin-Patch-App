package app.morphe.extension.tiktok.feed;

import android.app.Activity;
import android.view.*;
import android.widget.*;
import app.morphe.extension.shared.*;
import app.morphe.extension.tiktok.settings.SettingsStatus;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={30,35,37},manifest=Config.NONE,qualifiers="515dpi")
public class PhotoCounterPositionTest {
    private static final int COUNTER=0x7f0a5ccd,CELL=0x7f0a1011,HEADER=0x7f0a702f,DETAIL=0x7f0a30c7;
    private org.robolectric.android.controller.ActivityController<Activity> controller;
    private FrameLayout root,pager,cell;
    private View header,detail,counter,photo;
    private float gap;
    @Before public void setup() throws Exception {
        Utils.setContext(RuntimeEnvironment.getApplication());SettingsStatus.videoOverlaysEnabled=true;
        controller=Robolectric.buildActivity(Activity.class).setup();Activity activity=controller.get();
        root=new FrameLayout(activity);pager=new FrameLayout(activity);cell=new FrameLayout(activity);cell.setId(CELL);
        header=new View(activity);header.setId(HEADER);detail=new View(activity);detail.setId(DETAIL);detail.setVisibility(View.GONE);
        counter=new LinearLayout(activity);counter.setId(COUNTER);photo=new View(activity);
        cell.addView(photo,new FrameLayout.LayoutParams(1320,2000));
        var counterParams=new FrameLayout.LayoutParams(150,72);counterParams.topMargin=225;counterParams.leftMargin=1130;cell.addView(counter,counterParams);
        pager.addView(cell,new FrameLayout.LayoutParams(1320,2500));root.addView(pager,new FrameLayout.LayoutParams(1320,2500));
        root.addView(header,new FrameLayout.LayoutParams(1320,160));root.addView(detail,new FrameLayout.LayoutParams(1320,160));activity.setContentView(root);
        root.measure(View.MeasureSpec.makeMeasureSpec(1320,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(2868,View.MeasureSpec.EXACTLY));root.layout(0,0,1320,2868);
        pager.layout(0,0,1320,2500);cell.layout(0,0,1320,2500);photo.layout(0,0,1320,2000);
        header.layout(0,160,1320,320);detail.layout(0,160,1320,320);counter.layout(1130,225,1280,297);
        var idsField=PhotoCounterPosition.class.getDeclaredField("IDS");idsField.setAccessible(true);var ids=(ResourceIdCache)idsField.get(null);
        String pkg=activity.getPackageName();ids.putForTests(pkg,"47.4.3:r_m",COUNTER);ids.putForTests(pkg,"view_rootview",CELL);
        ids.putForTests(pkg,"47.4.3:uwq",HEADER);ids.putForTests(pkg,"47.4.3:j1z",DETAIL);
        gap=12*root.getResources().getDisplayMetrics().density;
    }
    @After public void cleanup() {controller.close();SettingsStatus.videoOverlaysEnabled=false;}
    private void frame(){root.getViewTreeObserver().dispatchOnPreDraw();}
    @Test public void badgeClearsSearchHeaderAndDoesNotMovePhotoOrChangeMargins() {
        var params=counter.getLayoutParams();PhotoCounterPosition.apply(root);
        assertEquals(320+gap-225,counter.getTranslationY(),.01);
        assertSame(params,counter.getLayoutParams());assertEquals(225,counter.getTop());assertEquals(1130,counter.getLeft());
        assertEquals(0,photo.getTop());assertEquals(2000,photo.getBottom());assertEquals(0,photo.getTranslationY(),0);assertEquals(1,photo.getScaleY(),0);
        for(int i=0;i<120;i++)frame();assertEquals(320+gap-225,counter.getTranslationY(),.01);
    }
    @Test public void scrollingAndPreloadedCellsKeepTheirOwnMovement() {
        PhotoCounterPosition.apply(root);float offset=counter.getTranslationY();
        cell.layout(0,2500,1320,5000);cell.setTranslationY(-800);frame();assertEquals(offset,counter.getTranslationY(),.01);
        counter.layout(1130,240,1280,312);frame();assertEquals(320+gap-240,counter.getTranslationY(),.01);
        assertEquals(-800,cell.getTranslationY(),0);assertEquals(2500,cell.getTop());
    }
    @Test public void nativeWritesAreAdoptedWithoutAOneFrameOvershoot() {
        PhotoCounterPosition.apply(root);counter.setTranslationY(7);frame();assertEquals(320+gap-225,counter.getTranslationY(),.01);
        header.setVisibility(View.GONE);frame();assertEquals(7,counter.getTranslationY(),0);
    }
    @Test public void alreadySafeCounterAndUnknownCellStayNative() {
        counter.layout(1130,600,1280,672);counter.setTranslationY(4);PhotoCounterPosition.apply(root);assertEquals(4,counter.getTranslationY(),0);
        cell.setId(View.NO_ID);counter.layout(1130,225,1280,297);frame();assertEquals(4,counter.getTranslationY(),0);
    }
    @Test public void headerInsetChangesHiddenHeaderAndDetailFallbackAreReversible() {
        PhotoCounterPosition.apply(root);header.layout(0,200,1320,360);frame();assertEquals(360+gap-225,counter.getTranslationY(),.01);
        header.setVisibility(View.GONE);detail.setVisibility(View.VISIBLE);frame();assertEquals(320+gap-225,counter.getTranslationY(),.01);
        detail.setVisibility(View.GONE);frame();assertEquals(0,counter.getTranslationY(),0);
    }
    @Test public void withoutOverlayPatchOrAfterDetachNativePositionIsRestored() {
        PhotoCounterPosition.apply(root);SettingsStatus.videoOverlaysEnabled=false;frame();assertEquals(0,counter.getTranslationY(),0);
        SettingsStatus.videoOverlaysEnabled=true;PhotoCounterPosition.apply(root);assertTrue(counter.getTranslationY()>0);
        cell.removeView(counter);frame();assertEquals(0,counter.getTranslationY(),0);
    }
    @Test public void burnInHeaderShiftIsIncludedInTheClearance() {
        PhotoCounterPosition.apply(root);header.setTranslationY(6.4375f);frame();
        assertEquals(326.4375f+gap-225,counter.getTranslationY(),1f); // Window coordinates are rounded to physical pixels.
    }
    @Test public void preloadedCounterGetsTheSameSafeOffset() {
        var second=new FrameLayout(controller.get());second.setId(CELL);var badge=new View(controller.get());badge.setId(COUNTER);
        second.addView(badge,new FrameLayout.LayoutParams(150,72));pager.addView(second,new FrameLayout.LayoutParams(1320,2500));
        second.layout(0,2500,1320,5000);badge.layout(1130,225,1280,297);
        PhotoCounterPosition.apply(root);assertEquals(counter.getTranslationY(),badge.getTranslationY(),.01);
        second.setTranslationY(-600);frame();assertEquals(counter.getTranslationY(),badge.getTranslationY(),.01);
    }
}
