package org.fogofwarlabs.sc4j.scr.client.extension;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * A text presenter for tests that records the map texts and chat texts it is given and shows the texts it was told to show.
 */
public final class RecordingTextPresenter implements ScrTextPresenter {
    /**
     * A recorded chat text, whose shown text a test sets.
     */
    public static final class Chat implements ScrShownText {
        private final @NotNull ScrChatText chat;

        private @Nullable String shownText;

        private Chat(@NotNull ScrChatText chat) {
            this.chat = chat;

            this.shownText = null;
        }

        /**
         * @return the chat text
         */
        public @NotNull String getText() {
            return this.chat.getText();
        }

        /**
         * @return the length of the start of the text that stays as it is
         */
        public int getProtectedLength() {
            return this.chat.getProtectedLength();
        }

        /**
         * @return the kind of the text
         */
        public @NotNull ScrChatKind getKind() {
            return this.chat.getKind();
        }

        /**
         * @return the place that shows the text
         */
        public @NotNull ScrChatSurface getSurface() {
            return this.chat.getSurface();
        }

        /**
         * @return the text language the text was given with
         */
        public @NotNull Locale getTarget() {
            return this.chat.getTarget();
        }

        /**
         * Sets the text shown in place of the chat text.
         *
         * @param shownText the text shown in place of the chat text from now on
         */
        public void show(@NotNull String shownText) {
            this.shownText = shownText;
        }

        /**
         * @return the text shown in place of the text once it is known ({@link #show}), or {@code null} while the text is shown as it is
         */
        @Override
        public @Nullable String findShownText() {
            return this.shownText;
        }
    }

    /**
     * A recorded map text of a message line, whose shown text a test sets.
     */
    public static final class LineMapText implements ScrShownText {
        private final @NotNull String text;
        private final @NotNull Locale target;

        private @Nullable String shownText;

        private LineMapText(@NotNull String text, @NotNull Locale target) {
            this.text   = text;
            this.target = target;

            this.shownText = null;
        }

        /**
         * @return the map text
         */
        public @NotNull String getText() {
            return this.text;
        }

        /**
         * @return the text language the text was given with
         */
        public @NotNull Locale getTarget() {
            return this.target;
        }

        /**
         * Sets the text shown in place of the map text.
         *
         * @param shownText the text shown in place of the map text from now on
         */
        public void show(@NotNull String shownText) {
            this.shownText = shownText;
        }

        /**
         * @return the text shown in place of the text once it is known ({@link #show}), or {@code null} while the text is shown as it is
         */
        @Override
        public @Nullable String findShownText() {
            return this.shownText;
        }
    }

    private final @NotNull List<@NotNull String> mapTexts;
    private final @NotNull List<@NotNull Chat> chats;
    private final @NotNull List<@NotNull LineMapText> lineMapTexts;

    private final @NotNull Map<@NotNull String, @NotNull String> shownMapTexts;
    private boolean originalTextsShown;

    /**
     * Creates a {@link RecordingTextPresenter} instance that has recorded nothing.
     */
    public RecordingTextPresenter() {
        this.mapTexts     = new ArrayList<>();
        this.chats        = new ArrayList<>();
        this.lineMapTexts = new ArrayList<>();

        this.shownMapTexts      = new HashMap<>();
        this.originalTextsShown = false;
    }

    /**
     * @return the map texts given so far, in order, repeats included
     */
    public @NotNull List<@NotNull String> getMapTexts() {
        return this.mapTexts;
    }

    /**
     * @return the chat texts given so far, in order
     */
    public @NotNull List<@NotNull Chat> getChats() {
        return this.chats;
    }

    /**
     * @return the map texts of message lines given so far, in order
     */
    public @NotNull List<@NotNull LineMapText> getLineMapTexts() {
        return this.lineMapTexts;
    }

