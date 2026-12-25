package net.longhaul.camp;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.storage.loot.LootTable;

/** Where raiders wait: a smoking fire, a banner, and the stash that everything they take ends up in. */
public final class RaiderPiece extends CampPiece {
    /** They live as rough everywhere. */
    private static final Land.Look LOOK = new Land.Look("canvas", "dark_oak", List.of("lean_to"),
            List.of(Identifier.withDefaultNamespace("coarse_dirt"), Identifier.withDefaultNamespace("gravel"), Identifier.withDefaultNamespace("coarse_dirt")),
            Identifier.withDefaultNamespace("dirt"), List.of(), List.of());

    private final long turnSeed;

    RaiderPiece(BlockPos centre, long seed) {
        super(RaiderStructure.PIECE, centre, seed, Land.DEFAULT);
        turnSeed = seed;
    }

    RaiderPiece(CompoundTag tag) {
        super(RaiderStructure.PIECE, tag);
        turnSeed = tag.getLongOr("Seed", 0);
    }

    /** @param anywhere also where people have been living */
    public static RaiderPiece build(ServerLevel level, BlockPos centre, boolean anywhere) {
        RaiderPiece piece = new RaiderPiece(centre, Names.seed(level.getSeed(), centre.getX(), centre.getZ()));
        return piece.build(level, anywhere ? Long.MAX_VALUE : FRESH_TICKS) ? piece : null;
    }

    @Override
    List<CampLayout.Prop> props(Land.Look look) {
        return CampLayout.raiders(LOOK, turnSeed);
    }

    @Override
    Land.Look look() {
        return LOOK;
    }

    @Override
    ResourceKey<LootTable> stores() {
        return null;
    }

    private BlockPos at(BlockPos drawn) {
        Rotation turn = CampLayout.turn(turnSeed);
        return centre().offset(drawn.rotate(turn));
    }

    /** Where the chest stands. */
    public BlockPos stash() {
        return at(CampLayout.STASH);
    }

    public BlockPos banner() {
        return at(CampLayout.BANNER);
    }
}
