package org.fogofwarlabs.sc4j.scr.client.ui.text;

import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatText;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrShownText;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One chat text as the chat surfaces show it: its original text until the text presenter's shown text for it comes
 * ({@link ScrTextPresenter#presentChat}), then the shown text in its place, without a mark, except while the presenter shows the original
 * texts ({@link ScrTextPresenter#showsOriginalTexts}). Every view of one line shares one instance, so the presenter is asked once per line
 * and every view shows the same text.
 * <p>
 * Every method runs on the client's user interface thread.
 */
public final class ShownChatText {
    /**
     * Creates a {@link ShownChatText} instance of a chat text of another player; the presenter is asked for its shown text now.
     *
     * @param presenter how the client shows the texts of other players
     * @param chat      the chat text
     * @return the created {@link ShownChatText} instance
     */
    public static @NotNull ShownChatText present(@NotNull ScrTextPresenter presenter, @NotNull ScrChatText chat) {
        return new ShownChatText(chat.getText(), presenter, presenter.presentChat(chat));
    }

    /**
     * Creates a {@link ShownChatText} instance of a text the presenter does not present, such as an own line or a notice; it always shows as
     * it is.
     *
     * @param text the text
     * @return the created {@link ShownChatText} instance
     */
    public static @NotNull ShownChatText of(@NotNull String text) {
        return new ShownChatText(text, ScrTextPresenter.UNCHANGED, null);
    }

    private final @NotNull String originalText;
    private final @NotNull ScrTextPresenter presenter;

    private @Nullable ScrShownText pending;
    private @Nullable String shownText;

    private ShownChatText(@NotNull String originalText, @NotNull ScrTextPresenter presenter, @Nullable ScrShownText pending) {
        this.originalText = originalText;
        this.presenter    = presenter;

        this.pending   = pending;
        this.shownText = null;
    }

    /**
     * @return the text as written
     */
    public @NotNull String getOriginalText() {
        return this.originalText;
    }

    /**
     * @return the presenter's shown text once it came ({@link #update}) and the presenter does not show the original texts, else the original text
     */
    public @NotNull String getText() {
        String shown = this.shownText;

        return shown == null || this.presenter.showsOriginalTexts() ? this.originalText : shown;
    }

    /**
     * @return the presenter's shown text once it came ({@link #update}), or {@code null} before and for a text the presenter does not present
     */
    public @Nullable String findShownText() {
        return this.shownText;
    }

    /**
     * @return {@code true} if the text shows a presenter's shown text that differs from the original text, {@code false} otherwise
     */
    public boolean isPresented() {
        String shown = this.shownText;

        return shown != null && !shown.equals(this.originalText) && !this.presenter.showsOriginalTexts();
    }

    /**
     * @return {@code true} if the presenter's shown text has not come yet, {@code false} if it came or the text shows as it is
     */
    public boolean isPending() {
        return this.pending != null;
    }


    /**
     * Takes the presenter's shown text once it came: it shows in place of the original text from then on.
     *
     * @return {@code true} if the shown text came on this call, {@code false} otherwise
     */
    public boolean update() {
        ScrShownText waiting = this.pending;
        String shown = waiting == null ? null : waiting.findShownText();

        if (shown == null) {
            return false;
        }

        this.pending   = null;
        this.shownText = shown;

        return true;
    }
}
