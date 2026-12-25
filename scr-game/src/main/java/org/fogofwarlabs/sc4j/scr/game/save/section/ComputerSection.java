package org.fogofwarlabs.sc4j.scr.game.save.section;

import org.fogofwarlabs.sc4j.scr.game.ai.ComputerPlayerPhase;
import org.fogofwarlabs.sc4j.scr.game.resource.ResourceAreas;
import org.fogofwarlabs.sc4j.scr.game.save.*;
import org.fogofwarlabs.sc4j.scr.game.state.Game;
import org.jetbrains.annotations.NotNull;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Writes and restores twenty computer-player sections in the following order:
 * <ul>
 *     <li>the region count DWORD, the military pool ({@link ComputerPlayerPhase#SAVED_MILITARY_SIZE}) and one section of
 *     region records per owner, owner {@code 7} first, the guard pool and the owners' guard lists, the worker, building and town
 *     pools and the owners' town lists, and the eight player records ({@link ComputerPlayerPhase#writeSaveSections});</li>
 *     <li>the script pool and its active list ({@link ComputerPlayerPhase#writeSaveScriptSections});</li>
 *     <li>the resource area table ({@link ResourceAreas#writeSaveRecords}).</li>
 * </ul>
 * Writing clears the free pool records. Reading recreates region records for the saved region count.
 */
public final class ComputerSection implements SaveSection {
    /**
     * Creates a {@link ComputerSection} instance.
     */
    public ComputerSection() {
    }

    /**
     * Writes the part from the saved game.
     *
     * @param context the saved game
     * @param output  the file output
     */
    @Override
    public void write(@NotNull SaveGameContext context, @NotNull SaveFileWriter output) {
        Game game = context.getGame();
        ComputerPlayerPhase phase = SaveGameUtils.require(game.getComputerPlayerPhase(), "computer-player phase");
        ResourceAreas areas = SaveGameUtils.require(game.getResourceAreas(), "resource areas");
        SaveReferences references = new SaveReferences(game);
        ByteBuffer resourceAreas = ByteBuffer.allocate(ResourceAreas.SAVED_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        phase.writeSaveSections(output::writeSection, references, true);
        phase.writeSaveScriptSections(output::writeSection, true);

        areas.writeSaveRecords(resourceAreas);
        output.writeSection(resourceAreas.array());
    }

    /**
     * Reads the part into the restored game.
     *
     * @param context the restored game
     * @param input   the file input
     */
    @Override
    public void read(@NotNull SaveGameContext context, @NotNull SaveFileReader input) {
        Game game = context.getGame();
        ComputerPlayerPhase phase = SaveGameUtils.require(game.getComputerPlayerPhase(), "computer-player phase");
        ResourceAreas areas = SaveGameUtils.require(game.getResourceAreas(), "resource areas");
        SaveReferences references = new SaveReferences(game);

        phase.readSaveSections(input::readSection, references);
        phase.readSaveScriptSections(input::readSection);

        ByteBuffer resourceAreas = ByteBuffer.wrap(input.readSection(ResourceAreas.SAVED_SIZE)).order(ByteOrder.LITTLE_ENDIAN);

        areas.readSaveRecords(resourceAreas);
    }
}
