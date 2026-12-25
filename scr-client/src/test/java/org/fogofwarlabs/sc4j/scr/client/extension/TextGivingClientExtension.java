package org.fogofwarlabs.sc4j.scr.client.extension;

import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogControlUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogImportUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * A client extension of the tests, named by the service file of the tests, that gives one keyed text in English and Korean and creates no text
 * presenter.
 */
public final class TextGivingClientExtension implements ScrClientExtension {
    /**
     * The key of the text the extension gives.
     */
    public static final @NotNull String TEXT_KEY = "test.leave";
    /**
     * The English text.
     */
    public static final @NotNull String ENGLISH_TEXT = "Leave";
    /**
     * The Korean text.
     */
    public static final @NotNull String KOREAN_TEXT = "나가기";

    private static final @NotNull String KOREAN_LANGUAGE = "ko";

    /**
     * Creates a {@link TextGivingClientExtension} instance.
     */
    public TextGivingClientExtension() {
    }

    /**
     * Finds a keyed text of the mod in a language, such as the text of a control that a dialog overlay of the mod adds
     * ({@link ScrDialogImportUtils}) and names by its key
     * ({@link ScrDialogControlUtils#getModTextKey}). The client asks for a key that its
     * installed keyed text tables lack, each time it shows the text; the extensions are asked in extension order until one has the text.
     * <p>
     * A text whose first character is its hotkey marks the hotkey's letter with the code {@code 0x04}, as the installed page strings do
     * ({@code l<04>L<01>eave}); a text without the mark has no hotkey.
     * <p>
     * Gives the text of {@link #TEXT_KEY} only, without a hotkey mark.
     *
     * @param key    the text key
     * @param target the text language of the client
     * @return the Korean text for Korean, the English text otherwise, or {@code null} for another key
     */
    @Override
    public @Nullable String findText(@NotNull String key, @NotNull Locale target) {
        if (!TEXT_KEY.equals(key)) {
            return null;
        }

        return KOREAN_LANGUAGE.equals(target.getLanguage()) ? KOREAN_TEXT : ENGLISH_TEXT;
    }
}
