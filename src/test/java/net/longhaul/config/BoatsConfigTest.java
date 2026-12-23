package net.longhaul.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BoatsConfigTest {
    @TempDir
    Path dir;

    private LongHaulConfig load(String json) throws IOException {
        return LongHaulConfig.load(Files.writeString(dir.resolve("c.json"), json));
    }

    @Test
    void aFileFromBeforeBoatsKeepsWorking() throws IOException {
        LongHaulConfig config = load("{\"road\": false, \"map_radius_chunks\": 4}");
        assertEquals(4, config.mapRadius());
        assertEquals(BoatsConfig.DEFAULT, config.boats());
    }

    @Test
    void someSettingsLeaveTheRest() throws IOException {
        BoatsConfig boats = load("{\"boats\": {\"light_ratio\": 0.25, \"far_shore\": 96, \"route\": {\"portage_cost\": 5}}}").boats();
        assertEquals(0.25F, boats.hull().lightRatio());
        assertEquals(96, boats.sea().farShore());
        assertEquals(5F, boats.crossing().portageCost());
        assertEquals(BoatsConfig.Hull.DEFAULT.ratedSpeed(), boats.hull().ratedSpeed());
        assertEquals(BoatsConfig.Crossing.DEFAULT.calmCost(), boats.crossing().calmCost());
    }

    @Test
    void everySettingIsWrittenOut() throws IOException {
        Path file = dir.resolve("new.json");
        LongHaulConfig.load(file);
        var boats = JsonParser.parseString(Files.readString(file)).getAsJsonObject().getAsJsonObject("boats");
        assertEquals(19, boats.size());
        assertEquals(6, boats.getAsJsonObject("route").size());
        assertTrue(boats.has("spray_roughness") && boats.has("flotsam_minutes"));
    }
}
