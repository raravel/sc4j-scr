package org.fogofwarlabs.sc4j.scr.client.glue.campaign;

import org.fogofwarlabs.sc4j.scr.client.glue.CharacterFile;
import org.fogofwarlabs.sc4j.scr.core.test.ExternalInput;
import org.fogofwarlabs.sc4j.scr.core.test.RequiresInstallation;
import org.fogofwarlabs.sc4j.scr.core.test.TestWorkUtils;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.resource.ScrResourceProvider;
import org.fogofwarlabs.sc4j.scr.game.session.setup.CampaignMissions;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.io.IOException;

/**
 * Checks the campaign episode entries: episode endings, next entries, the scenario lookup by file name and typed mission choices.
 */
final class CampaignEpisodesTest {
    private static final int LAST_ORIGINAL_PROTOSS_MISSION = 31;
    private static final int LAST_ORIGINAL_PROTOSS_CINEMATIC = 23;
    private static final int LAST_EXPANSION_TERRAN_MISSION = 48;
    private static final int TERMINATING_MISSION = 0;
    private static final int EXPANSION_ZERG_BRANCH = 53;
    private static final int EXPANSION_ZERG_FIFTH = 58;
    /**
     * The missions whose file names start with {@code zerg04}: the StarCraft campaign's first, the Brood War one later.
     */
    private static final int ORIGINAL_ZERG_FOURTH = 15;
    private static final int EXPANSION_ZERG_FOURTH = 52;
    private static final int AFTER_ORIGINAL_ZERG_FOURTH = 16;

    /**
     * The missions of typed mission choices: the tutorial and the next Terran mission, the first Zerg mission, the tenth Protoss mission, the
     * first Brood War Protoss mission, the Brood War Terran fifth mission's variant, the Brood War Zerg fourth mission, its first and its last
     * variant.
     */
    private static final int TUTORIAL_MISSION = 1;
    private static final int SECOND_TERRAN_MISSION = 2;
    private static final int FIRST_ZERG_MISSION = 12;
    private static final int TENTH_PROTOSS_MISSION = 31;
    private static final int FIRST_EXPANSION_PROTOSS_MISSION = 32;
    private static final int EXPANSION_TERRAN_VARIANT = 45;
    private static final int LAST_EXPANSION_ZERG_VARIANT = 57;

    /**
     * Checks the mission a typed line chooses.
     *
     * @param line      the typed line
     * @param expansion whether the mission is a Brood War mission
     * @param episode   the episode of the mission
     * @param mission   the mission index
     */
    private static void assertTypedMission(@NotNull String line, boolean expansion, CharacterFile.@NotNull Race episode, int mission) {
        CampaignEpisodes.Entry entry = CampaignEpisodes.findTypedMission(line);

        Assertions.assertNotNull(entry, line);
        Assertions.assertEquals(expansion, entry.isExpansion(), line);
        Assertions.assertEquals(episode, entry.getProgressRace(), line);
        Assertions.assertEquals(mission, entry.getMission(), line);
    }

    @Test
    void last_episodes_end_with_terminator_and_only_original_campaign_shows_ending() {
        CampaignEpisodes.Entry protoss = CampaignEpisodes.findMissionEntry(false, LAST_ORIGINAL_PROTOSS_MISSION);

        Assertions.assertNotNull(protoss);

        CampaignEpisodes.Entry cinematic = protoss.createNextEntry();

        Assertions.assertNotNull(cinematic);
        Assertions.assertEquals(LAST_ORIGINAL_PROTOSS_CINEMATIC, cinematic.getCinematic());

        CampaignEpisodes.Entry end = cinematic.createNextEntry();

        Assertions.assertNotNull(end);
        Assertions.assertTrue(end.isTerminator());
        Assertions.assertTrue(end.isEnding(), "the original Protoss episode ends the original campaign");
        Assertions.assertNull(end.createNextEntry());

        CampaignEpisodes.Entry terran = CampaignEpisodes.findMissionEntry(true, LAST_EXPANSION_TERRAN_MISSION);

        Assertions.assertNotNull(terran);

        CampaignEpisodes.Entry terranEnd;

        if (terran.createNextEntry() == null) {
            terranEnd = null;
        } else {
            CampaignEpisodes.Entry nextEntry = terran.createNextEntry();

            Assertions.assertNotNull(nextEntry);

            terranEnd = nextEntry.createNextEntry();
        }

        Assertions.assertNotNull(terranEnd);
        Assertions.assertTrue(terranEnd.isTerminator());
        Assertions.assertFalse(terranEnd.isEnding(), "the Brood War Terran episode returns to the campaign screen");
        Assertions.assertNull(CampaignEpisodes.findMissionEntry(true, TERMINATING_MISSION), "the terminating entry is no mission");
    }

