package net.longhaul.camp;

import java.util.List;
import net.longhaul.LongHaul;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.storage.loot.LootTable;

/** A whole camp, as it is before anybody has brought it anything. */
public class CampPiece extends StructurePiece {
    public static final ResourceKey<LootTable> STORES = ResourceKey.create(Registries.LOOT_TABLE, LongHaul.id("chests/camp"));
    /** How far down the ground is made up where it falls away. */
    private static final int FOOTING = 6;
    /** Nothing grows this close to the fire. */
    private static final int WORN = 5;
    /** Nobody has done much to land that players have been near for less than this. */
    static final int FRESH_TICKS = 1200;
    private static final int TALLEST_TREE = 32;

    private final BlockPos centre;
    private final long seed;
    private final String land;

    CampPiece(BlockPos centre, long seed, String land) {
        this(CampStructure.PIECE, centre, seed, land);
    }

    CampPiece(StructurePieceType type, BlockPos centre, long seed, String land) {
        super(type, 0, new BoundingBox(centre.getX() - CampLayout.RADIUS, centre.getY(), centre.getZ() - CampLayout.RADIUS,
                centre.getX() + CampLayout.RADIUS, centre.getY() + CampLayout.HEIGHT, centre.getZ() + CampLayout.RADIUS));
        this.centre = centre;
        this.seed = seed;
        this.land = land;
    }

    CampPiece(CompoundTag tag) {
        this(CampStructure.PIECE, tag);
    }

    CampPiece(StructurePieceType type, CompoundTag tag) {
        super(type, tag);
        this.centre = tag.read("Centre", BlockPos.CODEC).orElseGet(() -> boundingBox.getCenter().atY(boundingBox.minY()));
        this.seed = tag.getLongOr("Seed", 0);
        this.land = tag.getStringOr("Land", Land.DEFAULT);
    }

    /** Makes a camp on land that is generated already but that nobody has lived on. Null if somebody has. */
    public static CampPiece build(ServerLevel level, BlockPos centre, String land) {
        CampPiece piece = new CampPiece(centre, Names.seed(level.getSeed(), centre.getX(), centre.getZ()), land);
        return piece.build(level, FRESH_TICKS) ? piece : null;
    }

    Land.Look look() {
        return Lands.byId(land).look();
    }

    /** What stands in it. */
    List<CampLayout.Prop> props(Land.Look look) {
        return CampLayout.of(look, seed);
    }

    /** What is in its chests, or null for nothing. */
    ResourceKey<LootTable> stores() {
        return STORES;
    }

    /** Puts it on land that is there already. False if players have been near for longer than this, or have built there. */
    final boolean build(ServerLevel level, long longest) {
        BoundingBox box = getBoundingBox();
        List<ChunkPos> chunks = ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).toList();
        for (ChunkPos pos : chunks) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
            if (chunk == null || chunk.getInhabitedTime() > longest
                    || chunk.getBlockEntities().keySet().stream().anyMatch(at -> longest == FRESH_TICKS || box.isInside(at))) {
                return false;
            }
        }
        fell(level);
        for (ChunkPos pos : chunks) {
            BoundingBox part = new BoundingBox(pos.getMinBlockX(), level.getMinY(), pos.getMinBlockZ(), pos.getMaxBlockX(), level.getMaxY(), pos.getMaxBlockZ());
            postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(), part, pos, centre);
        }
        return true;
    }

    /** Takes down the trees. In new land they grow after the camp is there. */
    private void fell(ServerLevel level) {
        for (BlockPos pos : BlockPos.betweenClosed(boundingBox.minX(), boundingBox.minY(), boundingBox.minZ(),
                boundingBox.maxX(), boundingBox.minY() + TALLEST_TREE, boundingBox.maxZ())) {
            BlockState state = level.getBlockState(pos);
            if (state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.store("Centre", BlockPos.CODEC, centre);
        tag.putLong("Seed", seed);
        tag.putString("Land", land);
    }

    public BlockPos centre() {
        return centre;
    }

    public String land() {
        return land;
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator, RandomSource random,
                            BoundingBox chunk, ChunkPos chunkPos, BlockPos reference) {
        Land.Look look = look();
        BlockState fill = CampLayout.block(look.fill(), Blocks.DIRT).defaultBlockState();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = Math.max(chunk.minX(), boundingBox.minX()); x <= Math.min(chunk.maxX(), boundingBox.maxX()); x++) {
            for (int z = Math.max(chunk.minZ(), boundingBox.minZ()); z <= Math.min(chunk.maxZ(), boundingBox.maxZ()); z++) {
                int dx = x - centre.getX();
                int dz = z - centre.getZ();
                if (CampLayout.covers(dx, dz)) {
                    level(level, look, fill, pos, x, z, Math.hypot(dx, dz));
                }
            }
        }

        Rotation turn = CampLayout.turn(seed);
        ResourceKey<LootTable> stores = stores();
        for (CampLayout.Prop prop : props(look)) {
            for (CampLayout.Part part : prop.stage() == 0 ? prop.parts() : List.<CampLayout.Part>of()) {
                BlockPos at = centre.offset(part.at().rotate(turn));
                if (chunk.isInside(at)) {
                    level.setBlock(at, part.state().rotate(turn), Block.UPDATE_CLIENTS);
                    if (stores != null) {
                        RandomizableContainer.setBlockEntityLootTable(level, random, at, stores);
                    }
                }
            }
        }
    }

    /** Makes one column of ground level with the rest. */
    private void level(WorldGenLevel level, Land.Look look, BlockState fill, BlockPos.MutableBlockPos pos, int x, int z, double distance) {
        int floor = centre.getY() - 1;
        for (int y = floor + 1; y <= floor + CampLayout.HEIGHT; y++) {
            if (!level.getBlockState(pos.set(x, y, z)).isAir()) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        BlockState top = level.getBlockState(pos.set(x, floor, z));
        for (int y = floor; y > floor - FOOTING; y--) {
            BlockState there = level.getBlockState(pos.set(x, y, z));
            if (!there.isAir() && there.getFluidState().isEmpty()) {
                break;
            }
            level.setBlock(pos, fill, Block.UPDATE_CLIENTS);
        }
        // Cutting into a hill leaves bare dirt, which nothing would grow back over here.
        boolean bare = top.is(Blocks.DIRT) || top.isAir() || !top.getFluidState().isEmpty();
        double edge = WORN + (Names.seed(seed, x, z) & 7) / 4.0;
        if (distance < edge) {
            int pick = (int) Math.floorMod(Names.seed(seed, z, x), (long) look.paths().size());
            level.setBlock(pos.set(x, floor, z), CampLayout.block(look.paths().get(pick), Blocks.DIRT_PATH).defaultBlockState(), Block.UPDATE_CLIENTS);
        } else if (bare && fill.is(Blocks.DIRT)) {
            level.setBlock(pos.set(x, floor, z), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }
}
