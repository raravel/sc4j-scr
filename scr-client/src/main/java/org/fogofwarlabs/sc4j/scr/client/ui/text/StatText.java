package org.fogofwarlabs.sc4j.scr.client.ui.text;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.base.json.JsonReader;
import org.fogofwarlabs.sc4j.engine.client.text.NameSubstitution;
import org.fogofwarlabs.sc4j.engine.client.text.TextSubstitutionHook;
import org.fogofwarlabs.sc4j.scr.client.world.ScrGameView;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.text.LegacyTextUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.data.type.button.ButtonDefinition;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Holds localized interface strings loaded from {@code stat_txt.json}.
 * String IDs are one-based file positions. Escape sequences are decoded when the table is parsed;
 * button strings retain their hotkey, type and text colour control characters.
 */
public final class StatText {
    /**
     * The one-based string of the first unit name; unit type {@code n} uses {@code n + 1}.
     */
    public static final int FIRST_UNIT_NAME = 1;

    /**
     * The zero-based position of the first rank string ({@code STR_FIRST_TERRAN_RANK}); units.dat sublabel {@code n} uses
     * position {@code 1300 + n}.
     */
    public static final int RANK_BASE = 1300;

    private static final @NotNull String SERVICE_NAME = "Battle.net";
    private static final @NotNull String PRODUCT_NAME = "Beacon.Link";
    /**
     * The registered sign the installed text puts after the service's name; Beacon.Link has none.
     */
    private static final @NotNull String REGISTERED_SIGN = "\u00AE";
    private static final @NotNull NameSubstitution REGISTERED_NAME_SUBSTITUTION = new NameSubstitution(SERVICE_NAME + REGISTERED_SIGN, PRODUCT_NAME);
    private static final @NotNull NameSubstitution NAME_SUBSTITUTION = new NameSubstitution(SERVICE_NAME, PRODUCT_NAME);
    /**
     * The substitution applied to every decoded interface string: the online service's name {@code Battle.net}, with or without its registered
     * sign, is shown as {@code Beacon.Link} (SC4J's own online service, not a registered name). It applies at the one decode step of the installed
     * string tables ({@link #decode}: {@code stat_txt}, {@code gluAll}, {@code network}, {@code RC3} and the campaign names), never to keys, file
     * names, protocol IDs or text that a map or a player wrote; the domain name {@code battle.net} is kept.
     */
    public static final @NotNull TextSubstitutionHook PRODUCT_NAME_SUBSTITUTION = text -> NAME_SUBSTITUTION.substitute(REGISTERED_NAME_SUBSTITUTION.substitute(text));

    /**
     * The asset path of the installed strings, below the folder of their locale.
     */
    private static final @NotNull String STAT_TEXT_FILE = "rez/stat_txt.json";

    /**
     * The first character that is not a control character.
     */
    private static final char FIRST_PRINTABLE_CHARACTER = ' ';
    private static final int UNICODE_ESCAPE_LENGTH = 6;
    private static final int UNICODE_DIGITS_OFFSET = 2;
    private static final int HEXADECIMAL_RADIX = 16;

    /**
     * Creates a {@link StatText} instance from the installed strings of a locale.
     *
     * @param resources the resource provider of the installation
     * @param locale    the locale folder, for example {@code enUS} or {@code koKR}
     * @return the created {@link StatText} instance
     * @throws IOException if the file is missing or malformed
     */
    public static @NotNull StatText load(@NotNull ScrResourceProvider resources, @NotNull String locale) throws IOException {
        // The localized asset: the locale, then enUS, then the unlocalized file.
        return parse(resources.readFile(ScrResourceKeys.ofAsset(AssetResolver.AssetSet.HD, null, locale, STAT_TEXT_FILE)), locale);
    }

    /**
     * Creates a {@link StatText} instance of an unknown locale from the contents of a {@code stat_txt.json} file.
     *
     * @param contents the file contents
     * @return the created {@link StatText} instance
     * @throws IOException if the contents are not a list of entries with a {@code Value}
     */
    public static @NotNull StatText parse(byte @NotNull [] contents) throws IOException {
        return parse(contents, null);
    }

