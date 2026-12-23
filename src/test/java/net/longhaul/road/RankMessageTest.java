package net.longhaul.road;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

class RankMessageTest {
    private static TranslatableContents contents(Component component) {
        return (TranslatableContents) component.getContents();
    }

    @Test
    void namesWhatWasLearned() {
        Component message = Deliveries.rankMessage(1, List.of(Component.literal("Road Paver"), Component.literal("Rope Ladder")));
        assertEquals("message.longhaul.rank", contents(message).getKey());
        assertEquals("\n", message.getSiblings().getFirst().getString());
        TranslatableContents learned = contents(message.getSiblings().getLast());
        assertEquals("message.longhaul.rank_learned", learned.getKey());
        assertEquals("Road Paver, Rope Ladder", ((Component) learned.getArgs()[0]).getString());
    }

    @Test
    void staysShortWithNothingToTeach() {
        assertTrue(Deliveries.learned(4).isEmpty());
        assertTrue(Deliveries.learned(9).isEmpty());
        assertTrue(Deliveries.rankMessage(4, List.of()).getSiblings().isEmpty());
    }

    @Test
    void theFirstThreeRanksTeachTheRoadTools() {
        assertEquals(List.of("road_paver", "rope_ladder"), Deliveries.learned(1));
        assertEquals(List.of("bridge_kit"), Deliveries.learned(2));
        assertEquals(List.of("zipline_anchor"), Deliveries.learned(3));
    }
}
