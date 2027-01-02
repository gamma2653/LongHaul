package net.longhaul.road;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import net.minecraft.core.BlockPos;

/**
 * A delivery someone has taken on.
 *
 * @param run      tells its parcels from those of earlier attempts
 * @param from     outpost it came from
 * @param to       outpost it goes to
 * @param toName   translation key of the destination
 * @param reason   translation key of why it matters
 * @param pay      emeralds, for orders
 * @param deadline game time it is due, or -1
 */
public record Haul(int run, int from, int to, String toName, BlockPos toPos, List<Cargo> cargo, String reason, int pay, long deadline, Route route) {
    public static final Codec<Haul> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("run").forGetter(Haul::run),
            Codec.INT.fieldOf("from").forGetter(Haul::from),
            Codec.INT.fieldOf("to").forGetter(Haul::to),
            Codec.STRING.fieldOf("to_name").forGetter(Haul::toName),
            BlockPos.CODEC.fieldOf("to_pos").forGetter(Haul::toPos),
            Cargo.CODEC.listOf().fieldOf("cargo").forGetter(Haul::cargo),
            Codec.STRING.fieldOf("reason").forGetter(Haul::reason),
            Codec.INT.fieldOf("pay").forGetter(Haul::pay),
            Codec.LONG.fieldOf("deadline").forGetter(Haul::deadline),
            Route.CODEC.fieldOf("route").forGetter(Haul::route)
    ).apply(i, Haul::new));

    /** Whether it was due before now. */
    public boolean isLate(long now) {
        return deadline >= 0 && now > deadline;
    }

    /** Minutes and seconds until it is due, for one with a deadline. */
    public String timeLeft(long now) {
        long seconds = Math.max(0, deadline - now) / 20;
        return "%d:%02d".formatted(seconds / 60, seconds % 60);
    }

    public Haul withRun(int newRun) {
        return new Haul(newRun, from, to, toName, toPos, cargo, reason, pay, deadline, route);
    }

    /** The same delivery, to somebody who has moved. */
    public Haul withDestination(BlockPos newPos) {
        return new Haul(run, from, to, toName, newPos, cargo, reason, pay, deadline, route);
    }

    public Haul withRoute(Route newRoute) {
        return new Haul(run, from, to, toName, toPos, cargo, reason, pay, deadline, newRoute);
    }
}
