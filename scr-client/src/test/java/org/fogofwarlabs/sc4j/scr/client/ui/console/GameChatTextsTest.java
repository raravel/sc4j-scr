package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.scr.client.extension.RecordingTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatKind;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatSurface;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.ChatHistory;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownChatText;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntPredicate;

/**
 * Checks which chat lines of a game the text presenter shows, that the chat history and the message area share one shown text per line,
 * and the surface of a replay's chat.
 */
final class GameChatTextsTest {
    private static final int FIRST_PLAYER = 0;
    private static final int SECOND_PLAYER = 1;
    private static final int COMPUTER_PLAYER = 2;
    private static final int UNNAMED_PLAYER = 9;
    private static final int HOST_CLOCK = 500;
    private static final @NotNull Locale TARGET = Locale.KOREAN;
    private static final @NotNull IntPredicate HUMAN_SENDERS = sender -> sender != COMPUTER_PLAYER;

    /**
     * The message lines of a game whose local player is {@link #SECOND_PLAYER}, with the chat texts as their chat listener and a text listener
     * that takes the shown text of each line it receives, as the message area does.
     */
    private static final class Game {
        private final @NotNull MessageLines lines;
        private final @NotNull RecordingTextPresenter presenter;
        private final @NotNull ChatHistory history;

        private final @NotNull List<@Nullable ShownChatText> taken;

        private Game(@NotNull ScrChatSurface surface) {
            this.lines     = new MessageLines();
            this.presenter = new RecordingTextPresenter();
            this.history   = new ChatHistory();

            this.taken = new ArrayList<>();

            GameChatTexts texts = new GameChatTexts(this.presenter, TARGET, surface, HUMAN_SENDERS, this.history);

            this.lines.setLayout(text -> new int[]{text.length});
            this.lines.setHostClock(() -> HOST_CLOCK);
            this.lines.setPlayerNames(new byte[][]{"Alpha".getBytes(StandardCharsets.UTF_8), "Bravo".getBytes(StandardCharsets.UTF_8),
                                                   "Computer".getBytes(StandardCharsets.UTF_8)});
            this.lines.setLocalPlayer(SECOND_PLAYER);
            this.lines.setChatListener(texts);
            this.lines.setTextListener(new MessageLines.TextListener() {
                @Override
                public void onTextWritten(MessageLines.@NotNull TextSource source, int sender, byte @NotNull [] line, int textStart, int firstLine,
                                          int lineCount) {
                    Game.this.taken.add(texts.takeLine(line));
                    Assertions.assertNull(texts.takeLine(line), "A line's shown text is taken once.");
                }

                @Override
                public void onLineWritten(int line) {
                }

                @Override
                public void onLineMemoryWritten(int line) {
                }
            });
        }
    }

    @Test
    void other_human_chat_and_received_whispers_are_presented_once_and_shared_by_the_history_and_the_area() {
        Game game = new Game(ScrChatSurface.GAME);

        game.lines.writeChat(FIRST_PLAYER, "안녕".getBytes(StandardCharsets.UTF_8));
        game.lines.writeWhisper("<%s>", FIRST_PLAYER, "psst".getBytes(StandardCharsets.UTF_8));
        game.lines.writeWhisper("<From: %s>", "Zeratul#abcd12", "en taro".getBytes(StandardCharsets.UTF_8), true);

        List<RecordingTextPresenter.Chat> chats = game.presenter.getChats();

        Assertions.assertEquals(List.of("안녕", "psst", "en taro"), chats.stream().map(RecordingTextPresenter.Chat::getText).toList(),
                                "Only the text after the sender prefix is presented, once per line.");
        Assertions.assertEquals(List.of(ScrChatKind.SAY, ScrChatKind.WHISPER, ScrChatKind.WHISPER),
                                chats.stream().map(RecordingTextPresenter.Chat::getKind).toList());
        Assertions.assertTrue(chats.stream().allMatch(chat -> chat.getSurface() == ScrChatSurface.GAME && chat.getTarget() == TARGET));
        Assertions.assertEquals(3, game.history.getEntryCount());
        Assertions.assertEquals(3, game.taken.size());

        ShownChatText first = game.taken.getFirst();

        Assertions.assertNotNull(first, "The message area takes the shown text of the history's line.");

        chats.getFirst().show("hello");

        Assertions.assertTrue(first.update());
        Assertions.assertEquals("hello", first.getText());
        Assertions.assertEquals(3, chats.size(), "The answer is shared, not asked for again.");
    }

    @Test
    void own_lines_sent_whispers_computer_and_unnamed_slots_are_not_presented() {
        Game game = new Game(ScrChatSurface.GAME);

        game.lines.writeChat(SECOND_PLAYER, "mine".getBytes(StandardCharsets.UTF_8));
        game.lines.writeWhisper("<To: %s>", "Zeratul#abcd12", "sent".getBytes(StandardCharsets.UTF_8), false);
        game.lines.writeChat(COMPUTER_PLAYER, "beep".getBytes(StandardCharsets.UTF_8));
        game.lines.writeChat(UNNAMED_PLAYER, "unnamed".getBytes(StandardCharsets.UTF_8));
        game.lines.writeChat(FIRST_PLAYER, "   ".getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals(List.of(), game.presenter.getChats());
        Assertions.assertEquals(5, game.history.getEntryCount(), "The history keeps every line.");
        Assertions.assertTrue(game.taken.stream().allMatch(taken -> taken == null), "The message area takes no shown text for them.");
    }

    @Test
    void replay_chat_is_presented_on_the_replay_surface() {
        Game game = new Game(ScrChatSurface.REPLAY);

        game.lines.setReplayPlayback(true);
        game.lines.writeChat(FIRST_PLAYER, "gg".getBytes(StandardCharsets.UTF_8));

        Assertions.assertEquals(1, game.presenter.getChats().size());
        Assertions.assertEquals("gg", game.presenter.getChats().getFirst().getText());
        Assertions.assertEquals(ScrChatSurface.REPLAY, game.presenter.getChats().getFirst().getSurface());
    }
}
