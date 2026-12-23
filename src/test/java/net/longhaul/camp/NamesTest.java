package net.longhaul.camp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Runs on the lands that ship with the mod. */
class NamesTest {
    private static final List<Land> LANDS = new ArrayList<>();

    @BeforeAll
    static void load() throws IOException {
        Path folder = Path.of("src/main/resources/data/longhaul/lands");
        Land base = read(folder.resolve("default.json"));
        try (var files = Files.list(folder)) {
            for (Path file : files.sorted().toList()) {
                LANDS.add(read(file).complete(file.getFileName().toString().replace(".json", ""), base));
            }
        }
    }

    private static Land read(Path file) throws IOException {
        JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
        return Land.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
    }

    @Test
    void everyLandCanNameEverything() {
        for (Land land : LANDS) {
            for (String kind : List.of("region", "camp", "village", "person")) {
                Set<String> names = new HashSet<>();
                for (int i = 0; i < 300; i++) {
                    String name = Names.make(land, kind, Names.seed(42, i, -i));
                    assertTrue(name.length() >= 2 && name.length() <= 32 && !name.contains("{") && !name.contains("  ") && name.equals(name.trim()) && Character.isLetter(name.charAt(0)),
                            land.id() + " " + kind + ": '" + name + "'");
                    names.add(name);
                }
                assertTrue(names.size() > 40, land.id() + " has only " + names.size() + " " + kind + " names");
            }
        }
    }

    @Test
    void theSamePlaceKeepsItsName() {
        long seed = Names.seed(7, 100, 200);
        assertEquals(Names.make(LANDS.getFirst(), "camp", seed), Names.make(LANDS.getFirst(), "camp", seed));
        assertFalse(seed == Names.seed(8, 100, 200) || seed == Names.seed(7, 200, 100));
    }

    @Test
    void regionsAreBigConnectedAndStable() {
        long seed = 1234;
        Set<Long> seen = new HashSet<>();
        for (int x = -5000; x <= 5000; x += 100) {
            for (int z = -5000; z <= 5000; z += 100) {
                Regions.Region region = Regions.at(seed, x, z);
                assertEquals(region, Regions.byKey(seed, region.key()));
                seen.add(region.key());
            }
        }
        double each = 10_000.0 * 10_000 / seen.size();
        assertTrue(each > 300 * 300 && each < 900 * 900, "about " + Math.sqrt(each) + " blocks across");
        for (long key : seen) {
            Regions.Region region = Regions.byKey(seed, key);
            assertEquals(region, Regions.at(seed, region.x(), region.z()));
        }
    }
}
