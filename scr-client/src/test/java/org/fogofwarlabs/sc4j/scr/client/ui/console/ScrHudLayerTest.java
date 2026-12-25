package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.input.InputEvent;
import org.fogofwarlabs.sc4j.engine.client.input.PointerButton;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ReplaySideBar;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tests SC:R's HUD layer: the replay side bar runs an icon released on it, ends a press released elsewhere, dropped or closed without its action
 * and takes only its left presses, the cover of a game popup takes every button and covers the bar, the parts of the roles go under both, and a
 * HUD without the console's parts holds only the cover.
 */
final class ScrHudLayerTest {
    /**
     * The window position of the test bar's top left corner, at the page scale of one.
     */
    private static final float BAR_LEFT = 600;
    private static final float BAR_TOP = 100;
    /**
     * A window point off the bar.
     */
    private static final float OFF_BAR = 10;

    /**
     * The replay side bar at {@link #BAR_LEFT}, {@link #BAR_TOP}, always shown.
     */
    private static final class TestBar implements ScrSideBarArea.Bar {
        private final @NotNull ReplaySideBar sideBar;

        private TestBar() {
            this.sideBar = new ReplaySideBar();
        }

        @Override
        public @NotNull ReplaySideBar getReplaySideBar() {
            return this.sideBar;
        }

        @Override
        public boolean isSideBarHit(float screenX, float screenY) {
            return screenX >= BAR_LEFT && screenY >= BAR_TOP && screenX < BAR_LEFT + ReplaySideBar.WIDTH && screenY < BAR_TOP + ReplaySideBar.HEIGHT;
        }

        @Override
        public ReplaySideBar.@Nullable Button findSideBarButton(float screenX, float screenY) {
            return ReplaySideBar.findButton(screenX - BAR_LEFT, screenY - BAR_TOP);
        }
    }

    private static float getIconX() {
        return BAR_LEFT + ReplaySideBar.ICON_LEFT + ReplaySideBar.ICON / 2;
    }

    private static float getIconY(ReplaySideBar.@NotNull Button button) {
        return BAR_TOP + ReplaySideBar.getButtonTop(button) + ReplaySideBar.ICON / 2;
    }

    private static @NotNull InputEvent createPress(@NotNull PointerButton button, float x, float y) {
        return InputEvent.createButtonPressed(button, 0, x, y, false);
    }

    private static @NotNull InputEvent createRelease(@NotNull PointerButton button, float x, float y) {
        return InputEvent.createButtonReleased(button, 0, x, y);
    }

    private static @NotNull ScrHudLayer createHud(@NotNull TestBar bar, @NotNull AtomicBoolean popupOpen,
                                                  @NotNull List<ReplaySideBar.@NotNull Action> actions) {
        return createHud(new ScrSideBarArea(bar, actions::add), new ScrGamePopupCover(popupOpen::get));
    }

    private static @NotNull ScrHudLayer createHud(@Nullable ScrSideBarArea sideBar, @NotNull ScrGamePopupCover popupCover) {
        return new ScrHudLayer(Theme.builder().build(), new HudTexts(Locale.ENGLISH), sideBar, popupCover);
    }

    @Test
    void side_bar_runs_the_action_of_an_icon_pressed_and_released_on_it() {
        TestBar bar = new TestBar();
        List<ReplaySideBar.Action> actions = new ArrayList<>();
        ScrHudLayer hud = createHud(bar, new AtomicBoolean(), actions);
        float x = getIconX();
        float y = getIconY(ReplaySideBar.Button.DIPLOMACY);

        Assertions.assertTrue(hud.handleInput(createPress(PointerButton.LEFT, x, y)));
        Assertions.assertEquals(ReplaySideBar.Button.DIPLOMACY, bar.getReplaySideBar().getPressed());
        Assertions.assertTrue(hud.handleInput(createRelease(PointerButton.LEFT, x, y)));
        Assertions.assertEquals(List.of(ReplaySideBar.Action.OPEN_DIPLOMACY), actions);
        Assertions.assertNull(bar.getReplaySideBar().getPressed());
    }

