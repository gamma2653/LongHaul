package net.longhaul.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RaidersConfigTest {
    @TempDir
    Path dir;

    private LongHaulConfig load(String json) throws IOException {
        return LongHaulConfig.load(Files.writeString(dir.resolve("c.json"), json));
    }

    @Test
    void aFileFromBeforeRaidersKeepsWorking() throws IOException {
        LongHaulConfig config = load("{\"road\": false, \"animals\": {}}");
        assertEquals(RaidersConfig.DEFAULT, config.raiders());
        assertEquals(AnimalsConfig.DEFAULT, config.animals());
    }

    @Test
    void theyCanBeTurnedOffAlone() throws IOException {
        RaidersConfig raiders = load("{\"raiders\": {\"enabled\": false}}").raiders();
        assertFalse(raiders.enabled());
        assertEquals(RaidersConfig.DEFAULT.chance(), raiders.chance());
    }

    @Test
    void everySettingIsWrittenOutAndReadBack() throws IOException {
        Path file = dir.resolve("new.json");
        LongHaulConfig.load(file);
        var raiders = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("raiders");
        assertEquals(RaidersConfig.class.getRecordComponents().length, raiders.size());
        assertEquals(RaidersConfig.DEFAULT, LongHaulConfig.load(file).raiders());
    }
}
