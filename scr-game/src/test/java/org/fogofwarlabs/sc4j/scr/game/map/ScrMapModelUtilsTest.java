package org.fogofwarlabs.sc4j.scr.game.map;

import org.fogofwarlabs.sc4j.engine.content.type.ResourceKind;
import org.fogofwarlabs.sc4j.engine.map.MapModel;
import org.fogofwarlabs.sc4j.engine.map.PreplacedUnit;
import org.fogofwarlabs.sc4j.scr.content.ScrNativeIds;
import org.fogofwarlabs.sc4j.scr.content.ScrResources;
import org.fogofwarlabs.sc4j.scr.content.ScrUnitIds;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkFile;
import org.fogofwarlabs.sc4j.scr.data.format.chk.ChkUnit;
import org.fogofwarlabs.sc4j.scr.game.player.PlayerTable;
import org.fogofwarlabs.sc4j.scr.game.resource.ScrHarvestSystem;
import org.fogofwarlabs.sc4j.scr.game.state.GameData;
import org.fogofwarlabs.sc4j.scr.game.test.RunningGameScenario;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;

/**
 * Checks that the engine map model of a CHK map names the neutral slot and gives the resource containers the resource amounts of their records,
 * an emptied container its kind with amount {@code 0}.
 */
@RequiresInstallation
final class ScrMapModelUtilsTest {
    private static final int WORD_MASK = 0xFFFF;

    /**
     * The size of a CHK section header: the four-character name and the payload size.
     */
    private static final int SECTION_HEADER_SIZE = 8;
    /**
     * The payload size of the {@code ERA } section: the tileset WORD.
     */
    private static final int TILESET_SIZE = 2;
    /**
     * The offsets of the fields of a {@code UNIT} record that the map model reads.
     */
    private static final int RECORD_X_OFFSET = 4;
    private static final int RECORD_Y_OFFSET = 6;
    private static final int RECORD_TYPE_OFFSET = 8;
    private static final int RECORD_VALID_ELEMENTS_OFFSET = 14;
    private static final int RECORD_OWNER_OFFSET = 16;
    private static final int RECORD_RESOURCE_AMOUNT_OFFSET = 20;

    /**
     * The emptied container map: the count of its records (an emptied mineral field, a mineral field without a valid amount and a geyser), their
     * position and the geyser's amount.
     */
    private static final int RECORD_COUNT = 3;
    private static final int RECORD_POSITION = 320;
    private static final int GEYSER_AMOUNT = 5000;

    /**
     * Writes one {@code UNIT} record of a neutral unit to the next {@link ChkUnit#ENTRY_SIZE} bytes of a buffer.
     *
     * @param buffer        the little-endian buffer at the record's first byte
     * @param unitType      the unit type of the record
     * @param validElements the valid elements flags of the record
     * @param amount        the resource amount of the record
     */
    private static void putRecord(@NotNull ByteBuffer buffer, int unitType, int validElements, int amount) {
        int start = buffer.position();

        buffer.putShort(start + RECORD_X_OFFSET, (short) RECORD_POSITION);
        buffer.putShort(start + RECORD_Y_OFFSET, (short) RECORD_POSITION);
        buffer.putShort(start + RECORD_TYPE_OFFSET, (short) unitType);
        buffer.putShort(start + RECORD_VALID_ELEMENTS_OFFSET, (short) validElements);
        buffer.put(start + RECORD_OWNER_OFFSET, (byte) PlayerTable.NEUTRAL_PLAYER_ID);
        buffer.putInt(start + RECORD_RESOURCE_AMOUNT_OFFSET, amount);
        buffer.position(start + ChkUnit.ENTRY_SIZE);
    }


    @Test
    void create_should_name_the_neutral_slot_and_the_resource_amounts_of_the_records() throws IOException {
        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            MapModel model = RunningGameScenario.start(data).getGame().getEngineGame().getMap();
            Iterator<PreplacedUnit> preplaced = model.getPreplacedUnits().iterator();
            int mineralFields = 0;
            int geysers = 0;

            Assertions.assertEquals(List.of(PlayerTable.NEUTRAL_PLAYER_ID), model.getNeutralSlots());

            for (ChkUnit record : model.get(ScrMapModelUtils.CHK).getUnits()) {
                int unitType = record.getUnitId() & WORD_MASK;

                if (unitType == ScrUnitIds.SPECIAL_START_LOCATION || ScrNativeIds.unitOf(unitType) == null) {
                    continue;
                }

                PreplacedUnit unit = preplaced.next();
                ResourceKind kind = ScrHarvestSystem.findContainerKind(unitType);
                int amount = (int) record.getResourceAmount() & WORD_MASK;

                if (kind == null || (record.getValidElementsFlags() & ChkUnit.ELEMENT_RESOURCE_AMOUNT) == 0) {
                    Assertions.assertNull(unit.getResourceKind());
                    Assertions.assertEquals(0, unit.getResourceAmount());

                    continue;
                }

                Assertions.assertSame(kind, unit.getResourceKind());
                Assertions.assertEquals(amount, unit.getResourceAmount());

                if (kind == ScrResources.MINERALS) {
                    mineralFields++;
                } else {
                    geysers++;
                }
            }

            Assertions.assertFalse(preplaced.hasNext());
            Assertions.assertTrue(mineralFields > 0);
            Assertions.assertTrue(geysers > 0);
        }
    }

    @Test
    void create_should_give_an_emptied_container_its_kind_with_amount_0() throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(SECTION_HEADER_SIZE + TILESET_SIZE + SECTION_HEADER_SIZE + RECORD_COUNT * ChkUnit.ENTRY_SIZE)
                                      .order(ByteOrder.LITTLE_ENDIAN);

        buffer.put(ChkFile.TILESET_SECTION.getBytes(StandardCharsets.ISO_8859_1)).putInt(TILESET_SIZE).putShort((short) 0);
        buffer.put(ChkFile.UNIT_SECTION.getBytes(StandardCharsets.ISO_8859_1)).putInt(RECORD_COUNT * ChkUnit.ENTRY_SIZE);
        putRecord(buffer, ScrUnitIds.RESOURCE_MINERAL_FIELD, ChkUnit.ELEMENT_RESOURCE_AMOUNT, 0);
        putRecord(buffer, ScrUnitIds.RESOURCE_MINERAL_FIELD, 0, 0);
        putRecord(buffer, ScrUnitIds.RESOURCE_VESPENE_GEYSER, ChkUnit.ELEMENT_RESOURCE_AMOUNT, GEYSER_AMOUNT);

        try (GameData data = GameData.loadFrom(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrTerrainGrid terrain = RunningGameScenario.start(data).getGame().getTerrain();
            List<PreplacedUnit> units = ScrMapModelUtils.create(ChkFile.parse(buffer.array()), terrain).getPreplacedUnits();

            Assertions.assertEquals(RECORD_COUNT, units.size());
            Assertions.assertSame(ScrResources.MINERALS, units.get(0).getResourceKind(), "an emptied mineral field");
            Assertions.assertEquals(0, units.get(0).getResourceAmount());
            Assertions.assertNull(units.get(1).getResourceKind(), "a mineral field without a valid amount");
            Assertions.assertSame(ScrResources.GAS, units.get(2).getResourceKind());
            Assertions.assertEquals(GEYSER_AMOUNT, units.get(2).getResourceAmount());
        }
    }
}
