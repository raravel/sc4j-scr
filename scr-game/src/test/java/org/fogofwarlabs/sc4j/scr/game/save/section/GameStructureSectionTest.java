package org.fogofwarlabs.sc4j.scr.game.save.section;

import org.fogofwarlabs.sc4j.engine.map.WorldRegion;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.game.replay.ReplayRuntime;
import org.fogofwarlabs.sc4j.scr.game.save.SaveFileReader;
import org.fogofwarlabs.sc4j.scr.game.save.SaveFileWriter;
import org.fogofwarlabs.sc4j.scr.game.save.SaveGameContext;
import org.fogofwarlabs.sc4j.scr.game.state.GameContext;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.fogofwarlabs.sc4j.scr.game.trigger.ScrTriggerContext;
import org.fogofwarlabs.sc4j.scr.game.trigger.TriggerLocation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Checks that a restore of the saved game structure writes each bound of a trigger location whole, so the region listeners hear one change for
 * each changed bound.
 */
@RequiresInstallation
final class GameStructureSectionTest {
    private static final int LOCATION_INDEX = 7;
    private static final int LOCATION_LEFT = 100;
    private static final int LOCATION_TOP = 100;
    private static final int LOCATION_RIGHT = 163;
    private static final int LOCATION_BOTTOM = 131;

    /**
     * The saved left and bottom bounds; every byte of each differs from {@link #LOCATION_LEFT} and {@link #LOCATION_BOTTOM}, so a byte-wise
     * restore would change the location four times for each.
     */
    private static final int SAVED_LEFT = 0x01010101;
    private static final int SAVED_BOTTOM = 0x02020202;

    /**
     * The offsets of the left and bottom bounds in a location record.
     */
    private static final int LEFT_BOUND_OFFSET = 0;
    private static final int BOTTOM_BOUND_OFFSET = 12;

    @Test
    void restore_should_change_a_location_once_for_each_changed_bound() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ReplayRuntime runtime = RunningGameScenario.start(data);
            SaveGameContext context = new SaveGameContext(runtime, null);
            ScrTriggerContext triggers = runtime.getGame().getTriggerContext();

            Assertions.assertNotNull(triggers);

            TriggerLocation location = triggers.getLocation(LOCATION_INDEX);
            SaveFileWriter output = new SaveFileWriter();

            location.setBounds(LOCATION_LEFT, LOCATION_TOP, LOCATION_RIGHT, LOCATION_BOTTOM);

            new GameStructureSection().write(context, output);

            byte[] structure = new SaveFileReader(output.toByteArray(), 0).readSection(GameContext.CONTEXT_SIZE);
            ByteBuffer fields = ByteBuffer.wrap(structure).order(ByteOrder.LITTLE_ENDIAN);
            int record = ScrTriggerContext.LOCATIONS_OFFSET + LOCATION_INDEX * ScrTriggerContext.LOCATION_RECORD_SIZE;

            fields.putInt(record + LEFT_BOUND_OFFSET, SAVED_LEFT);
            fields.putInt(record + BOTTOM_BOUND_OFFSET, SAVED_BOTTOM);

            List<WorldRegion> changes = new ArrayList<>();

            triggers.requireRegions().addChangeListener((region, current) -> changes.add(current));

            GameStructureSection.restore(context, structure);

            Assertions.assertEquals(SAVED_LEFT, location.getLeft());
            Assertions.assertEquals(LOCATION_TOP, location.getTop());
            Assertions.assertEquals(LOCATION_RIGHT, location.getRight());
            Assertions.assertEquals(SAVED_BOTTOM, location.getBottom());
            Assertions.assertEquals(List.of(location, location), changes);
        }
    }
}
