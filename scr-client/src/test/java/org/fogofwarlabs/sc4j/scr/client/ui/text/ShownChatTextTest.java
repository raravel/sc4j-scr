package org.fogofwarlabs.sc4j.scr.client.ui.text;

import org.fogofwarlabs.sc4j.scr.client.extension.*;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Locale;

/**
 * Checks that a chat text shows its original text until the presenter's shown text comes and the shown text from then on, except while the
 * presenter shows the original texts.
 */
final class ShownChatTextTest {
    private static final @NotNull Locale TARGET = Locale.ENGLISH;

    private static @NotNull ScrChatText createChat(@NotNull String text) {
        return new ScrChatText(text, 0, ScrChatKind.SAY, ScrChatSurface.ROOM, TARGET);
    }

    @Test
    void present_should_ask_the_presenter_once_and_show_the_original_until_the_shown_text_comes() {
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        ShownChatText text = ShownChatText.present(presenter, createChat("안녕"));

        Assertions.assertEquals(1, presenter.getChats().size());
        Assertions.assertTrue(text.isPending());
        Assertions.assertFalse(text.update());
        Assertions.assertEquals("안녕", text.getText());

        presenter.getChats().getFirst().show("hello");

        Assertions.assertTrue(text.update(), "The call that takes the shown text reports it.");
        Assertions.assertFalse(text.update(), "Later calls do not.");
        Assertions.assertFalse(text.isPending());
        Assertions.assertEquals("hello", text.getText());
        Assertions.assertEquals("안녕", text.getOriginalText());
        Assertions.assertEquals(1, presenter.getChats().size());
    }

    @Test
    void present_should_show_the_original_when_the_presenter_does_not_present_the_text() {
        ShownChatText text = ShownChatText.present(ScrTextPresenter.UNCHANGED, createChat("gg"));

        Assertions.assertFalse(text.isPending());
        Assertions.assertFalse(text.update());
        Assertions.assertEquals("gg", text.getText());
    }

    @Test
    void of_should_always_show_the_text_as_it_is() {
        ShownChatText text = ShownChatText.of("Raynor joined.");

        Assertions.assertFalse(text.isPending());
        Assertions.assertFalse(text.update());
        Assertions.assertEquals("Raynor joined.", text.getText());
    }

    @Test
    void is_presented_should_hold_only_while_another_text_shows_in_place_of_the_original() {
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        ShownChatText text = ShownChatText.present(presenter, createChat("안녕"));
        ShownChatText same = ShownChatText.present(presenter, createChat("gg"));

        Assertions.assertFalse(text.isPresented(), "The shown text has not come.");

        presenter.getChats().getFirst().show("hello");
        presenter.getChats().getLast().show("gg");
        text.update();
        same.update();

        Assertions.assertTrue(text.isPresented());
        Assertions.assertFalse(same.isPresented(), "A shown text equal to the original presents nothing.");
        Assertions.assertFalse(ShownChatText.of("Raynor joined.").isPresented());

        presenter.setOriginalTextsShown(true);

        Assertions.assertFalse(text.isPresented(), "The original shows while the presenter shows the original texts.");
    }

    @Test
    void get_text_should_show_the_original_while_the_presenter_shows_the_original_texts() {
        RecordingTextPresenter presenter = new RecordingTextPresenter();
        ShownChatText text = ShownChatText.present(presenter, createChat("안녕"));

        presenter.getChats().getFirst().show("hello");
        text.update();
        presenter.setOriginalTextsShown(true);

        Assertions.assertEquals("안녕", text.getText());
        Assertions.assertEquals("hello", text.findShownText(), "The shown text stays known.");

        presenter.setOriginalTextsShown(false);

        Assertions.assertEquals("hello", text.getText());
    }
}
