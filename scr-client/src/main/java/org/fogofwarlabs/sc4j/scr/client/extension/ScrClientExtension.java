package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.engine.mod.ModContext;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogImportUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Extends the client of the SC:R mod: how it shows map texts and the texts of other players, the texts of the mod's own dialog controls, the
 * slots its single-player create screen offers, and the keys its chat line takes.
 * <p>
 * A mod built from the SC:R mod's sources adds an implementation with a public no-argument constructor and names it in the resource
 * {@code META-INF/services/org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtension} of its jar; {@link ScrClientExtensionUtils} asks
 * the named implementations in the order of that file. The SC:R mod itself names none.
 */
public interface ScrClientExtension {
    /**
     * Creates the presenter of the client's texts, once, when the mod registers its client.
     *
     * @param context the context of the mod, with its settings and the run's translator
     * @return the created presenter, or {@code null} if the extension does not change how texts are shown
     */
    default @Nullable ScrTextPresenter createTextPresenter(@NotNull ModContext context) {
        return null;
    }

    /**
     * Finds a keyed text of the mod in a language, such as the text of a control that a dialog overlay of the mod adds
     * ({@link ScrDialogImportUtils}) and names by its key ({@link ScrDialogControlUtils#getModTextKey}). The client asks for a key that its
     * installed keyed text tables lack, each time it shows the text; the extensions are asked in extension order until one has the text.
     * <p>
     * A text whose first character is its hotkey marks the hotkey's letter with the code {@code 0x04}, as the installed page strings do
     * ({@code l<04>L<01>eave}); a text without the mark has no hotkey.
     *
     * @param key    the text key
     * @param target the text language of the client
     * @return the text, or {@code null} if the extension has none for the key
     */
    default @Nullable String findText(@NotNull String key, @NotNull Locale target) {
        return null;
    }

    /**
     * Tells whether the single-player create screen offers computers for the other player slots a Use Map Settings map leaves to humans. A
     * computer there takes the slot's map race, or the chosen race where the player chooses the race; the extension answers the same every
     * time. When no extension offers them, those slots stay empty as in the SC:R mod.
     *
     * @return {@code true} if the single-player create screen offers computers in those slots, {@code false} otherwise
     */
    default boolean allowsComputersInHumanSlots() {
        return false;
    }

    /**
     * Tells whether the open chat line takes the caret keys as an edit control does: Left and Right move the caret by one character, Home and
     * End to the start and the end, and Shift held extends the selection. A caret key the chat line takes does not scroll the map until it is
     * released. When no extension allows them, the chat line leaves these keys to the map's key scroll as in the SC:R mod; the extension
     * answers the same every time.
     *
     * @return {@code true} if the chat line takes the caret keys, {@code false} otherwise
     */
    default boolean allowsChatCaretKeys() {
        return false;
    }
}
