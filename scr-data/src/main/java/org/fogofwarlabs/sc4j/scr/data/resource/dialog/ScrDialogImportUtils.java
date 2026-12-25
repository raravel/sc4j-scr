package org.fogofwarlabs.sc4j.scr.data.resource.dialog;

import org.jetbrains.annotations.NotNull;

/**
 * Names the SC:R interface files ({@code SD/rez/<name>.ui.json}) and their overlay files in a mod's jar ({@code rez/<name>.ui.json}), which the
 * SC:R dialog format reads ({@link ScrDialogFormat}).
 */
public final class ScrDialogImportUtils {
    /**
     * The folder of the interface files.
     */
    private static final @NotNull String DIALOG_FOLDER = "SD/rez/";
    /**
     * The folder of the overlay files in a mod's jar.
     */
    private static final @NotNull String OVERLAY_FOLDER = "rez/";

    /**
     * Returns the CASC path of an interface file.
     *
     * @param name the file name without {@code .ui.json}
     * @return the path below {@code SD/rez/}
     */
    public static @NotNull String getPath(@NotNull String name) {
        return DIALOG_FOLDER + name + ScrDialogFormat.FILE_SUFFIX;
    }

    /**
     * Returns the path of a dialog's overlay file in a mod's jar.
     *
     * @param name the file name without {@code .ui.json}
     * @return the path below {@code rez/} from the jar root
     */
    public static @NotNull String getOverlayPath(@NotNull String name) {
        return OVERLAY_FOLDER + name + ScrDialogFormat.FILE_SUFFIX;
    }

    private ScrDialogImportUtils() {
    }
}
