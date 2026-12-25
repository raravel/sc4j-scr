package org.fogofwarlabs.sc4j.scr.client.ui.text;

import org.fogofwarlabs.sc4j.scr.client.extension.RecordingTextPresenter;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Locale;

/**
 * Checks that a map text drawn through the presenter shows its original text while the presenter shows the original texts.
 */
final class ShownTextUtilsTest {
    private static final @NotNull Locale TARGET = Locale.ENGLISH;

    @Test
    void present_map_text_should_show_the_original_while_the_presenter_shows_the_original_texts() {
        RecordingTextPresenter presenter = new RecordingTextPresenter();

        presenter.showMapText("Défendez la base", "Defend the base");

        Assertions.assertEquals("Defend the base", ShownTextUtils.presentMapText(presenter, "Défendez la base", TARGET));

        presenter.setOriginalTextsShown(true);

        Assertions.assertEquals("Défendez la base", ShownTextUtils.presentMapText(presenter, "Défendez la base", TARGET));
        Assertions.assertEquals(List.of("Défendez la base"), presenter.getMapTexts(), "The presenter is not asked while the originals show.");

        presenter.setOriginalTextsShown(false);

        Assertions.assertEquals("Defend the base", ShownTextUtils.presentMapText(presenter, "Défendez la base", TARGET));
    }
}
