package org.fogofwarlabs.sc4j.scr.client.ui.text;

import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.function.IntFunction;

/**
 * Builds the {@code stat_txt} string tables that the text and hotkey tests read: one JSON entry per string id, parsed as
 * the installed table is.
 */
public final class StatTextScenario {
    /**
     * Encodes the strings {@code 1} through {@code lastId} as a {@code stat_txt} JSON table and parses it.
     *
     * @param lastId the last one-based string id of the table
     * @param values the JSON string content of each id, for example {@code ""} for an empty string
     * @return the parsed text table
     * @throws IOException if the encoded table cannot be parsed
     */
    public static @NotNull StatText createStatText(int lastId, @NotNull IntFunction<String> values) throws IOException {
        StringBuilder json = new StringBuilder("[");

        for (int id = 1; id <= lastId; id++) {
            String value = values.apply(id);

            json.append(id == 1 ? "" : ",").append("{\"Key\":\"k").append(id).append("\",\"Value\":\"").append(value).append("\"}");
        }

        return StatText.parse(json.append(']').toString().getBytes(StandardCharsets.UTF_8));
    }


    /**
     * Creates a {@link StatTextScenario} instance.
     */
    private StatTextScenario() {
    }
}