    private static @NotNull StatText parse(byte @NotNull [] contents, @Nullable String locale) throws IOException {
        if (!(JsonReader.parse(contents) instanceof List<?> entries)) {
            throw Exceptions.newIOException("stat_txt.json must be a list of entries.");
        }

        List<String> strings = new ArrayList<>(entries.size());

        for (Object entry : entries) {
            if (!(entry instanceof Map<?, ?> map) || !(map.get("Value") instanceof String value)) {
                throw Exceptions.newIOException("A stat_txt.json entry has no string Value.");
            }

            strings.add(decode(value));
        }

        return new StatText(locale, strings);
    }

    /**
     * Decodes Unicode and line-break escape sequences in installed string values, then applies the client's product name
     * through {@link #PRODUCT_NAME_SUBSTITUTION}.
     *
     * @param value the string value as stored in the JSON file
     * @return the decoded string
     */
    public static @NotNull String decode(@NotNull String value) {
        StringBuilder builder = new StringBuilder(value.length());

        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);

            if (character != '\\' || index + 1 >= value.length()) {
                builder.append(character);

                continue;
            }

            char escape = value.charAt(index + 1);

            if (escape == 'u' && index + UNICODE_ESCAPE_LENGTH <= value.length()) {
                try {
                    builder.append((char) Integer.parseInt(value.substring(index + UNICODE_DIGITS_OFFSET, index + UNICODE_ESCAPE_LENGTH),
                                                           HEXADECIMAL_RADIX));

                    index += UNICODE_ESCAPE_LENGTH - 1;

                    continue;
                } catch (NumberFormatException exception) {
                    builder.append(character);

                    continue;
                }
            }

            if (escape == 'n') {
                builder.append('\n');

                index++;

                continue;
            }

