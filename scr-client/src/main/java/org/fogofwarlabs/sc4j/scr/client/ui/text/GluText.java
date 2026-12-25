package org.fogofwarlabs.sc4j.scr.client.ui.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtension;
import org.fogofwarlabs.sc4j.scr.client.extension.ScrClientExtensionUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.casc.GameLocaleUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.*;
import java.util.function.Function;

/**
 * Holds localized keyed interface strings and their file order.
 * The installed tables include {@code gluAll.json}, {@code network.json} and {@code RC3.json}. A key a loaded table lacks is the running mod's
 * text of the key in the table's language ({@link ScrClientExtension#findText}), such as the text of a control the mod adds to a dialog.
 */
public final class GluText {
    /**
     * The {@code gluAll} keys of the game speed names, indexed by game speed {@code 0..6}.
     */
    public static final @NotNull List<String> GAME_SPEED_KEYS = List.of("gameSLOWEST", "gameSLOWER", "gameSLOW", "gameNORMAL",
                                                                        "gameFAST", "gameFASTER", "gameFASTEST");

    private static final @NotNull String REZ_FOLDER = "rez/";
    /**
     * The texts of a table without texts besides its own.
     */
    private static final @NotNull Function<@NotNull String, @Nullable String> NO_TEXTS = key -> null;

    /**
     * Loads the strings of a locale.
     *
     * @param resources the resource provider of the installation
     * @param locale    the locale such as {@code enUS}
     * @return the loaded strings
     * @throws IOException if the file is missing or malformed
     */
    public static @NotNull GluText load(@NotNull ScrResourceProvider resources, @NotNull String locale) throws IOException {
        return load(resources, locale, "gluAll.json");
    }

    /**
     * Loads a keyed string file of a locale, for example {@code RC3.json} (the dialog control texts such as {@code stat_f10-1}).
     *
     * @param resources the resource provider of the installation
     * @param locale    the locale such as {@code enUS}
     * @param file      the file name under {@code rez}
     * @return the loaded strings, which answer the keys they lack with the running mod's texts in the locale's language
     * @throws IOException if the file is missing or malformed
     */
    public static @NotNull GluText load(@NotNull ScrResourceProvider resources, @NotNull String locale, @NotNull String file) throws IOException {
        // Parsed once per storage: the glue screens, the console and the message lines share the strings.
        // The localized asset (with locales/%s/assets/%s): the locale, then enUS, then the unlocalized file.
        Locale target = GameLocaleUtils.toLocale(locale);
        ResourceKey asset = ScrResourceKeys.ofAsset(AssetResolver.AssetSet.HD, null, locale, REZ_FOLDER + file);
        GluText installed = resources.readParsed(asset, GluText.class, contents -> {
            if (!(JsonReader.parse(contents) instanceof List<?> entries)) {
                throw Exceptions.newIOException("{0} must be a list of entries.", file);
            }

            Map<String, String> values = new HashMap<>();
            List<String> ordered = new ArrayList<>();

            for (Object entry : entries) {
                if (entry instanceof Map<?, ?> map && map.get("Key") instanceof String key && map.get("Value") instanceof String value) {
                    String decoded = StatText.decode(value);

                    values.put(key, decoded);
                    ordered.add(decoded);
                }
            }

            return new GluText(values, ordered, NO_TEXTS);
        });

        return installed.withTexts(key -> ScrClientExtensionUtils.findText(key, target));
    }

    private final @NotNull Map<String, String> values;
    private final @NotNull List<String> ordered;
    private final @NotNull Function<@NotNull String, @Nullable String> texts;

    private GluText(@NotNull Map<String, String> values, @NotNull List<String> ordered, @NotNull Function<@NotNull String, @Nullable String> texts) {
        this.values  = values;
        this.ordered = ordered;
        this.texts   = texts;
    }

    /**
     * Reads the requested entry: the table's string of the key, otherwise the text of the key it gets besides its own ({@link #withTexts}).
     *
     * @param key the string key
     * @return the string, or an empty string for an unknown key
     */
    public @NotNull String get(@NotNull String key) {
        String value = this.values.get(key);

        if (value != null) {
            return value;
        }

        String text = this.texts.apply(key);

        return text == null ? "" : text;
    }

    /**
     * Reads a string by its one-based file position.
     *
     * @param number the one-based position
     * @return the string, or an empty string outside the table
     */
    public @NotNull String getByNumber(int number) {
        return number < 1 || number > this.ordered.size() ? "" : this.ordered.get(number - 1);
    }

    /**
     * Tests whether a text key is present.
     *
     * @param key the string key
     * @return {@code true} if the table has the key, {@code false} otherwise
     */
    public boolean contains(@NotNull String key) {
        return this.values.containsKey(key);
    }

    /**
     * Creates a table of the same strings that answers the keys it lacks with other texts.
     *
     * @param texts finds the text of a key the table lacks, {@code null} for none
     * @return the created {@link GluText} instance
     */
    public @NotNull GluText withTexts(@NotNull Function<@NotNull String, @Nullable String> texts) {
        return new GluText(this.values, this.ordered, texts);
    }
}
