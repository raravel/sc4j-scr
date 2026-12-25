package org.fogofwarlabs.sc4j.scr.client.extension;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Chooses how the client shows map texts and the texts of other players, such as in another language. The client keeps the texts it shows
 * this way as they are; only what it draws changes. Every method runs on the client's user interface thread.
 */
public interface ScrTextPresenter {
    /**
     * The presenter that shows every text as it is.
     */
    @NotNull ScrTextPresenter UNCHANGED = new ScrTextPresenter() {
    };

    /**
     * Tells whether every surface shows the original texts in place of the shown texts, such as while a key is held. The client asks
     * each time it draws a presented text: the chat logs, the room chat, the message area, the chat history and the map texts it draws
     * through the presenter show their original texts while this is {@code true} and their shown texts again after. Only what is drawn
     * changes; the shown texts stay known.
     *
     * @return {@code true} if the surfaces show the original texts, {@code false} otherwise
     */
    default boolean showsOriginalTexts() {
        return false;
    }

    /**
     * Tells whether the presenter changes how map texts are shown; the client looks for the texts a map changed only when it does.
     *
     * @return {@code true} if {@link #presentMapText} may return another text, {@code false} otherwise
     */
    default boolean presentsMapTexts() {
        return false;
    }

    /**
     * Returns the text a map text shows, such as a scenario name, a briefing, a mission objective, a unit name or a string the map changed.
     *
     * @param text   the map text
     * @param target the text language of the client
     * @return the shown text
     */
    default @NotNull String presentMapText(@NotNull String text, @NotNull Locale target) {
        return text;
    }

    /**
     * Returns how a chat text of another player is shown, on every chat surface: the lines, emotes and whispers of other players in a
     * Beacon.Link channel, the chat of other human players in a game lobby, in a game and in a replay's playback, and the whispers other
     * players send. The client asks once per written line and shares the answer between every view of the line; it never asks for its own
     * lines and notices.
     *
     * @param chat the chat text
     * @return the shown text, or {@code null} when the text is shown as it is
     */
    default @Nullable ScrShownText presentChat(@NotNull ScrChatText chat) {
        return null;
    }

    /**
     * Returns how a map text that a line of a game's message area shows is shown, which may come later: a paragraph of trigger text, or the
     * text a map wrote into a line. The message area asks while {@link #presentsMapTexts} is {@code true} for a text a map wrote, and for
     * every paragraph of trigger text.
     *
     * @param text   the map text
     * @param target the text language of the client
     * @return the shown text, or {@code null} when the text is shown as it is
     */
    default @Nullable ScrShownText presentLineMapText(@NotNull String text, @NotNull Locale target) {
        return null;
    }

    /**
     * Returns the shown text of a map text that a line of a game's message area shows when the presenter has it without new work, such as
     * a row a map wrote again with other numbers; the message area shows it at once.
     *
     * @param text   the map text
     * @param target the text language of the client
     * @return the shown text, or {@code null} when the presenter does not have it yet
     */
    default @Nullable String findPresentedMapText(@NotNull String text, @NotNull Locale target) {
        return null;
    }
}
