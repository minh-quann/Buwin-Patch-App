package app.morphe.extension.tiktok.feed;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.diagnostics.HookStatus;
import app.morphe.extension.shared.settings.PausedProcess;
import app.morphe.extension.tiktok.settings.Settings;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;

/**
 * See-through bottom bar (#145): the bar's background goes clear and the spacer under each video
 * goes, and turning the switch off puts both back exactly. If collapsing the spacer pushes the
 * caption under the bar, the spacer is put back and only the bar stays clear.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SeeThroughBottomBarTest {
    private static final int CELL_ID = 0x7f0a0201;
    private static final int SPACER_ID = 0x7f0a0c21;
    private static final int BAR_ID = 0x7f0a0c22;
    private static final int ANCHOR_ID = 0x7f0a0c23;

    private Context context;

    @Before
    public void setUp() {
        context = RuntimeEnvironment.getApplication();
        Utils.setContext(context);
        VideoOverlayHider.resolveForTests("view_rootview", CELL_ID);
        VideoOverlayHider.resolveForTests("47.7.3:dve", SPACER_ID);
        VideoOverlayHider.resolveForTests("47.7.3:opn", BAR_ID);
        VideoOverlayHider.resolveForTests("47.7.3:bs2", ANCHOR_ID);
        VideoOverlayHider.resolveForTests("47.7.3:o5n", LIVE_CAPTION_ID);
        SeeThroughBottomBar.reset();
    }

    private static final int LIVE_CAPTION_ID = 0x7f0a0c24;

    /**
     * A LIVE preview in the feed has no widget layer, so with the see-through bar its caption
     * block sat behind the tabs. It goes up until its bottom meets the bar's top, and back down
     * with the switch off.
     */
    @Test
    public void aLivePreviewsCaptionStaysAboveTheSeeThroughBar() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Scene scene = new Scene(activity, View.GONE, Color.BLACK);
            FrameLayout cell = (FrameLayout) scene.root.getChildAt(0);
            View caption = new View(activity);
            caption.setId(LIVE_CAPTION_ID);
            cell.addView(caption);
            cell.layout(0, 0, 1080, 1000);
            caption.layout(0, 700, 1080, 950);
            scene.bar.layout(0, 900, 1080, 1000);

            VideoOverlayHider.applyTo(activity);
            assertEquals("the caption still reaches under the bar", -50f, caption.getTranslationY(), 0f);
            VideoOverlayHider.applyTo(activity);
            assertEquals("a second pass lifted it again", -50f, caption.getTranslationY(), 0f);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals(0f, caption.getTranslationY(), 0f);
        }
    }

    @After
    public void tearDown() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
        Settings.LIQUID_GLASS_BOTTOM_BAR.save(false);
        SeeThroughBottomBar.reset();
        VideoOverlayHider.resolveForTests("view_rootview", 0);
    }

    /** The scene: a cell holding the video area, the anchor frame and the spacer, and the bar. */
    private static final class Scene {
        final FrameLayout root;
        final View spacer;
        final View bar;
        final View anchor;

        Scene(Activity activity, int spacerVisibility, int barColor) {
            root = new FrameLayout(activity);
            FrameLayout cell = new FrameLayout(activity);
            cell.setId(CELL_ID);
            LinearLayout area = new LinearLayout(activity);
            area.setOrientation(LinearLayout.VERTICAL);
            area.addView(new View(activity), new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            spacer = new View(activity);
            spacer.setId(SPACER_ID);
            spacer.setVisibility(spacerVisibility);
            area.addView(spacer, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 136));
            cell.addView(area);
            anchor = new FrameLayout(activity);
            anchor.setId(ANCHOR_ID);
            cell.addView(anchor);
            root.addView(cell);
            bar = new FrameLayout(activity);
            bar.setId(BAR_ID);
            bar.setBackgroundColor(barColor);
            root.addView(bar);
            activity.setContentView(root);
        }
    }

    @Test
    public void theBarGoesClearAndTheSpacerGoesThenBothComeBack() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            // TikTok keeps the spacer INVISIBLE (its space, no picture): it must come back so.
            Scene scene = new Scene(activity, View.INVISIBLE, Color.BLACK);
            android.graphics.drawable.Drawable original = scene.bar.getBackground();

            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, scene.spacer.getVisibility());
            assertTrue(scene.bar.getBackground() instanceof ColorDrawable);
            assertNotSame(original, scene.bar.getBackground());
            assertEquals(Color.TRANSPARENT, ((ColorDrawable) scene.bar.getBackground()).getColor());

            // A pass is repeated on every layout; a second one changes nothing.
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, scene.spacer.getVisibility());
            assertEquals(Color.TRANSPARENT, ((ColorDrawable) scene.bar.getBackground()).getColor());

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.INVISIBLE, scene.spacer.getVisibility());
            assertSame("the bar's own background must be the very drawable TikTok set",
                    original, scene.bar.getBackground());
        }
    }

    /**
     * The lens sits behind the selected tab, in from the pill's top and bottom and the tab's
     * sides, and with animations off it jumps straight to the next tab picked. A selection change
     * is noticed before the next frame, and the listener that notices it goes once the bar has
     * another background.
     */


    /** With animations on, the lens slides to the next tab, quick off the mark and easing in. */


    /**
     * Picking a tab can hand the bar a new lens. It slides on from where the bar's last lens was
     * moments ago, and a lens that comes back after a while just appears behind its tab.
     */


    /**
     * A still screen draws nothing, so a lens that sat behind its tab for a while had last been
     * drawn long before the next tap. The lens that replaced it then jumped (S22, 2026-10-23, #231).
     * The frame after the tap counts as the old lens's last moment on screen.
     */


    /** A frame with no tab selected between two taps doesn't make the lens jump either. */


    /**
     * TikTok's main thread stalls for a few hundred ms building a tab's page the first time it
     * opens, and a slide timed by the clock alone finished unseen: the frame after the stall
     * showed the lens already behind the new tab (S22, 2026-10-23, the first tap from Home onto
     * Inbox, #231). The slide carries on from where it was shown, and a bar out of sight for
     * longer than its memory lets the slide finish.
     */


    @Test
    public void aBackgroundTikTokSetInTheMeantimeIsNotOverwrittenOnTheWayBack() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Scene scene = new Scene(activity, View.VISIBLE, Color.BLACK);
            VideoOverlayHider.applyTo(activity);
            ColorDrawable theirs = new ColorDrawable(Color.RED);
            scene.bar.setBackground(theirs);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            VideoOverlayHider.applyTo(activity);
            assertSame(theirs, scene.bar.getBackground());
            assertEquals(View.VISIBLE, scene.spacer.getVisibility());
        }
    }

    @Test
    public void aSpacerTikTokHadAlreadyRemovedStaysRemovedWhenTheSwitchGoesOff() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Scene scene = new Scene(activity, View.GONE, Color.BLACK);
            VideoOverlayHider.applyTo(activity);
            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, scene.spacer.getVisibility());
        }
    }

    private static final int BAND_ID = 0x7f0a0c30;

    /**
     * The Following tab (#232): TikTok sizes a band at the foot of that feed to the bar's height
     * and paints it with the theme's background, so with the bar clear the video still ended at
     * a black strip there. The band goes invisible, keeps the height TikTok writes into it, and
     * comes back with the switch off. A page without one isn't called a broken hook.
     */
    @Test
    public void theFollowingFeedsBandUnderTheBarGoesAndComesBack() {
        VideoOverlayHider.resolveForTests("47.7.3:wwo", BAND_ID);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Scene scene = new Scene(activity, View.GONE, Color.BLACK);
            View band = new View(activity);
            band.setId(BAND_ID);
            band.setBackgroundColor(Color.BLACK);
            scene.root.addView(band, 1, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, 138, android.view.Gravity.BOTTOM));

            VideoOverlayHider.applyTo(activity);
            assertEquals("the band still covers the video under the clear bar",
                    View.INVISIBLE, band.getVisibility());
            // TikTok writes the bar's height into it again whenever the bar changes.
            band.getLayoutParams().height = 140;
            band.requestLayout();
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.INVISIBLE, band.getVisibility());
            assertEquals(140, band.getLayoutParams().height);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.VISIBLE, band.getVisibility());

            scene.root.removeView(band);
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            HookStatus.clear();
            VideoOverlayHider.applyTo(activity);
            assertTrue("a page without the band called the overlay hooks broken: "
                            + HookStatus.missing("overlay"),
                    HookStatus.missing("overlay").stream().noneMatch(line -> line.contains("47.7.3:wwo")));
        } finally {
            VideoOverlayHider.resolveForTests("47.7.3:wwo", 0);
            HookStatus.clear();
        }
    }

    @Test
    public void theSpacerIsPutBackWhenTheCollapseMovedTheCaptionUnderTheBar() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Scene scene = new Scene(activity, View.VISIBLE, Color.BLACK);
            scene.bar.layout(0, 900, 1080, 1000);
            // With the spacer in place the caption frame ends above the bar.
            scene.anchor.layout(0, 700, 1080, 880);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, scene.spacer.getVisibility());

            // The collapse let the cell grow and TikTok's layout carried the caption down with it.
            scene.anchor.layout(0, 800, 1080, 1000);
            VideoOverlayHider.applyTo(activity);
            assertEquals("the spacer must come back when the caption ended up under the bar",
                    View.VISIBLE, scene.spacer.getVisibility());
            assertFalse(SeeThroughBottomBar.collapseAllowed());
            assertEquals("the bar stays clear",
                    Color.TRANSPARENT, ((ColorDrawable) scene.bar.getBackground()).getColor());

            // Later passes leave the spacer be, until the switch is turned off and on again.
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.VISIBLE, scene.spacer.getVisibility());
            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            VideoOverlayHider.applyTo(activity);
            assertTrue(SeeThroughBottomBar.collapseAllowed());
            Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, scene.spacer.getVisibility());
        }
    }

    @Test
    public void aCaptionThatStaysAboveTheBarKeepsTheCollapse() {
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            Scene scene = new Scene(activity, View.VISIBLE, Color.BLACK);
            scene.bar.layout(0, 900, 1080, 1000);
            scene.anchor.layout(0, 700, 1080, 880);
            VideoOverlayHider.applyTo(activity);
            VideoOverlayHider.applyTo(activity);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, scene.spacer.getVisibility());
            assertTrue(SeeThroughBottomBar.collapseAllowed());
        }
    }

    private static final int STRIP_ID = 0x7f0a0c24;
    private static final int SEEK_BAR_ID = 0x7f0a0c2f;
    private static final int COLUMN_ID = 0x7f0a0c25;
    private static final int LAYER_ID = 0x7f0a0c26;

    /**
     * The main feed as the S22 lays it out (2026-10-13): the cell's own spacer is already gone,
     * and the room kept for the bar is the 138 px strip under the pager in a 2181 px column, with
     * the bar over it. The strip goes, the pager gets its room once the column is laid out again,
     * and the cell's widget layer goes up by the same 138 so the caption stays where it was. The
     * guard, measuring after that lift, keeps the collapse. Off puts the strip and the layer back.
     */


    private static final int LIVE_NAME_ID = 0x7f0a0c27;

    /**
     * A LIVE preview in For You (#250, the reporter's S23 Ultra layout): the cell has no widget
     * layer, and the room's name and card sit in a cell-wide layer of their own, laid out against
     * the cell's bottom. That layer goes up by the strip's height like a video's widget layer, the
     * picture behind it stays where it is, and off puts it back.
     */
    @Test
    public void aLivePreviewsCardStaysAboveTheBar() {
        VideoOverlayHider.resolveForTests("47.7.3:col", STRIP_ID);
        VideoOverlayHider.resolveForTests("viewpager_container", COLUMN_ID);
        VideoOverlayHider.resolveForTests("widget_container", LAYER_ID);
        VideoOverlayHider.resolveForTests("tv_live_nickname", LIVE_NAME_ID);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            FrameLayout root = new FrameLayout(activity);
            LinearLayout column = new LinearLayout(activity);
            column.setId(COLUMN_ID);
            column.setOrientation(LinearLayout.VERTICAL);
            FrameLayout cell = new FrameLayout(activity);
            cell.setId(CELL_ID);
            column.addView(cell, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            View strip = new View(activity);
            strip.setId(STRIP_ID);
            column.addView(strip, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 138));
            View picture = new FrameLayout(activity);
            cell.addView(picture);
            FrameLayout info = new FrameLayout(activity);
            cell.addView(info);
            FrameLayout card = new FrameLayout(activity);
            info.addView(card, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, 305, android.view.Gravity.BOTTOM));
            View name = new View(activity);
            name.setId(LIVE_NAME_ID);
            card.addView(name, new FrameLayout.LayoutParams(191, 62));
            root.addView(column);
            View bar = new FrameLayout(activity);
            bar.setId(BAR_ID);
            bar.setBackgroundColor(Color.BLACK);
            root.addView(bar, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, 138, android.view.Gravity.BOTTOM));
            activity.setContentView(root);
            layOut(root);
            assertEquals(2043, card.getBottom());

            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, strip.getVisibility());
            assertEquals(2181, cell.getHeight());
            assertEquals("the LIVE card went under the bar with the room", -138f, info.getTranslationY(), 0f);
            assertEquals("the picture fills the room", 0f, picture.getTranslationY(), 0f);

            layOut(root);
            VideoOverlayHider.applyTo(activity);
            assertEquals("the card ends where it did, on the bar's top edge",
                    2043f, card.getBottom() + info.getTranslationY(), 0f);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.VISIBLE, strip.getVisibility());
            assertEquals(0f, info.getTranslationY(), 0f);
        } finally {
            VideoOverlayHider.resolveForTests("47.7.3:col", 0);
            VideoOverlayHider.resolveForTests("viewpager_container", 0);
            VideoOverlayHider.resolveForTests("widget_container", 0);
            VideoOverlayHider.resolveForTests("tv_live_nickname", 0);
        }
    }

    private static final int DRAMA_TIPS_ID = 0x7f0a0c28;

    /**
     * A mini drama in For You (#250): its "Tap to watch this drama" row and title sit in a layer
     * beside the widget layer, so both go up by the strip's height, and a cell whose drama row
     * TikTok left gone keeps that layer where it is.
     */
    @Test
    public void aDramasInfoBesideTheWidgetLayerGoesUpWithIt() {
        VideoOverlayHider.resolveForTests("47.7.3:col", STRIP_ID);
        VideoOverlayHider.resolveForTests("viewpager_container", COLUMN_ID);
        VideoOverlayHider.resolveForTests("widget_container", LAYER_ID);
        VideoOverlayHider.resolveForTests("tv_drama_tips", DRAMA_TIPS_ID);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            FrameLayout root = new FrameLayout(activity);
            LinearLayout column = new LinearLayout(activity);
            column.setId(COLUMN_ID);
            column.setOrientation(LinearLayout.VERTICAL);
            StackedPager pager = new StackedPager(activity);
            column.addView(pager, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            View strip = new View(activity);
            strip.setId(STRIP_ID);
            column.addView(strip, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 138));
            FrameLayout[] layers = new FrameLayout[2];
            FrameLayout[] infos = new FrameLayout[2];
            View[] tips = new View[2];
            for (int i = 0; i < 2; i++) {
                FrameLayout cell = new FrameLayout(activity);
                cell.setId(CELL_ID);
                layers[i] = new FrameLayout(activity);
                layers[i].setId(LAYER_ID);
                cell.addView(layers[i]);
                infos[i] = new FrameLayout(activity);
                cell.addView(infos[i]);
                tips[i] = new View(activity);
                tips[i].setId(DRAMA_TIPS_ID);
                infos[i].addView(tips[i], new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, 62, android.view.Gravity.BOTTOM));
                pager.addView(cell);
            }
            tips[1].setVisibility(View.GONE);
            root.addView(column);
            View bar = new FrameLayout(activity);
            bar.setId(BAR_ID);
            bar.setBackgroundColor(Color.BLACK);
            root.addView(bar, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, 138, android.view.Gravity.BOTTOM));
            activity.setContentView(root);
            layOut(root);
            VideoOverlayHider.applyTo(activity);
            layOut(root);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, strip.getVisibility());
            assertEquals(-138f, layers[0].getTranslationY(), 0f);
            assertEquals("the drama row went under the bar with the room", -138f, infos[0].getTranslationY(), 0f);
            assertEquals("a layer with no drama row shown stays put", 0f, infos[1].getTranslationY(), 0f);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals(0f, infos[0].getTranslationY(), 0f);
            assertEquals(0f, layers[0].getTranslationY(), 0f);
        } finally {
            VideoOverlayHider.resolveForTests("47.7.3:col", 0);
            VideoOverlayHider.resolveForTests("viewpager_container", 0);
            VideoOverlayHider.resolveForTests("widget_container", 0);
            VideoOverlayHider.resolveForTests("tv_drama_tips", 0);
        }
    }

    private static final int SWIPE_HINT_ID = 0x7f0a95f2;

    /**
     * A suggested account card in For You (#261, S22 2026-10-27): the page has no cell id and its
     * "Swipe up to skip" line sits on the page's bottom edge inside one full-size layout, so that
     * layout goes up by the strip's height. A card whose line TikTok left gone stays put.
     */
    @Test
    public void aCardsSwipeHintGoesUpWithTheRoom() {
        VideoOverlayHider.resolveForTests("47.7.3:col", STRIP_ID);
        VideoOverlayHider.resolveForTests("viewpager_container", COLUMN_ID);
        VideoOverlayHider.resolveForTests("widget_container", LAYER_ID);
        VideoOverlayHider.resolveForTests("tv_swipe_up", SWIPE_HINT_ID);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            FrameLayout root = new FrameLayout(activity);
            LinearLayout column = new LinearLayout(activity);
            column.setId(COLUMN_ID);
            column.setOrientation(LinearLayout.VERTICAL);
            StackedPager pager = new StackedPager(activity);
            column.addView(pager, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            View strip = new View(activity);
            strip.setId(STRIP_ID);
            column.addView(strip, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 138));
            FrameLayout cell = new FrameLayout(activity);
            cell.setId(CELL_ID);
            FrameLayout layer = new FrameLayout(activity);
            layer.setId(LAYER_ID);
            cell.addView(layer);
            View cellHint = new View(activity);
            cellHint.setId(SWIPE_HINT_ID);
            cell.addView(cellHint);
            pager.addView(cell);
            FrameLayout[] cards = new FrameLayout[2];
            View[] hints = new View[2];
            for (int i = 0; i < 2; i++) {
                FrameLayout page = new FrameLayout(activity);
                cards[i] = new FrameLayout(activity);
                page.addView(cards[i]);
                hints[i] = new View(activity);
                hints[i].setId(SWIPE_HINT_ID);
                cards[i].addView(hints[i], new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, 51, android.view.Gravity.BOTTOM));
                pager.addView(page);
            }
            hints[1].setVisibility(View.GONE);
            root.addView(column);
            View bar = new FrameLayout(activity);
            bar.setId(BAR_ID);
            bar.setBackgroundColor(Color.BLACK);
            root.addView(bar, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, 138, android.view.Gravity.BOTTOM));
            activity.setContentView(root);
            layOut(root);
            VideoOverlayHider.applyTo(activity);
            layOut(root);
            VideoOverlayHider.applyTo(activity);
            assertEquals(View.GONE, strip.getVisibility());
            assertEquals(-138f, layer.getTranslationY(), 0f);
            assertEquals("the swipe hint went under the bar with the room", -138f, cards[0].getTranslationY(), 0f);
            assertEquals("a card with no hint shown stays put", 0f, cards[1].getTranslationY(), 0f);
            assertEquals("a video cell holding the line moves by its layers only", 0f, cell.getTranslationY(), 0f);

            hints[0].setVisibility(View.GONE);
            VideoOverlayHider.applyTo(activity);
            assertEquals("the card goes back once its line is gone", 0f, cards[0].getTranslationY(), 0f);
            hints[0].setVisibility(View.VISIBLE);
            VideoOverlayHider.applyTo(activity);
            assertEquals(-138f, cards[0].getTranslationY(), 0f);

            Settings.SEE_THROUGH_BOTTOM_BAR.save(false);
            VideoOverlayHider.applyTo(activity);
            assertEquals(0f, cards[0].getTranslationY(), 0f);
            assertEquals(0f, layer.getTranslationY(), 0f);
        } finally {
            VideoOverlayHider.resolveForTests("47.7.3:col", 0);
            VideoOverlayHider.resolveForTests("viewpager_container", 0);
            VideoOverlayHider.resolveForTests("widget_container", 0);
            VideoOverlayHider.resolveForTests("tv_swipe_up", 0);
        }
    }

    /**
     * The switch turned on with TikTok running (S22, 2026-10-20): the guard had measured the
     * caption clear of the bar, so it was armed, and TikTok then showed the strip again. The pass
     * before TikTok's layout found the strip shown and the layer no longer lifted while the cell
     * still had the strip's room, blamed the caption and kept the strip until a restart. Until
     * the column has given the pager the room again nothing is judged.
     */
    @Test
    public void aStripTikTokShowsAgainDoesNotEndTheCollapse() {
        VideoOverlayHider.resolveForTests("47.7.3:col", STRIP_ID);
        VideoOverlayHider.resolveForTests("viewpager_container", COLUMN_ID);
        VideoOverlayHider.resolveForTests("widget_container", LAYER_ID);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            FrameLayout root = new FrameLayout(activity);
            LinearLayout column = new LinearLayout(activity);
            column.setId(COLUMN_ID);
            column.setOrientation(LinearLayout.VERTICAL);
            FrameLayout cell = new FrameLayout(activity);
            cell.setId(CELL_ID);
            column.addView(cell, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            View strip = new View(activity);
            strip.setId(STRIP_ID);
            column.addView(strip, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 138));
            FrameLayout layer = new FrameLayout(activity);
            layer.setId(LAYER_ID);
            cell.addView(layer);
            View anchor = new FrameLayout(activity);
            anchor.setId(ANCHOR_ID);
            layer.addView(anchor, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, 161, android.view.Gravity.BOTTOM));
            root.addView(column);
            View bar = new FrameLayout(activity);
            bar.setId(BAR_ID);
            bar.setBackgroundColor(Color.BLACK);
            root.addView(bar, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, 138, android.view.Gravity.BOTTOM));
            activity.setContentView(root);
            layOut(root);
            VideoOverlayHider.applyTo(activity);
            layOut(root);
            VideoOverlayHider.applyTo(activity);
            assertEquals(-138f, layer.getTranslationY(), 0f);

            strip.setVisibility(View.VISIBLE);
            VideoOverlayHider.applyTo(activity);
            assertTrue("a strip waiting for TikTok's layout isn't blamed on the caption",
                    SeeThroughBottomBar.collapseAllowed());
            assertEquals(View.GONE, strip.getVisibility());

            layOut(root);
            VideoOverlayHider.applyTo(activity);
            assertEquals(2181, cell.getHeight());
            assertEquals(-138f, layer.getTranslationY(), 0f);
            assertTrue(SeeThroughBottomBar.collapseAllowed());
        } finally {
            VideoOverlayHider.resolveForTests("47.7.3:col", 0);
            VideoOverlayHider.resolveForTests("viewpager_container", 0);
            VideoOverlayHider.resolveForTests("widget_container", 0);
        }
    }

    /**
     * TikTok's pager in short: the cells stacked a page apart and the pager scrolled to the
     * current one, the way VerticalViewPager lays them out (S22, 2026-10-21: cells at 6129, 8172
     * and 10215 in a 2043 pager).
     */
    private static final class StackedPager extends FrameLayout {
        StackedPager(Context context) {
            super(context);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int page = bottom - top;
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).layout(0, i * page, right - left, (i + 1) * page);
            }
        }
    }

    /**
     * The switch turned on with TikTok running, then a swipe (S22, 2026-10-21): the first pass
     * measured the next cell's caption clear of the bar while it waited a page below, and halfway
     * through the swipe that caption crossed the bar's top edge (1555 to 2744 against 2043), so
     * the guard blamed the collapse and kept the strip until a restart. Only a cell the pager has
     * settled on is judged.
     */
    @Test
    public void aCellHalfwayThroughASwipeDoesNotEndTheCollapse() {
        VideoOverlayHider.resolveForTests("47.7.3:col", STRIP_ID);
        VideoOverlayHider.resolveForTests("viewpager_container", COLUMN_ID);
        VideoOverlayHider.resolveForTests("widget_container", LAYER_ID);
        Settings.SEE_THROUGH_BOTTOM_BAR.save(true);
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            Utils.setContext(activity);
            FrameLayout root = new FrameLayout(activity);
            LinearLayout column = new LinearLayout(activity);
            column.setId(COLUMN_ID);
            column.setOrientation(LinearLayout.VERTICAL);
            StackedPager pager = new StackedPager(activity);
            column.addView(pager, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
            View strip = new View(activity);
            strip.setId(STRIP_ID);
            column.addView(strip, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 138));
            FrameLayout[] layers = new FrameLayout[2];
            View[] anchors = new View[2];
            for (int i = 0; i < layers.length; i++) {
                FrameLayout cell = new FrameLayout(activity);
                cell.setId(CELL_ID);
                layers[i] = new FrameLayout(activity);
                layers[i].setId(LAYER_ID);
                cell.addView(layers[i]);
                anchors[i] = new FrameLayout(activity);
                anchors[i].setId(ANCHOR_ID);
                layers[i].addView(anchors[i], new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, 1189, android.view.Gravity.BOTTOM));
                pager.addView(cell);
            }
            root.addView(column);
            View bar = new FrameLayout(activity);
            bar.setId(BAR_ID);
            bar.setBackgroundColor(Color.BLACK);
            root.addView(bar, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, 138, android.view.Gravity.BOTTOM));
            activity.setContentView(root);
            layOut(root);
            VideoOverlayHider.applyTo(activity);
            layOut(root);
            VideoOverlayHider.applyTo(activity);
            assertEquals(2181, pager.getHeight());
            assertEquals(-138f, layers[1].getTranslationY(), 0f);
            assertTrue(SeeThroughBottomBar.collapseAllowed());

            // Halfway up to the next video, that cell's top at 701.
            pager.scrollTo(0, 2181 - 701);
            VideoOverlayHider.applyTo(activity);
            assertTrue("a cell still moving isn't blamed on the collapse",
                    SeeThroughBottomBar.collapseAllowed());
            assertEquals(View.GONE, strip.getVisibility());

            pager.scrollTo(0, 2181);
            VideoOverlayHider.applyTo(activity);
            assertTrue(SeeThroughBottomBar.collapseAllowed());
            assertEquals(View.GONE, strip.getVisibility());
            assertEquals("the next caption ends on the bar's top edge", 2043f,
                    ((View) anchors[1].getParent().getParent()).getTop() - pager.getScrollY()
                            + anchors[1].getBottom() + layers[1].getTranslationY(), 0f);
        } finally {
            VideoOverlayHider.resolveForTests("47.7.3:col", 0);
            VideoOverlayHider.resolveForTests("viewpager_container", 0);
            VideoOverlayHider.resolveForTests("widget_container", 0);
        }
    }

    private static void layOut(View root) {
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2181, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1080, 2181);
    }

    @Test
    public void onlyAnOverlayThatWasClearBeforeTheCollapseIsBlamedAfterIt() {
        try (var controller = Robolectric.buildActivity(Activity.class).setup().visible()) {
            Activity activity = controller.get();
            FrameLayout root = new FrameLayout(activity);
            View bar = new View(activity);
            View tall = new View(activity);
            View fresh = new View(activity);
            root.addView(bar);
            root.addView(tall);
            root.addView(fresh);
            activity.setContentView(root);
            bar.layout(0, 900, 1080, 1000);
            // Already reaches under the bar with the spacer in place: nothing to learn from it.
            tall.layout(0, 0, 1080, 1000);
            SeeThroughBottomBar.judge(bar, Arrays.asList(tall), false);
            assertFalse(SeeThroughBottomBar.judge(bar, Arrays.asList(tall), true));
            // Never measured before, so never blamed.
            fresh.layout(0, 800, 1080, 1000);
            assertFalse(SeeThroughBottomBar.judge(bar, Arrays.asList(fresh), true));
            assertTrue(SeeThroughBottomBar.collapseAllowed());
        }
    }

    @Test
    public void anOverlayInAnotherCellIsNotJudged() {
        assertFalse(SeeThroughBottomBar.reachesUnder(1200f, 1900f, 900f));
        assertFalse(SeeThroughBottomBar.reachesUnder(-800f, -100f, 900f));
        assertFalse(SeeThroughBottomBar.reachesUnder(700f, 901f, 900f));
        assertTrue(SeeThroughBottomBar.reachesUnder(700f, 960f, 900f));
    }
}