    /**
     * Sets the text a map text shows.
     *
     * @param text      a map text
     * @param shownText the text the map text shows from now on
     */
    public void showMapText(@NotNull String text, @NotNull String shownText) {
        this.shownMapTexts.put(text, shownText);
    }

    /**
     * Sets whether every surface shows the original texts from now on ({@link #showsOriginalTexts}).
     *
     * @param originalTextsShown whether the surfaces show the original texts
     */
    public void setOriginalTextsShown(boolean originalTextsShown) {
        this.originalTextsShown = originalTextsShown;
    }

    /**
     * Tells whether every surface shows the original texts in place of the shown texts, such as while a key is held. The client asks
     * each time it draws a presented text: the chat logs, the room chat, the message area, the chat history and the map texts it draws
     * through the presenter show their original texts while this is {@code true} and their shown texts again after. Only what is drawn
     * changes; the shown texts stay known.
     * <p>
     * Returns the state set by {@link #setOriginalTextsShown}, {@code false} at first.
     *
     * @return {@code true} if the surfaces show the original texts, {@code false} otherwise
     */
    @Override
    public boolean showsOriginalTexts() {
        return this.originalTextsShown;
    }

    /**
     * Tells whether the presenter changes how map texts are shown; the client looks for the texts a map changed only when it does.
     *
     * @return {@code true}
     */
    @Override
    public boolean presentsMapTexts() {
        return true;
    }

    /**
     * Returns the text a map text shows, such as a scenario name, a briefing, a mission objective, a unit name or a string the map changed.
     * <p>
     * Records the map text and returns the text set for it by {@link #showMapText}, or the text itself.
     *
     * @param text   the map text
     * @param target the text language of the client
     * @return the shown text
     */
    @Override
    public @NotNull String presentMapText(@NotNull String text, @NotNull Locale target) {
        this.mapTexts.add(text);

        return this.shownMapTexts.getOrDefault(text, text);
    }

    /**
     * Returns how a chat text of another player is shown, on every chat surface: the lines, emotes and whispers of other players in a
     * Beacon.Link channel, the chat of other human players in a game lobby, in a game and in a replay's playback, and the whispers other
     * players send. The client asks once per written line and shares the answer between every view of the line; it never asks for its own
     * lines and notices.
     * <p>
     * Records the chat text.
     *
     * @param chat the chat text
     * @return the recorded chat text
     */
    @Override
    public @NotNull ScrShownText presentChat(@NotNull ScrChatText chat) {
        Chat recorded = new Chat(chat);

        this.chats.add(recorded);

        return recorded;
    }

    /**
     * Returns how a map text that a line of a game's message area shows is shown, which may come later: a paragraph of trigger text, or the
     * text a map wrote into a line. The message area asks while {@link #presentsMapTexts} is {@code true} for a text a map wrote, and for
     * every paragraph of trigger text.
     * <p>
     * Records the map text of a message line.
     *
     * @param text   the map text
     * @param target the text language of the client
     * @return the recorded map text
     */
    @Override
    public @NotNull ScrShownText presentLineMapText(@NotNull String text, @NotNull Locale target) {
        LineMapText recorded = new LineMapText(text, target);

        this.lineMapTexts.add(recorded);

        return recorded;
    }

    /**
     * Returns the shown text of a map text that a line of a game's message area shows when the presenter has it without new work, such as
     * a row a map wrote again with other numbers; the message area shows it at once.
     * <p>
     * Returns the shown text of a recorded map text of a message line with the same text, once a test set it.
     *
     * @param text   the map text
     * @param target the text language of the client
     * @return the shown text, or {@code null} when no recorded map text with the text was shown
     */
    @Override
    public @Nullable String findPresentedMapText(@NotNull String text, @NotNull Locale target) {
        for (LineMapText recorded : this.lineMapTexts) {
            if (recorded.text.equals(text) && recorded.shownText != null) {
                return recorded.shownText;
            }
        }

        return null;
    }
}
