package org.fogofwarlabs.sc4j.scr.client.ui.console;

import org.fogofwarlabs.sc4j.scr.game.test.GameTestResources;
import org.jetbrains.annotations.NotNull;

/**
 * Names the native captures of the {@code scr-client} test resources that the console's display panel tests read. Each constant is a resource
 * path relative to the class path root, read through {@link GameTestResources#readNativeCapture(String, String)}.
 */
final class ConsoleTestResources {
    /**
     * The native hidden statistics panel cases.
     */
    static final @NotNull String CAPTURE_HIDDEN_STATISTICS_PANEL = "native-capture/ui/hidden-statistics-panel-cases.bin";
    /**
     * The native replay button condition cases.
     */
    static final @NotNull String CAPTURE_REPLAY_BUTTON_CONDITION = "native-capture/ui/replay-button-condition-cases.bin";
    /**
     * The native replay button presentation cases.
     */
    static final @NotNull String CAPTURE_REPLAY_BUTTON_PRESENTATION = "native-capture/ui/replay-button-presentation-cases.bin";
    /**
     * The native replay display cases.
     */
    static final @NotNull String CAPTURE_REPLAY_DISPLAY = "native-capture/ui/replay-display-cases.bin";
    /**
     * The native replay label cases.
     */
    static final @NotNull String CAPTURE_REPLAY_LABEL = "native-capture/ui/replay-label-cases.bin";
    /**
     * The native empty status panel callback cases.
     */
    static final @NotNull String CAPTURE_EMPTY_STATUS_PANEL = "native-capture/ui/status-panel-cases.bin";
    /**
     * The native installed status button callback cases.
     */
    static final @NotNull String CAPTURE_INSTALLED_STATUS_PANEL_CALLBACK = "native-capture/ui/status-panel-installed-callback-cases.bin";

    /**
     * Creates a {@link ConsoleTestResources} instance.
     */
    private ConsoleTestResources() {
    }
}
