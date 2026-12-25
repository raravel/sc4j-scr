package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatKind;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatSurface;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatText;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.menu.ChatHistory;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownChatText;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.fogofwarlabs.sc4j.scr.game.presentation.MessageLines;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.function.IntPredicate;

/**
 * Gives each chat and whisper line of a game its shown text, as the chat listener of the game's message lines: the chat of another human
 * player and a received whisper of a human player or of a player outside the game are shown as the text presenter chooses, every other line
 * as it is. The chat history keeps each line with its shown text, and the message area takes the same shown text for the same line
 * ({@link #takeLine}).
 * <p>
 * Every method runs on the thread that owns the message lines.
 */
public final class GameChatTexts implements MessageLines.ChatListener {
    private final @NotNull ScrTextPresenter presenter;
    private final @NotNull Locale target;
    private final @NotNull ScrChatSurface surface;
    private final @NotNull IntPredicate humanSenders;
    private final @Nullable ChatHistory history;

    private byte @Nullable [] lastLine;
    private @Nullable ShownChatText lastText;

    /**
     * Creates a {@link GameChatTexts} instance.
     *
     * @param presenter    how the client shows the texts of other players
     * @param target       the text language of the client
     * @param surface      the place that shows the game's chat: {@link ScrChatSurface#GAME} or {@link ScrChatSurface#REPLAY}
     * @param humanSenders tells whether a sender slot is a human player's
     * @param history      the chat history that keeps the game's lines, or {@code null} for a game without one
     */
    public GameChatTexts(@NotNull ScrTextPresenter presenter, @NotNull Locale target, @NotNull ScrChatSurface surface,
                         @NotNull IntPredicate humanSenders, @Nullable ChatHistory history) {
        this.presenter    = presenter;
        this.target       = target;
        this.surface      = surface;
        this.humanSenders = humanSenders;
        this.history      = history;

        this.lastLine = null;
        this.lastText = null;
    }

    /**
     * Called when a formatted chat or whisper line is written.
     *
     * @param line      the formatted line bytes, the same array the {@link MessageLines.TextListener} receives next
     * @param style     the line's colour code ({@link MessageLines#STYLE_CHAT_TEXT} or {@link MessageLines#STYLE_WHISPER})
     * @param color     the packed {@code 0xRRGGBBAA} starting colour (the sender's player colour), or {@code 0}
     * @param sender    the sender slot, or {@link MessageLines#NO_SENDER_SLOT} for a whisper of a player outside the game
     * @param textStart the index of the text in the line, after the sender prefix
     * @param source    the kind of the text the {@link MessageLines.TextListener} receives, or {@code null} for a line it does not receive,
     *                  such as the local player's own line, a sent whisper or a line of a slot without a prefix
     * @implSpec Creates the line's shown text, which the presenter is asked for when the line is another player's (a source and a human or
     *         outside sender) and has a text that is not blank, and keeps the line in the chat history with its prefix.
     */
    @Override
    public void onChatWritten(byte @NotNull [] line, int style, int color, int sender, int textStart,
                              MessageLines.@Nullable TextSource source) {
        int start = Math.clamp(textStart, 0, line.length);
        String prefix = LegacyTextUtils.decode(line, 0, start);
        String text = LegacyTextUtils.decode(line, start, line.length - start);
        boolean presented = source != null && (sender == MessageLines.NO_SENDER_SLOT || this.humanSenders.test(sender)) && !text.isBlank();
        ScrChatKind kind = source == MessageLines.TextSource.WHISPER ? ScrChatKind.WHISPER : ScrChatKind.SAY;
        ShownChatText shown = presented ? ShownChatText.present(this.presenter, new ScrChatText(text, 0, kind, this.surface, this.target))
                                        : ShownChatText.of(text);

        this.lastLine = presented ? line : null;
        this.lastText = presented ? shown : null;

        ChatHistory kept = this.history;

        if (kept != null) {
            kept.add(prefix, shown, style, color);
        }
    }

    /**
     * Takes the shown text of the line the chat listener received last, when it is the given line and the presenter was asked for it.
     *
     * @param line the formatted line bytes, the same array the chat listener received
     * @return the line's shown text, or {@code null} when the line is not the last presented line or was taken already
     */
    public @Nullable ShownChatText takeLine(byte @NotNull [] line) {
        if (line != this.lastLine) {
            return null;
        }

        ShownChatText shown = this.lastText;

        this.lastLine = null;
        this.lastText = null;

        return shown;
    }
}
