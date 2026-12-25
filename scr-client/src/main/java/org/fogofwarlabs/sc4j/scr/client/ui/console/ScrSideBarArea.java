package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.client.hud.HudArea;
import org.fogofwarlabs.sc4j.engine.client.hud.HudPart;
import org.fogofwarlabs.sc4j.engine.client.hud.HudPressHandler;
import org.fogofwarlabs.sc4j.engine.client.ui.Widget;
import org.fogofwarlabs.sc4j.scr.client.ui.observer.ReplaySideBar;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Fills a part of SC:R's HUD with the replay side bar of the observer console ({@link ReplaySideBar}), which {@link ConsoleView} draws, and runs
 * the presses on it: its {@link HudArea} takes the points of the shown bar and is not solid, so the HUD takes only the left presses on the bar
 * and the other buttons on it go on to the map. A left press presses the icon under the pointer, and a release on the bar runs the action the
 * bar gives for it ({@link ReplaySideBar#release}). A release elsewhere, also under the cover of a game popup over the bar
 * ({@link ScrGamePopupCover}), and a press the HUD drops end the bar's press and run nothing. The area tests its points in window coordinates,
 * so the layout gives it no bounds.
 */
public final class ScrSideBarArea implements HudPart, HudPressHandler {
    /**
     * The replay side bar a {@link ScrSideBarArea} presses and where the bar lies in the window.
     */
    public interface Bar {
        /**
         * @return the replay side bar and the visibility of the panes it shows and hides
         */
        @NotNull ReplaySideBar getReplaySideBar();

        /**
         * Tells whether a screen point lies on the shown replay side bar, whose clicks the game view does not get.
         *
         * @param screenX the screen x
         * @param screenY the screen y
         * @return {@code true} if the point is on the bar, {@code false} otherwise
         */
        boolean isSideBarHit(float screenX, float screenY);

        /**
         * Finds the side bar icon under a screen point of the replay console.
         *
         * @param screenX the screen x
         * @param screenY the screen y
         * @return the icon, or {@code null} off the icons, off the bar, outside a replay or while the bar is hidden
         */
        ReplaySideBar.@Nullable Button findSideBarButton(float screenX, float screenY);
    }


    private final @NotNull Bar bar;
    private final @NotNull Consumer<ReplaySideBar.@NotNull Action> actions;

    private final @NotNull HudArea area;

    /**
     * Creates a {@link ScrSideBarArea} instance with an area at the layer's origin that takes the points of the shown bar.
     *
     * @param bar     the replay side bar and where it lies in the window
     * @param actions runs the action a released icon gives besides the bar's own panes
     */
    public ScrSideBarArea(@NotNull Bar bar, @NotNull Consumer<ReplaySideBar.@NotNull Action> actions) {
        this.bar     = bar;
        this.actions = actions;

        this.area = new HudArea((area, x, y) -> bar.isSideBarHit(area.getLeft() + x, area.getTop() + y), this, false);
    }

    /**
     * @return the widget that shows the part in the HUD layer, the same widget for the whole life of the part
     */
    @Override
    public @NotNull Widget getWidget() {
        return this.area;
    }


    /**
     * Called when a left press goes to the area.
     *
     * @param area the pressed area
     * @param x    the x relative to the area's left edge
     * @param y    the y relative to the area's top edge
     * @return {@code false}
     */
    @Override
    public boolean onPressed(@NotNull HudArea area, float x, float y) {
        this.bar.getReplaySideBar().press(this.findButton(area, x, y));

        return false;
    }

    /**
     * Called when the press of the area is released, on the area or elsewhere. Only a release on the area can activate it.
     * <p>
     * A release on the area runs the action of the icon under the pointer.
     *
     * @param area   the released area
     * @param x      the x relative to the area's left edge
     * @param y      the y relative to the area's top edge
     * @param inside {@code true} if the release lies on the area, {@code false} otherwise
     * @return {@code false}
     */
    @Override
    public boolean onReleased(@NotNull HudArea area, float x, float y, boolean inside) {
        ReplaySideBar sideBar = this.bar.getReplaySideBar();

        if (!inside) {
            sideBar.release(null);

            return false;
        }

        this.actions.accept(sideBar.release(this.findButton(area, x, y)));

        return false;
    }

    /**
     * Called when the layer drops the press of the area without a release, for example when the area is hidden or the HUD closes. Nothing
     * activates.
     *
     * @param area the area whose press ended
     */
    @Override
    public void onPressCanceled(@NotNull HudArea area) {
        this.bar.getReplaySideBar().release(null);
    }

    /**
     * Finds the bar's icon under a point of the area.
     *
     * @param area the area
     * @param x    the x relative to the area's left edge
     * @param y    the y relative to the area's top edge
     * @return the icon, or {@code null} off the icons
     */
    private ReplaySideBar.@Nullable Button findButton(@NotNull HudArea area, float x, float y) {
        return this.bar.findSideBarButton(area.getLeft() + x, area.getTop() + y);
    }
}