    @Test
    void side_bar_runs_nothing_for_a_press_released_off_the_bar() {
        TestBar bar = new TestBar();
        List<ReplaySideBar.Action> actions = new ArrayList<>();
        ScrHudLayer hud = createHud(bar, new AtomicBoolean(), actions);

        hud.handleInput(createPress(PointerButton.LEFT, getIconX(), getIconY(ReplaySideBar.Button.DIPLOMACY)));

        Assertions.assertTrue(hud.handleInput(createRelease(PointerButton.LEFT, OFF_BAR, OFF_BAR)), "the HUD takes the release of its press");
        Assertions.assertEquals(List.of(), actions);
        Assertions.assertNull(bar.getReplaySideBar().getPressed(), "the release off the bar ends the bar's press");
        Assertions.assertFalse(hud.handleInput(createPress(PointerButton.LEFT, OFF_BAR, OFF_BAR)), "the ended press leaves the map its presses");
    }

    @Test
    void side_bar_runs_nothing_for_a_press_released_under_an_open_popup() {
        TestBar bar = new TestBar();
        AtomicBoolean popupOpen = new AtomicBoolean();
        List<ReplaySideBar.Action> actions = new ArrayList<>();
        ScrHudLayer hud = createHud(bar, popupOpen, actions);
        float x = getIconX();
        float y = getIconY(ReplaySideBar.Button.MENU);

        hud.handleInput(createPress(PointerButton.LEFT, x, y));
        popupOpen.set(true);

        Assertions.assertTrue(hud.handleInput(createRelease(PointerButton.LEFT, x, y)));
        Assertions.assertEquals(List.of(), actions);
        Assertions.assertNull(bar.getReplaySideBar().getPressed());
    }

    @Test
    void side_bar_leaves_the_map_its_presses_after_a_lost_release() {
        TestBar bar = new TestBar();
        List<ReplaySideBar.Action> actions = new ArrayList<>();
        ScrHudLayer hud = createHud(bar, new AtomicBoolean(), actions);

        hud.handleInput(createPress(PointerButton.LEFT, getIconX(), getIconY(ReplaySideBar.Button.DIPLOMACY)));

        Assertions.assertFalse(hud.handleInput(createPress(PointerButton.LEFT, OFF_BAR, OFF_BAR)));
        Assertions.assertNull(bar.getReplaySideBar().getPressed(), "the press elsewhere ends the bar's press");
        Assertions.assertFalse(hud.handleInput(createRelease(PointerButton.LEFT, OFF_BAR, OFF_BAR)));
        Assertions.assertEquals(List.of(), actions);
    }

    @Test
    void side_bar_ends_its_press_without_its_action_when_the_hud_cancels_it() {
        TestBar bar = new TestBar();
        List<ReplaySideBar.Action> actions = new ArrayList<>();
        ScrHudLayer hud = createHud(bar, new AtomicBoolean(), actions);
        float x = getIconX();
        float y = getIconY(ReplaySideBar.Button.DIPLOMACY);

        hud.handleInput(createPress(PointerButton.LEFT, x, y));
        hud.cancelPress();

        Assertions.assertNull(bar.getReplaySideBar().getPressed());
        Assertions.assertFalse(hud.handleInput(createRelease(PointerButton.LEFT, x, y)), "the dropped press takes no release");
        Assertions.assertEquals(List.of(), actions);
    }

    @Test
    void side_bar_ends_its_press_without_its_action_when_the_hud_closes() {
        TestBar bar = new TestBar();
        List<ReplaySideBar.Action> actions = new ArrayList<>();
        ScrHudLayer hud = createHud(bar, new AtomicBoolean(), actions);

        hud.handleInput(createPress(PointerButton.LEFT, getIconX(), getIconY(ReplaySideBar.Button.DIPLOMACY)));
        hud.close();

        Assertions.assertNull(bar.getReplaySideBar().getPressed());
        Assertions.assertEquals(List.of(), actions);
    }

