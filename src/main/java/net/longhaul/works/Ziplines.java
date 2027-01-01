package net.longhaul.works;

import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.longhaul.LongHaul;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Ropes between anchors, and the people riding them. Ropes and seats are vanilla display entities. If one turns up
 * that nothing here knows about, it is removed.
 */
public final class Ziplines {
    /** @param high the end to start from */
    public record Line(BlockPos high, BlockPos low, UUID builder, UUID rope) {
        static final Codec<Line> CODEC = RecordCodecBuilder.create(i -> i.group(
                BlockPos.CODEC.fieldOf("high").forGetter(Line::high),
                BlockPos.CODEC.fieldOf("low").forGetter(Line::low),
                UUIDUtil.CODEC.fieldOf("builder").forGetter(Line::builder),
                UUIDUtil.CODEC.fieldOf("rope").forGetter(Line::rope)
        ).apply(i, Line::new));

        double length() {
            return end(high).distanceTo(end(low));
        }
    }

    private static final class Ride {
        final Line line;
        final Entity seat;
        double travelled;
        double speed = 0.2;

        Ride(Line line, Entity seat) {
            this.line = line;
            this.seat = seat;
        }
    }

    public static final int LONGEST = 96;
    public static final int SHORTEST = 6;
    private static final double TOP_SPEED = 0.9;
    /** How far below the rope a rider hangs. */
    private static final double HANG = 2.1;

    /** Marks our display entities. */
    private static final AttachmentType<Boolean> PART = AttachmentRegistry.create(LongHaul.id("zipline"), b -> b.persistent(Codec.BOOL));
    private static final Map<UUID, BlockPos> TYING = new HashMap<>();
    private static final Map<UUID, Ride> RIDES = new HashMap<>();

