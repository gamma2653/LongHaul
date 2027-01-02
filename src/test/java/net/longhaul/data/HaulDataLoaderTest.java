package net.longhaul.data;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class HaulDataLoaderTest {
    private static <T> Optional<T> parse(String json, Codec<T> codec) {
        return HaulDataLoader.parse(Identifier.parse("test:file.json"), JsonParser.parseString(json), codec);
    }

    @Test
    void goodFilesAreRead() {
        assertEquals(Optional.of(List.of(new WeightTable.Rule("minecraft:stone", 1), new WeightTable.Rule("#minecraft:logs", 0.5F))),
                parse("[{\"match\": \"minecraft:stone\", \"weight\": 1}, {\"match\": \"#minecraft:logs\", \"weight\": 0.5}]", WeightTable.Rule.CODEC.listOf()));
    }

    @Test
    void aListWithABadEntryIsLeftOutWhole() {
        assertEquals(Optional.empty(),
                parse("[{\"match\": \"minecraft:stone\", \"weight\": 1}, {\"match\": \"minecraft:dirt\"}]", WeightTable.Rule.CODEC.listOf()));
    }

    @Test
    void impossibleNumbersAreNotUsed() {
        assertEquals(Optional.empty(), parse("{\"height\": 99, \"rating\": 280, \"stability\": 0.5}", FrameStats.CODEC));
        assertEquals(Optional.empty(), parse("{\"height\": 8, \"rating\": 280, \"stability\": 0.5, \"attachments\": 9}", FrameStats.CODEC));
    }
}