    @Test
    void side_bar_leaves_the_other_buttons_to_the_map() {
        TestBar bar = new TestBar();
        ScrHudLayer hud = createHud(bar, new AtomicBoolean(), new ArrayList<>());
        float x = getIconX();
        float y = getIconY(ReplaySideBar.Button.MAP);

        Assertions.assertFalse(hud.handleInput(createPress(PointerButton.RIGHT, x, y)));
        Assertions.assertFalse(hud.handleInput(createPress(PointerButton.MIDDLE, x, y)));
        Assertions.assertNull(bar.getReplaySideBar().getPressed());
    }

    @Test
    void popup_cover_takes_every_button_and_covers_the_side_bar() {
        TestBar bar = new TestBar();
        AtomicBoolean popupOpen = new AtomicBoolean(true);
        List<ReplaySideBar.Action> actions = new ArrayList<>();
        ScrHudLayer hud = createHud(bar, popupOpen, actions);
        float x = getIconX();
        float y = getIconY(ReplaySideBar.Button.DIPLOMACY);

        Assertions.assertTrue(hud.handleInput(createPress(PointerButton.LEFT, x, y)));
        Assertions.assertTrue(hud.handleInput(createRelease(PointerButton.LEFT, x, y)));
        Assertions.assertNull(bar.getReplaySideBar().getPressed(), "the cover keeps the press from the bar");
        Assertions.assertEquals(List.of(), actions);
        Assertions.assertTrue(hud.handleInput(createPress(PointerButton.RIGHT, OFF_BAR, OFF_BAR)));

        popupOpen.set(false);

        Assertions.assertFalse(hud.handleInput(createPress(PointerButton.RIGHT, OFF_BAR, OFF_BAR)));
    }

    @Test
    void parts_of_the_roles_go_under_the_side_bar_and_the_popup_cover() {
        AtomicBoolean popupOpen = new AtomicBoolean();
        List<ReplaySideBar.Action> actions = new ArrayList<>();
        ScrSideBarArea sideBar = new ScrSideBarArea(new TestBar(), actions::add);
        ScrGamePopupCover popupCover = new ScrGamePopupCover(popupOpen::get);
        ScrHudLayer hud = createHud(sideBar, popupCover);

        hud.setConsolePlate(new ScrConsolePlate((screenX, screenY) -> false));
        hud.setResourceDisplay(new ScrResourceDisplay());

        List<Widget> children = hud.getChildren();
        int count = children.size();

        Assertions.assertSame(sideBar.getWidget(), children.get(count - 2));
        Assertions.assertSame(popupCover.getWidget(), children.get(count - 1));
    }

    @Test
    void hud_without_the_console_parts_holds_only_the_popup_cover() {
        AtomicBoolean popupOpen = new AtomicBoolean();
        ScrGamePopupCover popupCover = new ScrGamePopupCover(popupOpen::get);
        ScrHudLayer hud = createHud(null, popupCover);
        List<Widget> children = hud.getChildren();
        float x = getIconX();
        float y = getIconY(ReplaySideBar.Button.DIPLOMACY);

        Assertions.assertNull(hud.getConsolePlate());
        Assertions.assertNull(hud.getMinimapDisplay());
        Assertions.assertSame(popupCover.getWidget(), children.get(children.size() - 1));
        Assertions.assertFalse(hud.handleInput(createPress(PointerButton.LEFT, x, y)), "no side bar takes the press");
        Assertions.assertFalse(hud.handleInput(createRelease(PointerButton.LEFT, x, y)));

        popupOpen.set(true);

        Assertions.assertTrue(hud.handleInput(createPress(PointerButton.RIGHT, OFF_BAR, OFF_BAR)), "the cover takes every button");

        hud.close();
    }
}