    @Test
    void find_typed_mission_should_count_missions_from_the_first_number_of_the_episode() {
        assertTypedMission("terran0", false, CharacterFile.Race.TERRAN, TUTORIAL_MISSION);
        assertTypedMission("terran", false, CharacterFile.Race.TERRAN, TUTORIAL_MISSION);
        assertTypedMission("TERRAN1", false, CharacterFile.Race.TERRAN, SECOND_TERRAN_MISSION);
        assertTypedMission("zerg1", false, CharacterFile.Race.ZERG, FIRST_ZERG_MISSION);
        assertTypedMission("protoss10", false, CharacterFile.Race.PROTOSS, TENTH_PROTOSS_MISSION);
        assertTypedMission("protoss +10", false, CharacterFile.Race.PROTOSS, TENTH_PROTOSS_MISSION);
        assertTypedMission("xprotoss1", true, CharacterFile.Race.PROTOSS, FIRST_EXPANSION_PROTOSS_MISSION);
        assertTypedMission("xzerg4", true, CharacterFile.Race.ZERG, EXPANSION_ZERG_FOURTH);
    }

    @Test
    void find_typed_mission_should_pick_the_variant_of_the_letter() {
        assertTypedMission("xzerg4a", true, CharacterFile.Race.ZERG, EXPANSION_ZERG_FOURTH);
        assertTypedMission("xzerg4B", true, CharacterFile.Race.ZERG, EXPANSION_ZERG_BRANCH);
        assertTypedMission("xzerg4f", true, CharacterFile.Race.ZERG, LAST_EXPANSION_ZERG_VARIANT);
        assertTypedMission("xterran5b", true, CharacterFile.Race.TERRAN, EXPANSION_TERRAN_VARIANT);

        Assertions.assertNull(CampaignEpisodes.findTypedMission("xzerg4g"), "the entry after the last variant is no variant");
        Assertions.assertNull(CampaignEpisodes.findTypedMission("protoss10b"), "the tenth Protoss mission has no variant");
        Assertions.assertNull(CampaignEpisodes.findTypedMission("protoss10 "), "a space after the number is read as a variant letter");
    }

    @Test
    void find_typed_mission_should_choose_no_secret_mission_and_no_number_outside_the_episode() {
        Assertions.assertNull(CampaignEpisodes.findTypedMission("xzerg9b"), "the secret mission");
        Assertions.assertNull(CampaignEpisodes.findTypedMission("zerg0"), "below the first number");
        Assertions.assertNull(CampaignEpisodes.findTypedMission("protoss-1"));
        Assertions.assertNull(CampaignEpisodes.findTypedMission("protoss11"), "past the last mission");
        Assertions.assertNull(CampaignEpisodes.findTypedMission("terran99999999999"));
        Assertions.assertNull(CampaignEpisodes.findTypedMission("hello"));
        Assertions.assertNull(CampaignEpisodes.findTypedMission(""));
    }

    @RequiresInstallation
    @Test
    void find_scenario_should_find_named_mission_case_insensitively() throws IOException {
        try (CascStorage storage = CascStorage.open(ExternalInput.INSTALLATION.getPath(), TestWorkUtils.getCompute())) {
            ScrResourceProvider resources = ScrResourceProvider.borrow(storage);
            CampaignMissions missions = CampaignMissions.load(resources);
            CampaignEpisodes.Entry branch = CampaignEpisodes.findScenario("zerg04b.scx", missions);

            Assertions.assertNotNull(branch);
            Assertions.assertEquals(EXPANSION_ZERG_BRANCH, branch.getMission());
            Assertions.assertEquals(CharacterFile.Race.ZERG, branch.getProgressRace());

            CampaignEpisodes.Entry upper = CampaignEpisodes.findScenario("ZERG05.SCX", missions);

            Assertions.assertNotNull(upper);
            Assertions.assertEquals(EXPANSION_ZERG_FIFTH, upper.getMission(), "the name compares case-insensitively");
            Assertions.assertNull(CampaignEpisodes.findScenario("zerg04b.scm", missions), ".SCM searches the original episodes only");
            Assertions.assertNull(CampaignEpisodes.findScenario("zerg04b", missions), "a name without an extension keeps the cursor");
            Assertions.assertEquals(ORIGINAL_ZERG_FOURTH, missions.findFileName("zerg04", 0), "the original campaign's zerg04 comes first");
            Assertions.assertEquals(EXPANSION_ZERG_FOURTH, missions.findFileName("zerg04", AFTER_ORIGINAL_ZERG_FOURTH),
                                    "the stem is a prefix of the file name");
        }
    }
}
