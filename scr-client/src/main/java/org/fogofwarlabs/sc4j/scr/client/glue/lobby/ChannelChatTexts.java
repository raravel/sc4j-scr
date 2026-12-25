package org.fogofwarlabs.sc4j.scr.client.glue.lobby;

import org.fogofwarlabs.sc4j.beaconlink.api.LinkPlayer;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChatEntry;
import org.fogofwarlabs.sc4j.beaconlink.chat.ChatEntryKind;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatKind;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatSurface;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrChatText;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrTextPresenter;
import org.fogofwarlabs.sc4j.scr.client.ui.text.ShownChatText;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Holds the shown texts of the entries of one Beacon.Link channel chat, so every log of the chat (the channel chat page, the room list and
 * the game creation) shows the same text for an entry and the text presenter is asked once per entry. An entry's shown text lives as long as
 * the chat's history or a log holds the entry.
 * <p>
 * Every method runs on the client's user interface thread.
 */
public final class ChannelChatTexts {
    /**
     * Tells whether an entry shows the text of another player: a line or an emote another player said in a channel, or a whisper another
     * player sent.
     *
     * @param entry the entry
     * @param self  the run's player, or {@code null} for a run without one
     * @return {@code true} if the entry shows another player's text, {@code false} otherwise
     */
    private static boolean isOtherPlayerText(@NotNull ChatEntry entry, @Nullable LinkPlayer self) {
        LinkPlayer author = entry.getPlayer();

        return switch (entry.getKind()) {
            case SAY, EMOTE -> entry.getChannel() != null && author != null && !author.equals(self);
            case WHISPER -> !entry.isSent();
            case INFO, ERROR -> false;
        };
    }

    /**
     * Returns the kind of the chat text of an entry that shows another player's text.
     *
     * @param kind the entry's kind: {@link ChatEntryKind#SAY}, {@link ChatEntryKind#EMOTE} or {@link ChatEntryKind#WHISPER}
     * @return the kind of the chat text
     */
    private static @NotNull ScrChatKind getChatKind(@NotNull ChatEntryKind kind) {
        return switch (kind) {
            case EMOTE -> ScrChatKind.EMOTE;
            case WHISPER -> ScrChatKind.WHISPER;
            case SAY, INFO, ERROR -> ScrChatKind.SAY;
        };
    }

    private final @NotNull ScrTextPresenter presenter;
    private final @NotNull Locale target;

    private final @NotNull Map<@NotNull ChatEntry, @NotNull ShownChatText> texts;

    /**
     * Creates a {@link ChannelChatTexts} instance without shown texts.
     *
     * @param presenter how the client shows the texts of other players
     * @param target    the text language of the client
     */
    public ChannelChatTexts(@NotNull ScrTextPresenter presenter, @NotNull Locale target) {
        this.presenter = presenter;
        this.target    = target;

        this.texts = new WeakHashMap<>();
    }

    /**
     * Finds the shown text of an entry, created on the first call for the entry. The text of another player's entry is shown as the presenter
     * chooses, an emote's text with the name it starts with kept; the other entries show their text as it is.
     *
     * @param entry the entry
     * @param self  the run's player, or {@code null} for a run without one
     * @return the entry's shown text
     */
    @NotNull ShownChatText find(@NotNull ChatEntry entry, @Nullable LinkPlayer self) {
        ShownChatText known = this.texts.get(entry);

        if (known != null) {
            return known;
        }

        ShownChatText created;

        if (isOtherPlayerText(entry, self)) {
            String name = entry.getPlayerName();
            String text = entry.getText();
            int nameLength = entry.getKind() == ChatEntryKind.EMOTE && name != null && text.startsWith(name) ? name.length() : 0;

            created = ShownChatText.present(this.presenter,
                                            new ScrChatText(text, nameLength, getChatKind(entry.getKind()), ScrChatSurface.CHANNEL, this.target));
        } else {
            created = ShownChatText.of(entry.getText());
        }

        this.texts.put(entry, created);

        return created;
    }
}
