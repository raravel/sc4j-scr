package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.scr.core.AuditedResourceUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceKeys;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Reads the installed resources of the display panels ({@link ScrDisplayPanels}): the replay status-button and statistics panel definitions,
 * the replay progress textures and the English replay label texts. The resources are files of the installation ({@link ResourceTypes#FILE})
 * read through the client's resource provider and checked against the SHA-256 digests of their audited assets.
 */
final class PanelResourceUtils {
    /**
     * The interface file of the SD status-button panel of replay playback, whose name has the {@code n} suffix, and its audited digest.
     */
    private static final @NotNull String REPLAY_STATUS_BUTTON_DIALOG = "statbtnn";
    private static final @NotNull String REPLAY_STATUS_BUTTON_DIGEST = "8df31d833042d1bbd10570c034a23526e1e9bc570522698f7c1823bd1d0b8568";

    /**
     * The interface file of the SD statistics panel and its audited digest.
     */
    private static final @NotNull String STATISTICS_PANEL_DIALOG = "statdata";
    private static final @NotNull String STATISTICS_PANEL_DIGEST = "91ab528ba760c255e970fe7b2e04c1ca311883ea6ee45c1f552492b7b9d93d09";

    /**
     * The folder of the SD console textures, the console races in the order of the replay progress textures, the names of the full and the
     * empty progress bar with their audited digests, and the extension of the textures.
     */
    private static final @NotNull String CONSOLE_FOLDER = "SD/game/consoles/";
    private static final @NotNull List<String> CONSOLE_RACES = List.of("zerg", "terran", "protoss");
    private static final @NotNull List<String> PROGRESS_NAMES = List.of("pbrfull", "pbrempt");
    private static final @NotNull List<String> PROGRESS_DIGESTS = List.of("6d7f3464429d7744bb88475d65476dd0ee2dbad855d97b55e76c0a96953ab92c",
                                                                          "c09418f1815c57116152007c7ed22fccb2bbfdf9b0e868d321a8dd4dcbbecbe2");
    private static final @NotNull String TEXTURE_EXTENSION = ".DDS";

    /**
     * The English string tables the replay label values are audited against: the one-based string table and the named {@code gluAll}
     * dictionary, with their audited digests.
     */
    private static final @NotNull String INDEXED_TEXT_FILE = "locales/enUS/Assets/rez/stat_txt.json";
    private static final @NotNull String INDEXED_TEXT_DIGEST = "94dd1c99158b2c11cb20758e7c09fa925a1ab936165b9517acdc8ff8d6e41713";
    private static final @NotNull String NAMED_TEXT_FILE = "locales/enUS/Assets/rez/gluAll.json";
    private static final @NotNull String NAMED_TEXT_DIGEST = "c7360bd51ec77fd297e2cc31d6434f731963ad6940adac70ed859323ce226d1f";
    /**
     * The values of {@code 609}, {@code scoreTIME_s}, {@code 60C}, {@code gameSPEED}, the seven speed names and {@code 60A} in the audited
     * English tables.
     */
    private static final @NotNull List<String> LABEL_VALUES = List.of("Replay Progress", "Elapsed Time: %s", "Seeking To: %s", "Speed:",
                                                                      "Slowest", "Slower", "Slow", "Normal", "Fast", "Faster", "Fastest",
                                                                      "Paused");

    /**
     * The English RC3 dictionary the initial replay label texts are audited against, its audited digest, the number of initial texts and
     * their value before the first replay label update.
     */
    private static final @NotNull String INITIAL_TEXT_FILE = "locales/enUS/Assets/rez/RC3.json";
    private static final @NotNull String INITIAL_TEXT_DIGEST = "e640520a392c6c817d9258220b990dc7ff8cfd0c69424f912be1962a8f3d07f1";
    private static final int INITIAL_LABEL_COUNT = 4;
    private static final @NotNull String INITIAL_LABEL_TEXT = "<<PLACEHOLDER>>";

    /**
     * Reads the audited SD status-button panel of replay playback, the interface file under its dialog key ({@link ScrResourceKeys#ofDialog}).
     *
     * @param resources the client's resource provider
     * @return the complete verified JSON resource
     * @throws IOException                   if the resource cannot be read
     * @throws UnsupportedOperationException if the installed resource is unaudited
     */
    static byte @NotNull [] readReplayStatusButtonDefinition(@NotNull ScrResourceProvider resources) throws IOException {
        return AuditedResourceUtils.require(resources.readFile(ScrResourceKeys.ofDialog(REPLAY_STATUS_BUTTON_DIALOG)), REPLAY_STATUS_BUTTON_DIGEST,
                                            "Unaudited replay status-button definition");
    }

    /**
     * Reads the audited SD statistics panel definition, the interface file under its dialog key ({@link ScrResourceKeys#ofDialog}).
     *
     * @param resources the client's resource provider
     * @return the complete verified JSON resource
     * @throws IOException                   if the resource cannot be read
     * @throws UnsupportedOperationException if the installed resource is unaudited
     */
    static byte @NotNull [] readStatisticsPanelDefinition(@NotNull ScrResourceProvider resources) throws IOException {
        return AuditedResourceUtils.require(resources.readFile(ScrResourceKeys.ofDialog(STATISTICS_PANEL_DIALOG)), STATISTICS_PANEL_DIGEST,
                                            "Unaudited statistics-panel definition");
    }

    /**
     * Reads the audited SD replay progress textures of the three console races: the full and the empty progress bar of each.
     *
     * @param resources the client's resource provider
     * @return full and empty DDS payloads in Zerg, Terran and Protoss order, each read afresh
     * @throws IOException                   if an installed texture cannot be read
     * @throws UnsupportedOperationException if a texture differs from the audited SD asset
     */
    static byte @NotNull [] @NotNull [] readReplayProgressResources(@NotNull ScrResourceProvider resources) throws IOException {
        byte[][] textures = new byte[CONSOLE_RACES.size() * PROGRESS_NAMES.size()][];

        for (int raceIndex = 0; raceIndex < CONSOLE_RACES.size(); raceIndex++) {
            for (int textureIndex = 0; textureIndex < PROGRESS_NAMES.size(); textureIndex++) {
                String path = CONSOLE_FOLDER + CONSOLE_RACES.get(raceIndex) + "/" + PROGRESS_NAMES.get(textureIndex) + TEXTURE_EXTENSION;
                int index = raceIndex * PROGRESS_NAMES.size() + textureIndex;

                textures[index] = AuditedResourceUtils.require(resources.readFile(path), PROGRESS_DIGESTS.get(textureIndex),
                                                               "Unaudited replay progress texture " + path);
            }
        }

        return textures;
    }

    /**
     * Checks the audited English string tables ({@code stat_txt.json} and {@code gluAll.json}) and returns the twelve replay label values they
     * hold, as US-ASCII bytes.
     *
     * @param resources the client's resource provider
     * @return the byte strings for {@code 609}, {@code scoreTIME_s}, {@code 60C}, {@code gameSPEED}, seven speed names and {@code 60A}
     * @throws IOException                   if either installed resource cannot be read
     * @throws UnsupportedOperationException if a resource differs from the audited English asset
     */
    static byte @NotNull [] @NotNull [] readReplayLabelsLocalization(@NotNull ScrResourceProvider resources) throws IOException {
        AuditedResourceUtils.require(resources.readFile(INDEXED_TEXT_FILE), INDEXED_TEXT_DIGEST, "Unaudited English replay string table");
        AuditedResourceUtils.require(resources.readFile(NAMED_TEXT_FILE), NAMED_TEXT_DIGEST, "Unaudited English replay dictionary");

        byte[][] localizedText = new byte[LABEL_VALUES.size()][];

        for (int index = 0; index < localizedText.length; index++) {
            localizedText[index] = LABEL_VALUES.get(index).getBytes(StandardCharsets.US_ASCII);
        }

        return localizedText;
    }

    /**
     * Checks the audited English RC3 dictionary ({@code RC3.json}) and returns the four initial replay label texts it holds, as US-ASCII bytes:
     * the label texts before the first replay label update.
     *
     * @param resources the client's resource provider
     * @return the texts of the labels {@code -45}, {@code -46}, {@code -47} and {@code -48}
     * @throws IOException                   if the installed dictionary cannot be read
     * @throws UnsupportedOperationException if the dictionary differs from the audited English asset
     */
    static byte @NotNull [] @NotNull [] readReplayLabelInitialText(@NotNull ScrResourceProvider resources) throws IOException {
        AuditedResourceUtils.require(resources.readFile(INITIAL_TEXT_FILE), INITIAL_TEXT_DIGEST, "Unaudited English replay initial text");

        byte[][] initialText = new byte[INITIAL_LABEL_COUNT][];

        for (int index = 0; index < initialText.length; index++) {
            initialText[index] = INITIAL_LABEL_TEXT.getBytes(StandardCharsets.US_ASCII);
        }

        return initialText;
    }

    private PanelResourceUtils() {
    }
}
