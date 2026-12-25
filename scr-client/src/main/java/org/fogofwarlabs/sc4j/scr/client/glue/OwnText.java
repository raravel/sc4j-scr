package org.fogofwarlabs.sc4j.scr.client.glue;

import org.fogofwarlabs.sc4j.base.text.TextCatalog;
import org.fogofwarlabs.sc4j.base.text.TranslatedText;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Lists SC4J's own texts of the glue screens: the main menu's status panel and the Beacon.Link screens. The texts are in the catalog
 * {@code org/fogofwarlabs/sc4j/scr/client/glue/own.properties} (English, Korean); a text with {@code {0}} takes its values through {@link #format}.
 */
public enum OwnText implements TranslatedText {
    VERSION,
    LATEST_RELEASE,
    UPDATE,
    BEACON_LINK,

    CHECKING,
    UNKNOWN,
    UPDATE_AVAILABLE,
    UP_TO_DATE,

    ONLINE,
    CONNECTING,
    READY,
    OFFLINE,

    CONNECTION_REQUIREMENTS,

    MOD,

    WHISPER_BUTTON,
    LADDER_BUTTON,
    RECORDS_BUTTON,
    FRIEND_LABEL,

    SHOW_CLOSED_GAMES,
    GAME_NAME_DEFAULT;

    /**
     * The prefix of the translation keys.
     */
    private static final @NotNull String KEY_PREFIX = "glue.";
    private static final @NotNull TextCatalog CATALOG = new TextCatalog("org.fogofwarlabs.sc4j.scr.client.glue.own", OwnText.class.getClassLoader());

    /**
     * The key is {@code glue.} followed by the lower-case name.
     *
     * @return the key of the text in its catalog
     */
    @Override
    public @NotNull String getTranslationKey() {
        return KEY_PREFIX + this.name().toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the text of a locale.
     *
     * @param locale the text locale, for example {@code koKR}
     * @return the text of the locale's language, the English text for a language the catalog does not have
     */
    public @NotNull String get(@NotNull String locale) {
        return CATALOG.get(this, GameLocaleUtils.toLocale(locale));
    }

    /**
     * Returns the text of a locale with its values.
     *
     * @param locale the text locale, for example {@code koKR}
     * @param values the values of the text's placeholders in order
     * @return the formatted text
     */
    public @NotNull String format(@NotNull String locale, @Nullable Object @NotNull ... values) {
        return CATALOG.format(this, GameLocaleUtils.toLocale(locale), values);
    }
}
