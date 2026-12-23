package net.longhaul.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

class AttachmentStatsTest {
    private static <T> T read(Codec<T> codec, String json) {
        return codec.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Test
    void everythingIsOptional() {
        assertEquals(AttachmentStats.NONE, read(AttachmentStats.CODEC, "{}"));
        AttachmentStats pouch = read(AttachmentStats.CODEC, "{\"extra_height\": 3}");
        assertEquals(3, pouch.extraHeight());
        assertEquals(0, pouch.light());
        assertTrue(pouch.boost().isEmpty());
        AttachmentStats vent = read(AttachmentStats.CODEC, "{\"boost\": {\"cooldown\": 5}}");
        assertEquals(5, vent.boost().orElseThrow().cooldown());
        assertTrue(vent.boost().orElseThrow().strength() > 0);
    }

    @Test
    void framesFromBeforeAttachmentsTakeOne() {
        FrameStats old = read(FrameStats.CODEC, "{\"height\": 8, \"rating\": 280, \"stability\": 0.5}");
        assertEquals(new FrameStats(8, 280, 0.5F, 0), old);
        assertEquals(1, old.attachments());
        assertEquals(2, read(FrameStats.CODEC, "{\"height\": 8, \"rating\": 280, \"stability\": 0.5, \"attachments\": 2}").attachments());
    }

    @Test
    void twoAttachmentsAddUp() {
        AttachmentStats both = read(AttachmentStats.CODEC, "{\"weight\": 2, \"extra_height\": 3, \"fall_damage\": -0.7}")
                .and(read(AttachmentStats.CODEC, "{\"weight\": 1, \"covers\": true, \"light\": 9, \"fall_damage\": -0.7, \"smelt_ticks\": 200}"));
        assertEquals(3, both.weight());
        assertEquals(3, both.extraHeight());
        assertEquals(9, both.light());
        assertTrue(both.covers());
        assertEquals(-1, both.fallDamage(), "no healing falls");
        assertEquals(200, both.smeltTicks());
    }

    @Test
    void heavyLoadsAreHarderToPush() {
        assertEquals(1, AttachmentStats.Boost.underLoad(0));
        assertEquals(2 / 3F, AttachmentStats.Boost.underLoad(1), 1e-6);
        assertTrue(AttachmentStats.Boost.underLoad(2) < AttachmentStats.Boost.underLoad(1));
    }
}
