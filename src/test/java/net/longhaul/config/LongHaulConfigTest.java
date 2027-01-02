package net.longhaul.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LongHaulConfigTest {
    @TempDir
    Path dir;

    @Test
    void writesDefaultsThatReadBackTheSame() throws IOException {
        Path file = dir.resolve("config/longhaul.json");
        assertEquals(LongHaulConfig.DEFAULT, LongHaulConfig.load(file));
        assertTrue(Files.readString(file).contains("\"topple\""), "every setting should be spelled out");
        assertEquals(LongHaulConfig.DEFAULT, LongHaulConfig.load(file));
    }

    @Test
    void partialFileKeepsOtherDefaults() throws IOException {
        Path file = Files.writeString(dir.resolve("a.json"), "{\"block_main_inventory\": false, \"balance\": {\"lean\": 0.5}}");
        LongHaulConfig config = LongHaulConfig.load(file);
        assertFalse(config.blockMainInventory());
        assertEquals(0.5F, config.balance().lean());
        assertEquals(LongHaulConfig.DEFAULT.balance().topple(), config.balance().topple());
    }

    @Test
    void campsFromBeforeTheStewPotKeepTheirSettings() throws IOException {
        Path file = Files.writeString(dir.resolve("c.json"), "{\"camps\": {\"safe_radius\": 10, \"growth\": [2, 4]}}");
        LongHaulConfig.Camps camps = LongHaulConfig.load(file).camps();
        assertEquals(new LongHaulConfig.Camps(10, List.of(2, 4), 6, 0.6F, 1), camps);
        assertTrue(Files.readString(writeDefaults()).contains("\"stew_per_day\""), "the stew is spelled out");
    }

    private Path writeDefaults() {
        Path file = dir.resolve("d.json");
        LongHaulConfig.load(file);
        return file;
    }

    @Test
    void filesFromBeforeTheCampKitKeepWorking() throws IOException {
        assertEquals(CampKitRules.DEFAULT, LongHaulConfig.load(Files.writeString(dir.resolve("old.json"), "{\"road\": false}")).campKit());
        Path partial = Files.writeString(dir.resolve("kit.json"), "{\"camp_kit\": {\"clearance\": 7}}");
        assertEquals(new CampKitRules(7, CampKitRules.DEFAULT.otherDimensions()), LongHaulConfig.load(partial).campKit());
    }

    @Test
    void brokenFileIsLeftAloneAndDefaultsAreUsed() throws IOException {
        Path file = Files.writeString(dir.resolve("b.json"), "{oops");
        assertEquals(LongHaulConfig.DEFAULT, LongHaulConfig.load(file));
        assertEquals("{oops", Files.readString(file));
    }

    @Test
    void oneBadSettingLeavesTheOthersAlone() throws IOException {
        String json = "{\"block_main_inventory\": false, \"stumble\": {\"min_slots\": 99, \"grace_ticks\": 5}, \"road\": \"maybe\", \"balance\": {\"lean\": 0.5}}";
        Path file = Files.writeString(dir.resolve("typo.json"), json);
        LongHaulConfig config = LongHaulConfig.load(file);
        assertFalse(config.blockMainInventory());
        assertEquals(0.5F, config.balance().lean());
        assertEquals(LongHaulConfig.Stumble.DEFAULT, config.stumble(), "a section with a mistake gets its defaults");
        assertEquals(LongHaulConfig.DEFAULT.road(), config.road());
        assertEquals(json, Files.readString(file), "the file is left for its author to mend");
    }

    @Test
    void ranksRiseWhateverOrderTheyAreWrittenIn() throws IOException {
        Path file = Files.writeString(dir.resolve("ranks.json"), "{\"ranks\": [{\"deliveries\": 12, \"rating\": 0.6}, {\"deliveries\": 3, \"rating\": 0.15}]}");
        assertEquals(List.of(new LongHaulConfig.Rank(3, 0.15F, 0), new LongHaulConfig.Rank(12, 0.6F, 0)), LongHaulConfig.load(file).ranks());
    }

    @Test
    void landTiersRiseWhateverOrderTheyAreWrittenIn() throws IOException {
        String json = "{\"territory\": {\"tiers\": [{\"standing\": 50, \"blocks\": -1}, {\"standing\": 0, \"blocks\": 10}, {\"standing\": 20, \"blocks\": 100}]}}";
        LongHaulConfig.Territory land = LongHaulConfig.load(Files.writeString(dir.resolve("land.json"), json)).territory();
        assertEquals(10, land.blocks(0));
        assertEquals(100, land.blocks(20));
        assertEquals(-1, land.blocks(50));
        assertEquals(1, land.tier(49));
        assertEquals(50, land.tiers().get(2).standing());
    }

    @Test
    void tiersFollowTheDesignTable() {
        LongHaulConfig c = LongHaulConfig.DEFAULT;
        assertEquals(LongHaulConfig.LoadTier.NONE, c.tierFor(0.5F));
        assertEquals(-0.10F, c.tierFor(0.6F).speed());
        assertTrue(c.tierFor(0.6F).sprint());
        assertFalse(c.tierFor(0.6F).sprintUphill());
        assertFalse(c.tierFor(0.9F).sprint());
        assertTrue(c.tierFor(1F).climb());
        assertFalse(c.tierFor(1.01F).climb());
        assertEquals(-1, c.tierFor(5).jump());
    }
}