            builder.append(character);
        }

        return PRODUCT_NAME_SUBSTITUTION.substitute(builder.toString());
    }

    /**
     * Removes the control bytes (text colour codes) from a string.
     *
     * @param value the string
     * @return the visible characters; line breaks are kept
     */
    public static @NotNull String stripColors(@NotNull String value) {
        StringBuilder builder = new StringBuilder(value.length());

        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);

            if (character == '\n' || character >= ' ') {
                builder.append(character);
            }
        }

        return builder.toString();
    }

    /**
     * Returns the visible text of a button string: the text after its hotkey and button kind characters ({@link ButtonDefinition#TEXT_START})
     * without control bytes.
     *
     * @param value the button string
     * @return the visible text; line breaks are kept
     */
    public static @NotNull String toButtonText(@NotNull String value) {
        return stripColors(value.substring(Math.min(ButtonDefinition.TEXT_START, value.length())));
    }

    private static @NotNull String truncateAtNul(@NotNull String value) {
        int end = value.indexOf('\0');

        return end < 0 ? value : value.substring(0, end);
    }

    /**
     * Returns the text a string the map changed shows ({@link ScrGameView#presentMapText}). Of a string whose second character is a control
     * character, such as a button string with its hotkey and type byte, the first two characters stay as they are and the rest is a map
     * text.
     *
     * @param view  the game view
     * @param value the string
     * @return the shown string
     */
    private static @NotNull String presentMapString(@NotNull ScrGameView view, @NotNull String value) {
        if (value.length() < ButtonDefinition.TEXT_START || value.charAt(1) >= FIRST_PRINTABLE_CHARACTER) {
            return view.presentMapText(value);
        }

        return value.substring(0, ButtonDefinition.TEXT_START) + view.presentMapText(value.substring(ButtonDefinition.TEXT_START));
    }

    private final @Nullable String locale;
    private final @NotNull List<String> strings;

    private StatText(@Nullable String locale, @NotNull List<String> strings) {
        this.locale  = locale;
        this.strings = List.copyOf(strings);
    }

    /**
     * @return the locale folder the strings were loaded for ({@code enUS}, {@code koKR}, ...), or {@code null} when unknown
     */
    public @Nullable String getLocale() {
        return this.locale;
    }

    /**
     * @return the number of strings
     */
    public int getCount() {
        return this.strings.size();
    }

    /**
     * Reads an installed string by its one-based ID.
     *
     * @param id the one-based string ID
     * @return the string, or an empty string for {@code 0} or an ID outside the list
     */
    public @NotNull String getString(int id) {
        if (id <= 0 || id > this.strings.size()) {
            return "";
        }

        return this.strings.get(id - 1);
    }

    /**
     * Reads a string a plugin of the game overrides ({@link ScrGameView#findStatTextOverride}), else from the game's committed table, else the
     * installed string. {@link GameContext#getStatTextBytes} supplies the committed bytes, decoded through {@link LegacyTextUtils}.
     * A committed string of one byte (a button's hotkey) is joined with a NUL character to the text read from offset
     * {@link ButtonDefinition#TEXT_START}.
     * <p>
     * While the view's text presenter changes map texts ({@link ScrGameView#presentsMapTexts}), a string the map changed is a map text: an
     * override that differs from the installed string, or a committed string that differs from the installed table
     * ({@link ScrGameView#isStatTextChanged}). The hotkey and the type byte of a button string stay as they are.
     *
     * @param view the game view whose overrides and committed table apply, or {@code null} outside a game
     * @param id   the one-based string ID
     * @return the string
     */
    public @NotNull String getString(@Nullable ScrGameView view, int id) {
        if (view == null) {
            return this.getString(id);
        }

        String override = view.findStatTextOverride(id);

        if (override != null) {
            return view.presentsMapTexts() && !override.equals(this.getString(id)) ? presentMapString(view, override) : override;
        }

        byte[] head = view.getGameContext().getStatTextBytes(id, 0);

        if (head == null) {
            return this.getString(id);
        }

        String value = LegacyTextUtils.decode(head, 0, head.length);
        byte[] text = head.length == 1 ? view.getGameContext().getStatTextBytes(id, ButtonDefinition.TEXT_START) : null;

        if (text != null) {
            value = value + '\0' + LegacyTextUtils.decode(text, 0, text.length);
        }

        return view.presentsMapTexts() && view.isStatTextChanged(id) ? presentMapString(view, value) : value;
    }


    /**
     * Reads the name of a unit type before the first NUL character.
     *
     * @param unitType the unit type id
     * @return the unit name
     */
    public @NotNull String getUnitName(int unitType) {
        return truncateAtNul(this.getString(unitType + FIRST_UNIT_NAME));
    }

    /**
     * Reads the map's unit-type name when present, otherwise the committed or installed unit-name string.
     *
     * @param view     the game view
     * @param unitType the unit type id
     * @return the unit name
     */
    public @NotNull String getUnitName(@NotNull ScrGameView view, int unitType) {
        String mapName = view.getUnitDisplayName(unitType);

        if (mapName != null) {
            return mapName;
        }

        return truncateAtNul(this.getString(view, unitType + FIRST_UNIT_NAME));
    }

    /**
     * Reads the rank string of a units.dat sublabel.
     *
     * @param sublabel the {@code units.dat} sublabel
     * @return the rank string, or an empty string for sublabel {@code 0}
     */
    public @NotNull String getRank(int sublabel) {
        return sublabel == 0 ? "" : this.getString(RANK_BASE + sublabel + 1);
    }

    /**
     * Reads the first character of a button string as its hotkey.
     *
     * @param id the one-based string ID of the button
     * @return the hotkey character, or {@code 0} for an empty string
     */
    public char getHotkey(int id) {
        String value = this.getString(id);

        return value.isEmpty() ? 0 : value.charAt(0);
    }

    /**
     * Reads the button type byte of a button string: {@code 1} unit, {@code 2} upgrade, {@code 3} technology use,
     * {@code 4} research, {@code 7} plain.
     *
     * @param id the one-based string ID of the button
     * @return the type byte, or {@code 0} when absent
     */
    public int getButtonType(int id) {
        String value = this.getString(id);

        return value.length() < ButtonDefinition.TEXT_START ? 0 : value.charAt(1);
    }

    /**
     * Reads the visible text of an enabled button string without its hotkey, type byte or control bytes.
     *
     * @param id the one-based string ID of the button
     * @return the tooltip text; line breaks are kept
     */
    public @NotNull String getButtonText(int id) {
        return toButtonText(this.getString(id));
    }

    /**
     * Reads a string without control bytes for a disabled button or label.
     *
     * @param id the one-based string ID
     * @return the visible text; line breaks are kept
     */
    public @NotNull String getPlainText(int id) {
        return stripColors(this.getString(id));
    }
}