    private Ziplines() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(Ziplines::tick);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            RIDES.forEach((id, ride) -> {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                if (player != null) {
                    setDown(player, ride);
                }
                ride.seat.discard();
            });
            RIDES.clear();
            TYING.clear();
        });
        ServerPlayerEvents.LEAVE.register(player -> {
            Ride ride = RIDES.remove(player.getUUID());
            if (ride != null) {
                setDown(player, ride);
                ride.seat.discard();
            }
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.hasAttached(PART) && RIDES.values().stream().noneMatch(r -> r.seat == entity)
                    && BuiltBlocks.get(level.getServer()).ziplines.stream().noneMatch(l -> l.rope.equals(entity.getUUID()))) {
                entity.discard();
            }
        });
    }

    private static Vec3 end(BlockPos anchor) {
        return Vec3.atCenterOf(anchor).add(0, 0.3, 0);
    }

    private static void tell(ServerPlayer player, String message, Object... args) {
        if (player.connection != null) {
            player.sendOverlayMessage(Component.translatable(message, args));
        }
    }

    /** First call remembers an anchor, the second runs a rope to it. Returns whether a rope was run. */
    public static boolean tie(ServerPlayer player, BlockPos pos, ItemStack lead) {
        ServerLevel level = player.level();
        if (level.dimension() != Level.OVERWORLD) {
            tell(player, "message.longhaul.zipline_overworld");
            return false;
        }
        BlockPos first = TYING.remove(player.getUUID());
        if (first == null || first.equals(pos) || !level.getBlockState(first).is(ModBlocks.ZIPLINE_ANCHOR)) {
            TYING.put(player.getUUID(), pos.immutable());
            tell(player, "message.longhaul.zipline_first");
            return false;
        }
        BlockPos high = first.getY() >= pos.getY() ? first : pos.immutable();
        BlockPos low = high == first ? pos.immutable() : first;
        double length = end(high).distanceTo(end(low));
        if (length < SHORTEST || length > LONGEST) {
            tell(player, "message.longhaul.zipline_length", SHORTEST, LONGEST);
            return false;
        }
        // Too flat to slide, or something in the way of rope or rider.
        if (high.getY() - low.getY() < length / 16) {
            tell(player, "message.longhaul.zipline_flat");
            return false;
        }
        for (double d = 1.5; d < length - 1.5; d += 0.5) {
            BlockPos on = BlockPos.containing(end(high).lerp(end(low), d / length));
            if (blocked(level, on) || d > 3 && d < length - 3 && blocked(level, on.below())) {
                tell(player, "message.longhaul.zipline_blocked");
                return false;
            }
        }

        BuiltBlocks built = BuiltBlocks.get(level.getServer());
        Entity rope = rope(level, end(high), end(low));
        built.builder(player);
        built.ziplines.add(new Line(high, low, player.getUUID(), rope.getUUID()));
        built.setDirty();
        level.addFreshEntity(rope);
        lead.consume(1, player);
        level.playSound(null, pos, SoundEvents.LEAD_TIED, SoundSource.BLOCKS, 1, 1);
        tell(player, "message.longhaul.zipline_done");
        return true;
    }

    private static boolean blocked(ServerLevel level, BlockPos pos) {
        return !level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static Entity rope(ServerLevel level, Vec3 from, Vec3 to) {
        Display.BlockDisplay rope = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
        Vec3 along = to.subtract(from);
        float thick = 0.07F;
        Quaternionf turn = new Quaternionf().rotationTo(new Vector3f(0, 0, 1), along.toVector3f().normalize());
        Vector3f centre = turn.transform(new Vector3f(-thick / 2, -thick / 2, 0));
        rope.setBlockState(Blocks.WOOL.brown().defaultBlockState());
        rope.setTransformation(new Transformation(centre, turn, new Vector3f(thick, thick, (float) along.length()), new Quaternionf()));
        rope.setViewRange(4);
        rope.setPos(from);
        rope.setAttached(PART, true);
        return rope;
    }

    /** Sets off from the higher end. */
    public static boolean ride(ServerPlayer player, BlockPos anchor) {
        ServerLevel level = player.level();
        if (level.dimension() != Level.OVERWORLD || player.isPassenger()) {
            return false;
        }
        BuiltBlocks built = BuiltBlocks.get(level.getServer());
        Line line = built.ziplines.stream().filter(l -> l.high.equals(anchor)).findFirst().orElse(null);
        if (line == null) {
            boolean bottom = built.ziplines.stream().anyMatch(l -> l.low.equals(anchor));
            tell(player, bottom ? "message.longhaul.zipline_bottom" : "message.longhaul.zipline_none");
            return false;
        }
        Display.BlockDisplay seat = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
        seat.setPosRotInterpolationDuration(2);
        seat.setPos(end(line.high).subtract(0, HANG, 0));
        seat.setAttached(PART, true);
        Ride ride = new Ride(line, seat);
        RIDES.put(player.getUUID(), ride);
        level.addFreshEntity(seat);
        player.startRiding(seat, true, false);
        level.playSound(null, anchor, SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1, 1.4F);
        return true;
    }

    /** Where a ride ends, a step from the lower anchor. */
    private static Vec3 foot(Line line) {
        Vec3 back = end(line.high).subtract(end(line.low)).horizontal().normalize();
        return Vec3.atBottomCenterOf(line.low).add(back);
    }

    /** Ends the ride of somebody who is about to be saved. The seat won't be there when they come back, and it's a long way down. */
    private static void setDown(ServerPlayer player, Ride ride) {
        if (player.getVehicle() == ride.seat) {
            player.stopRiding();
            player.setPos(foot(ride.line));
            player.resetFallDistance();
        }
    }

    private static void tick(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Ride>> all = RIDES.entrySet().iterator();
        while (all.hasNext()) {
            Map.Entry<UUID, Ride> entry = all.next();
            Ride ride = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            double length = ride.line.length();
            boolean riding = player != null && player.getVehicle() == ride.seat;
            if (riding && ride.travelled < length) {
                ride.speed = Math.min(TOP_SPEED, ride.speed + 0.03);
                ride.travelled = Math.min(length, ride.travelled + ride.speed);
                ride.seat.setPos(end(ride.line.high).lerp(end(ride.line.low), ride.travelled / length).subtract(0, HANG, 0));
                player.resetFallDistance();
                continue;
            }
            all.remove();
            if (riding) {
                player.stopRiding();
                Vec3 off = foot(ride.line);
                player.teleportTo(off.x, off.y, off.z);
                player.resetFallDistance();
            }
            ride.seat.discard();
        }
    }

    static BuiltBlocks.Builder builderOfRide(ServerPlayer player, BuiltBlocks built) {
        Ride ride = RIDES.get(player.getUUID());
        return ride == null ? null : built.byId(ride.line.builder);
    }

    /** Drops every rope tied to an anchor that is gone. */
    static void cut(ServerLevel level, BlockPos anchor) {
        if (level.dimension() != Level.OVERWORLD) {
            return;
        }
        BuiltBlocks built = BuiltBlocks.get(level.getServer());
        for (Line line : new ArrayList<>(built.ziplines)) {
            if (line.high.equals(anchor) || line.low.equals(anchor)) {
                built.ziplines.remove(line);
                built.setDirty();
                Entity rope = level.getEntity(line.rope);
                if (rope != null) {
                    rope.discard();
                }
                net.minecraft.world.level.block.Block.popResource(level, anchor, new ItemStack(net.minecraft.world.item.Items.LEAD));
            }
        }
    }
}
