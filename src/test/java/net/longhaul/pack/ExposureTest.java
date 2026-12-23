package net.longhaul.pack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.UUID;
import net.longhaul.road.Parcel;
import org.junit.jupiter.api.Test;

class ExposureTest {
    private static Parcel parcel(boolean fragile, int condition) {
        return new Parcel(new UUID(1, 2), 1, 5, fragile, condition);
    }

    @Test
    void fragileParcelsLoseExactlyTheAmount() {
        assertEquals(parcel(true, 93), Exposure.soak(parcel(true, 100), 7));
        assertEquals(parcel(true, 0), Exposure.soak(parcel(true, 3), 7));
    }

    @Test
    void othersAreLeftAlone() {
        Parcel sturdy = parcel(false, 100);
        assertSame(sturdy, Exposure.soak(sturdy, 7));
        Parcel fragile = parcel(true, 100);
        assertSame(fragile, Exposure.soak(fragile, 0));
        assertSame(fragile, Exposure.soak(fragile, -4));
    }
}
