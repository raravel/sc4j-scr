package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.base.exception.IgnoreException;
import org.fogofwarlabs.sc4j.engine.client.hud.HudLayer;
import org.fogofwarlabs.sc4j.engine.client.hud.HudTexts;
import org.fogofwarlabs.sc4j.engine.client.ui.theme.Theme;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Holds SC:R's HUD: the parts of the engine's roles ({@link HudLayer}) and two parts of SC:R's own over them, the replay side bar
 * ({@link ScrSideBarArea}) and on top the cover of a game popup ({@link ScrGamePopupCover}). The two parts test their points in window coordinates,
 * so they stay at the layer's origin without size, and the parts of the roles go under them whenever they are set. Without a replay side bar it
 * holds only the cover of a game popup over the parts of the roles that are set.
 */
public final class ScrHudLayer extends HudLayer {
    private final @Nullable ScrSideBarArea sideBar;
    private final @NotNull ScrGamePopupCover popupCover;

    /**
     * Creates a {@link ScrHudLayer} instance with the replay side bar, if any, and the cover of a game popup, without the parts of the roles and
     * with the engine's standard layout.
     *
     * @param theme      the theme of the HUD
     * @param texts      the engine texts of the run's locale, which the engine parts show
     * @param sideBar    the replay side bar, or {@code null} for none
     * @param popupCover the cover of a game popup
     */
    public ScrHudLayer(@NotNull Theme theme, @NotNull HudTexts texts, @Nullable ScrSideBarArea sideBar, @NotNull ScrGamePopupCover popupCover) {
        super(theme, texts);

        this.sideBar    = sideBar;
        this.popupCover = popupCover;

        if (sideBar != null) {
            this.add(sideBar.getWidget());
        }

        this.add(popupCover.getWidget());
    }

    /**
     * Disposes resources.
     * <p>
     * Cancels the press a part holds ({@link #cancelPress}), then closes every part the HUD holds.
     * <p>
     * Then closes the cover of a game popup and the replay side bar, if any.
     */
    @Override
    public void close() {
        ScrSideBarArea sideBar = this.sideBar;

        IgnoreException.execute(
                super::close,
                this.popupCover::close,
                () -> {
                    if (sideBar != null) {
                        sideBar.close();
                    }
                }
        );
    }
}
