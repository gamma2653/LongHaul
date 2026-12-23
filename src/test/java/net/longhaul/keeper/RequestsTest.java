package net.longhaul.keeper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.longhaul.keeper.Request.Kind;
import net.longhaul.keeper.Request.Pay;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs.TagOrElementLocation;
import org.junit.jupiter.api.Test;

class RequestsTest {
    private static Request request(String id, Kind kind, boolean camp, int stage, String... lands) {
        return new Request(id, new TagOrElementLocation(Identifier.withDefaultNamespace(id), false), 1, kind, List.of(lands), stage,
                new Pay(camp, Optional.of(Identifier.withDefaultNamespace("stick")), 0, 0, 0));
    }

    private static final List<Request> ALL = List.of(
            request("a", Kind.MINE, true, 0), request("b", Kind.FARM, true, 0), request("c", Kind.HUNT, true, 1), request("d", Kind.MINE, true, 2),
            request("e", Kind.MINE, false, 0), request("f", Kind.FARM, false, 0), request("g", Kind.HUNT, false, 0),
            request("h", Kind.HUNT, false, 1), request("i", Kind.FARM, false, 0, "desert"));

    @Test
    void theSameKeeperAlwaysAsksTheSame() {
        List<Request> shuffled = new ArrayList<>(ALL);
        Collections.reverse(shuffled);
        Set<List<Request>> different = new HashSet<>();
        for (long seed = 0; seed < 50; seed++) {
            List<Request> asked = Requests.sequence(ALL, "taiga", seed, 6);
            assertEquals(asked, Requests.sequence(shuffled, "taiga", seed, 6), "whatever order the files come in");
            different.add(asked);
        }
        assertTrue(different.size() > 20, "keepers differ");
    }

    @Test
    void bothKindsOfPayComeUpEarly() {
        for (long seed = 0; seed < 200; seed++) {
            List<Request> asked = Requests.sequence(ALL, "taiga", seed, 6);
            assertEquals(6, asked.size());
            assertEquals(6, new HashSet<>(asked).size(), "nothing twice");
            assertEquals(0, asked.get(0).stage());
            assertEquals(0, asked.get(1).stage());
            assertNotEquals(asked.get(0).pay().camp(), asked.get(1).pay().camp());
            assertNotEquals(asked.get(0).kind(), asked.get(1).kind());
            assertEquals(3, asked.stream().filter(r -> r.pay().camp()).count());
            for (int i = 1; i < asked.size(); i++) {
                assertTrue(asked.get(i - 1).stage() <= asked.get(i).stage(), "what needs a grown camp comes later");
            }
        }
    }

    @Test
    void requestsStayInTheirLand() {
        Request sand = ALL.getLast();
        assertTrue(Requests.sequence(ALL, "desert", 1, 100).contains(sand));
        assertFalse(Requests.sequence(ALL, "taiga", 1, 100).contains(sand));
        assertEquals(ALL.size(), Requests.sequence(ALL, "desert", 1, 100).size(), "all there is, and no more");
        assertTrue(Requests.sequence(List.of(), "desert", 1, 6).isEmpty());
    }

    @Test
    void theShareOfKeepersCanBeSet() {
        assertFalse(Requests.asks(5, 0));
        assertTrue(Requests.asks(5, 1));
    }
}
