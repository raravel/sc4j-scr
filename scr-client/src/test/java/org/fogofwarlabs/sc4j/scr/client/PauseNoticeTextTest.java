package org.fogofwarlabs.sc4j.scr.client;

import org.fogofwarlabs.sc4j.scr.game.extension.ScrGamePlugin;
import org.fogofwarlabs.sc4j.scr.game.session.PauseNotice;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Checks how the game message of an executed pause or resume comes from the game's plugins: the first plugin's text in extension order, asked
 * in the text language of the client, or none for the native message.
 */
final class PauseNoticeTextTest {
    private static final int PAUSING_SLOT = 1;
    private static final int PAUSES_LEFT = 2;

    @Test
    void pause_notice_text_should_come_from_the_first_plugin_in_the_text_language_of_the_client() {
        List<Locale> targets = new ArrayList<>();
        ScrGamePlugin silent = new ScrGamePlugin() {
            @Override
            public @Nullable String findPauseNoticeText(@NotNull PauseNotice notice, @NotNull String playerName, @NotNull Locale target) {
                targets.add(target);

                return null;
            }
        };
        ScrGamePlugin naming = new ScrGamePlugin() {
            @Override
            public @NotNull String findPauseNoticeText(@NotNull PauseNotice notice, @NotNull String playerName, @NotNull Locale target) {
                targets.add(target);

                return playerName + " " + target.toLanguageTag();
            }
        };
        PauseNotice notice = new PauseNotice(PAUSING_SLOT, true, PAUSES_LEFT);

        Assertions.assertEquals("Player B ko-KR", Main.findPauseNoticeText(new ScrGamePlugin[]{silent, naming}, notice, "Player B", Locale.KOREA));
        Assertions.assertEquals(List.of(Locale.KOREA, Locale.KOREA), targets);
        Assertions.assertNull(Main.findPauseNoticeText(new ScrGamePlugin[]{silent}, notice, "Player B", Locale.US), "the native message");
    }
}
