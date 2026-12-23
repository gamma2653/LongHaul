package net.longhaul.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.FrameStats;
import net.longhaul.data.Settings;
import net.longhaul.data.WeightTable;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class LoadCheckTest {
    private static final Identifier SACK = Identifier.parse("longhaul:sack");

    private static List<Cargo> cargo(int count, float weight) {
        return List.of(new Cargo("cargo", Identifier.parse("minecraft:stone"), weight, count, false));
    }

    @Test
    void elevenBalesDontFitInFiveSlots() {
        LoadCheck check = LoadCheck.of(cargo(11, 14), 12, 7, 100, 560);
        assertEquals(11, check.needed());
        assertEquals(5, check.free());
        assertFalse(check.fits());
        assertFalse(check.overloads());
    }

    @Test
    void anExactFitFits() {
        LoadCheck check = LoadCheck.of(cargo(5, 60), 8, 3, 80, 280);
        assertTrue(check.fits());
        assertEquals(300, check.load());
        assertEquals(380, check.total());
        assertTrue(check.overloads(), "too heavy is a warning, not a refusal");
        assertEquals(380 / 280F, check.ratio());
    }

    @Test
    void aStackTallerThanTheFrameLeavesNoRoom() {
        assertEquals(0, LoadCheck.of(cargo(1, 1), 4, 9, 0, 120).free());
    }

    @Test
    void whatThePackHasNoRoomForGoesOnAnimals() {
        LoadCheck check = LoadCheck.of(cargo(5, 60), 8, 5, 80, 280, 4);
        assertTrue(check.fits());
        assertEquals(7, check.free());
        assertEquals(2, check.aside());
        assertEquals(180F, check.load(), 1e-3F, "three on the back");
        assertEquals(260F, check.total(), 1e-3F);
        assertEquals(0, LoadCheck.of(cargo(3, 60), 8, 5, 80, 280, 4).aside(), "the pack comes first");
        assertEquals(4, LoadCheck.of(cargo(9, 60), 8, 5, 80, 280, 4).aside());
        assertFalse(LoadCheck.of(cargo(9, 60), 8, 5, 80, 280, 4).fits());
    }

    @Test
    void aFrameAmongTheGiftsIsFound() {
        FrameStats sack = new FrameStats(4, 120, 0.2F, 0);
        Settings settings = new Settings(LongHaulConfig.DEFAULT, new WeightTable(WeightTable.FALLBACK, List.of()), Map.of(SACK, sack), List.of(), List.of(), List.of());
        Stop.Reward bread = new Stop.Reward(Identifier.parse("minecraft:bread"), 4);
        assertEquals(Optional.of(sack), LoadCheck.giftFrame(settings, List.of(bread, new Stop.Reward(SACK, 1))));
        assertEquals(Optional.empty(), LoadCheck.giftFrame(settings, List.of(bread)));
    }
}
