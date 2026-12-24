package net.longhaul.camp;

import com.mojang.serialization.MapCodec;
import java.util.Arrays;
import java.util.Optional;
import net.longhaul.LongHaul;
import net.minecraft.core.BlockPos;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/** A camp, generated with the world. */
public final class CampStructure extends Structure {
    public static final MapCodec<CampStructure> CODEC = simpleCodec(CampStructure::new);
    public static final StructureType<CampStructure> TYPE =
            Registry.register(BuiltInRegistries.STRUCTURE_TYPE, LongHaul.id("camp"), () -> CODEC);
    public static final StructurePieceType PIECE =
            Registry.register(BuiltInRegistries.STRUCTURE_PIECE, LongHaul.id("camp"), (context, tag) -> new CampPiece(tag));

    /** Difference in height across the site that a camp chosen at random puts up with. */
    private static final int ROUGH = 9;

    public CampStructure(StructureSettings settings) {
        super(settings);
    }

    public static void init() {
        Registry.register(BuiltInRegistries.STRUCTURE_PLACEMENT, LongHaul.id("road"), RoadPlacement.CODEC);
        RaiderStructure.init();
    }

    /** The middle of the camp this chunk would have, or null if nobody would camp there. {@code strict} also refuses rough ground. */
    static BlockPos site(ChunkGenerator generator, LevelHeightAccessor heights, RandomState random, ChunkPos chunk, boolean strict) {
        int x = chunk.getMiddleBlockX();
        int z = chunk.getMiddleBlockZ();
        int[] ground = new int[9];
        for (int i = 0; i < 9; i++) {
            int dx = (i % 3 - 1) * 7;
            int dz = (i / 3 - 1) * 7;
            var column = generator.getBaseColumn(x + dx, z + dz, heights, random);
            ground[i] = column.topBlockY() + 1;
            boolean water = column.topBlockY() > column.findTopSolidBlockY();
            if (water && (strict || i == 4)) {
                return null;
            }
        }
        Arrays.sort(ground);
        return strict && ground[8] - ground[0] > ROUGH ? null : new BlockPos(x, ground[4], z);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        ChunkPos chunk = context.chunkPos();
        BlockPos centre = site(context.chunkGenerator(), context.heightAccessor(), context.randomState(), chunk, !RoadPlacement.isPlanned(chunk));
        if (centre == null) {
            return Optional.empty();
        }
        return Optional.of(new GenerationStub(centre, builder -> {
            var biome = context.noiseBiomeResolver().getNoiseBiome(QuartPos.fromBlock(centre.getX()), QuartPos.fromBlock(centre.getY()), QuartPos.fromBlock(centre.getZ()));
            builder.addPiece(new CampPiece(centre, Names.seed(context.seed(), centre.getX(), centre.getZ()), Lands.of(biome).id()));
        }));
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }
}
