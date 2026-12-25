package org.fogofwarlabs.sc4j.scr.game.save;

import org.fogofwarlabs.sc4j.scr.game.save.section.*;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Describes the layout of the native saved games: the format mark {@link SaveGameFile#FORMAT_MARK} and the native game parts.
 */
public final class NativeSaveLayout implements SaveLayout {
    /**
     * Creates a {@link NativeSaveLayout} instance.
     */
    public NativeSaveLayout() {
    }

    /**
     * @return the plain DWORD after the banner that marks the files of this layout, {@link SaveGameFile#FORMAT_MARK}
     */
    @Override
    public int getFormatMark() {
        return SaveGameFile.FORMAT_MARK;
    }

    /**
     * Creates the parts between the pool parts and the trailer, in file order.
     * <p>
     * The native parts are the terrain overlay, the creep recession, the map arrays, the triggers, the extension block, the selections, the
     * pathing, the computer players, the map settings, the screen position and the foliage.
     *
     * @return the created game parts
     */
    @Override
    public @NotNull List<@NotNull SaveSection> createWorldParts() {
        return List.of(new TerrainOverlaySection(),
                       new CreepRecessionSection(),
                       new MapArraysSection(),
                       new TriggerSection(),
                       new ExtensionBlockSection(),
                       new SelectionSection(),
                       new PathingSection(),
                       new ComputerSection(),
                       new MapSettingsSection(),
                       new ScreenPositionSection(),
                       new FoliageSection());
    }
}
