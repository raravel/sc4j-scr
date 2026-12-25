package org.fogofwarlabs.sc4j.scr.client.ui.text;

import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Chooses the text a map text shows when the client draws it through the text presenter.
 */
public final class ShownTextUtils {
    /**
     * Returns the text a map text shows: the presenter's shown text ({@link ScrTextPresenter#presentMapText}), or the map text itself while
     * the presenter shows the original texts ({@link ScrTextPresenter#showsOriginalTexts}).
     *
     * @param presenter how the client shows map texts
     * @param text      the map text
     * @param target    the text language of the client
     * @return the shown text
     */
    public static @NotNull String presentMapText(@NotNull ScrTextPresenter presenter, @NotNull String text, @NotNull Locale target) {
        return presenter.showsOriginalTexts() ? text : presenter.presentMapText(text, target);
    }

    private ShownTextUtils() {
    }
}
