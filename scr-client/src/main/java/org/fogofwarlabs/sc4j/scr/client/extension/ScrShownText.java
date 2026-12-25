package org.fogofwarlabs.sc4j.scr.client.extension;

import org.jetbrains.annotations.Nullable;

/**
 * The text a chat surface or a message line shows in place of a text, which may come later ({@link ScrTextPresenter#presentChat},
 * {@link ScrTextPresenter#presentLineMapText}); the client asks for it until it comes.
 */
public interface ScrShownText {
    /**
     * @return the text shown in place of the text once it is known, or {@code null} while the text is shown as it is
     */
    @Nullable String findShownText();
}
