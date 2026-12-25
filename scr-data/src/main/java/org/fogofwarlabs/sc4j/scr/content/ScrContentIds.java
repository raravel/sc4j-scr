package org.fogofwarlabs.sc4j.scr.content;

import org.fogofwarlabs.sc4j.engine.content.type.ContentId;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/**
 * Creates the content ids of the SC:R identities: the {@link #NAMESPACE} namespace and a name made of the identity's name in lower
 * case, with every character that a content name does not allow replaced by {@code '-'}.
 */
public final class ScrContentIds {
    /**
     * The namespace of the SC:R identities.
     */
    public static final @NotNull String NAMESPACE = "scr";

    /**
     * The character that replaces every character a content name does not allow.
     */
    private static final char SEPARATOR = '-';

    /**
     * Creates the content id of an SC:R identity from its identity name.
     *
     * @param identityName the identity name, for example {@code "Terran Marine"}
     * @return the created {@link ContentId} instance, for example {@code scr:terran-marine}
     * @throws IllegalArgumentException if the identity name gives an empty name
     */
    public static @NotNull ContentId of(@NotNull String identityName) {
        String lowerCase = identityName.toLowerCase(Locale.ROOT);
        StringBuilder name = new StringBuilder(lowerCase.length());

        for (int index = 0; index < lowerCase.length(); index++) {
            char character = lowerCase.charAt(index);

            name.append(isAllowed(character) ? character : SEPARATOR);
        }

        return ContentId.of(NAMESPACE, name.toString());
    }

    private static boolean isAllowed(char character) {
        return character >= 'a' && character <= 'z' ||
               character >= '0' && character <= '9' ||
               character == '_' || character == '-' || character == '.';
    }


    private ScrContentIds() {
    }
}
