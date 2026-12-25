package org.fogofwarlabs.sc4j.scr.client.configuration;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Parses the values shared by the options ({@link ScrOptions}) and the launch options ({@link ClientOptions}).
 * <p>
 * Both accept the same spellings, case-insensitively, and report an invalid value with the same message: {@code "<name> must be one of <values>."},
 * where the name is the option key ({@code graphics.hdSkin}) or the launch option ({@code --hd-skin}).
 */
public final class ClientValuesUtils {
    /**
     * The highest frame rate limit; {@code 0} means no limit.
     */
    static final int MAXIMUM_FRAME_RATE_LIMIT = 1000;

    /**
     * The message of a numeric option whose value is not a number: the option, then the value.
     */
    private static final @NotNull String NUMBER_MESSAGE = "{0} must be a number, not \"{1}\".";

    /**
     * Parses the HD unit skin from an option or settings value.
     *
     * @param name  the option or settings key reported for invalid input
     * @param value the supplied value
     * @return the skin folder of {@code presale} or {@code carbot}; {@code null} for {@code default}
     * @throws IllegalArgumentException if the value is not supported
     */
    static @Nullable String parseHdSkin(@NotNull String name, @Nullable Object value) {
        return switch (parseChoice(name, value, "default", "presale", "carbot")) {
            case "presale" -> "PreSale";
            case "carbot" -> "Carbot";
            default -> null;
        };
    }

    /**
     * Parses a decimal integer of a launch option.
     *
     * @param name  the option reported for invalid input
     * @param value the supplied value
     * @return the integer
     * @throws IllegalArgumentException if the value is not a decimal integer
     */
    static int parseInteger(@NotNull String name, @NotNull String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw Exceptions.newIllegalArgumentException(exception, NUMBER_MESSAGE, name, value);
        }
    }

    /**
     * Parses a decimal long integer of a launch option.
     *
     * @param name  the option reported for invalid input
     * @param value the supplied value
     * @return the long integer
     * @throws IllegalArgumentException if the value is not a decimal integer
     */
    static long parseLong(@NotNull String name, @NotNull String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException exception) {
            throw Exceptions.newIllegalArgumentException(exception, NUMBER_MESSAGE, name, value);
        }
    }

    /**
     * Parses one of the allowed values from an option or settings value and returns its canonical spelling, using locale-independent case
     * conversion.
     *
     * @param name    the option or settings key reported for invalid input
     * @param value   the supplied value
     * @param allowed the supported canonical spellings
     * @return the matching canonical spelling
     * @throws IllegalArgumentException if the value does not match an allowed spelling
     */
    static @NotNull String parseChoice(@NotNull String name, @Nullable Object value, @NotNull String @NotNull ... allowed) {
        if (value instanceof String text) {
            String normalized = text.toLowerCase(Locale.ROOT);

            for (String candidate : allowed) {
                if (candidate.equals(normalized)) {
                    return candidate;
                }
            }
        }

        throw Exceptions.newIllegalArgumentException("{0} must be one of {1}.", name, String.join(", ", allowed));
    }

    /**
     * Creates a {@link ClientValuesUtils} instance.
     */
    private ClientValuesUtils() {
    }
}
