package net.longhaul.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.longhaul.LongHaul;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Carries an invisible light block along at the player's head. It only goes where there is air, and only a light this
 * put there is ever taken away. Where it is gets saved with the player, so one left by a crash is found again.
 */
public final class PackLantern {
    private record Spot(ResourceKey<Level> level, BlockPos pos, int light) {
        static final Codec<Spot> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceKey.codec(Registries.DIMENSION).fieldOf("level").forGetter(Spot::level),
                BlockPos.CODEC.fieldOf("pos").forGetter(Spot::pos),
                Codec.intRange(0, 15).fieldOf("light").forGetter(Spot::light)
        ).apply(i, Spot::new));

        boolean isAt(ServerLevel in, BlockPos where) {
            return level == in.dimension() && pos.equals(where);
        }

        boolean isThere(ServerLevel in) {
            BlockState state = in.getBlockState(pos);
            return state.is(Blocks.LIGHT) && state.getValue(LightBlock.LEVEL) == light;
        }
    }

    private static final AttachmentType<Spot> SPOT = AttachmentRegistry.create(LongHaul.id("lantern"), b -> b.persistent(Spot.CODEC));
    private static final int QUIETLY = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    private PackLantern() {
    }

    static void init() {
        // Loads the class, which registers the type.
    }

    /** @param light the level to carry, 0 to put it out */
    static void tick(ServerPlayer player, int light) {
        Spot old = player.getAttached(SPOT);
        Spot now = light > 0 ? choose(player, light, old) : null;
        if (now == old) {
            return;
        }
        // The new one first, so it doesn't flicker.
        if (now != null) {
            player.level().setBlock(now.pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, now.light), QUIETLY);
        }
        player.setAttached(SPOT, now);
        if (old != null && (now == null || !old.isAt(player.level(), now.pos))) {
            remove(player.level().getServer(), old);
        }
    }

    static void putOut(ServerPlayer player) {
        tick(player, 0);
    }

    private static Spot choose(ServerPlayer player, int light, Spot old) {
        ServerLevel level = player.level();
        BlockPos head = BlockPos.containing(player.getEyePosition());
        for (BlockPos pos : new BlockPos[] {head, head.above(), head.below()}) {
            if (old != null && old.isAt(level, pos) && old.isThere(level)) {
                return old.light == light ? old : new Spot(level.dimension(), pos, light);
            }
            if (level.getBlockState(pos).isAir()) {
                return new Spot(level.dimension(), pos, light);
            }
        }
        return null;
    }

    private static void remove(MinecraftServer server, Spot spot) {
        ServerLevel level = server.getLevel(spot.level);
        if (level != null && spot.isThere(level)) {
            // Water may have run into it.
            level.setBlock(spot.pos, level.getFluidState(spot.pos).createLegacyBlock(), QUIETLY);
        }
    }
}
