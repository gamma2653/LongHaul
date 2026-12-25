package net.longhaul.camp;

import java.util.ArrayList;
import java.util.List;
import net.longhaul.LongHaul;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** Finds the camps the world generator makes, before or after it has made them. */
public final class CampSites {
    private static final ResourceKey<StructureSet> SET = ResourceKey.create(Registries.STRUCTURE_SET, LongHaul.id("camps"));
    private static final ResourceKey<Structure> CAMP = ResourceKey.create(Registries.STRUCTURE, LongHaul.id("camp"));

    private CampSites() {
    }

    /** The camps' set if this world generates it. Superflat worlds and worlds without structures don't. */
    private static StructureSet set(ServerLevel level) {
        if (!level.structureManager().shouldGenerateStructures()) {
            return null;
        }
        return level.getChunkSource().getGeneratorState().possibleStructureSets().stream().filter(s -> s.is(SET)).findFirst().map(Holder::value).orElse(null);
    }

    /** Whether camps can be part of new land in this world. */
    public static boolean areGenerated(ServerLevel level) {
        return set(level) != null;
    }

    private static List<ChunkPos> chunks(ServerLevel level, StructureSet set, BlockPos from, int radius) {
        List<ChunkPos> out = new ArrayList<>();
        if (set == null || !(set.placement() instanceof RandomSpreadStructurePlacement placement)) {
            return out;
        }
        int step = placement.spacing();
        var state = level.getChunkSource().getGeneratorState();
        int minX = Math.floorDiv(from.getX() - radius >> 4, step);
        int maxX = Math.floorDiv(from.getX() + radius >> 4, step);
        int minZ = Math.floorDiv(from.getZ() - radius >> 4, step);
        int maxZ = Math.floorDiv(from.getZ() + radius >> 4, step);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                ChunkPos chunk = placement.getPotentialStructureChunk(level.getSeed(), x * step, z * step);
                if (Math.hypot(chunk.getMiddleBlockX() - from.getX(), chunk.getMiddleBlockZ() - from.getZ()) <= radius
                        && placement.isStructureChunk(state, chunk.x(), chunk.z())) {
                    out.add(chunk);
                }
            }
        }
        return out;
    }

    /** Where the generator puts camps around a place, worked out from the seed. Safe to call in the background. */
    public static List<BlockPos> around(ServerLevel level, BlockPos from, int radius) {
        StructureSet set = set(level);
        List<ChunkPos> chunks = chunks(level, set, from, radius);
        if (chunks.isEmpty()) {
            return List.of();
        }
        Structure structure = set.structures().getFirst().structure().value();
        var source = level.getChunkSource();
        var sampler = source.randomState().createClimateSampler(SamplerContext.EMPTY_UNCACHED);
        List<BlockPos> out = new ArrayList<>();
        for (ChunkPos chunk : chunks) {
            structure.findValidGenerationPoint(new Structure.GenerationContext(level.registryAccess(), source.getGenerator(),
                    source.getGenerator().getBiomeSource(), sampler, source.randomState(), level.getServer().getStructureTemplateManager(), level.getSeed(), chunk, level,
                    structure.biomes()::contains)).ifPresent(stub -> out.add(stub.position()));
        }
        return out;
    }

    /** The level spot in the chunk around a place where the road's camp will go, or null if that's in water. */
    public static BlockPos roadSite(ServerLevel level, BlockPos near) {
        var source = level.getChunkSource();
        return CampStructure.site(source.getGenerator(), level, source.randomState(), ChunkPos.containing(near), false);
    }

    /** The same for raiders, who also want level ground. */
    public static BlockPos raiderSite(ServerLevel level, BlockPos near) {
        var source = level.getChunkSource();
        return CampStructure.site(source.getGenerator(), level, source.randomState(), ChunkPos.containing(near), true);
    }

    /** Whether the generator may put a village this close, worked out from the seed. Safe to call in the background. */
    public static boolean mayHaveVillage(ServerLevel level, BlockPos pos, int radius) {
        StructureSet villages = level.getChunkSource().getGeneratorState().possibleStructureSets().stream()
                .filter(s -> s.is(BuiltinStructureSets.VILLAGES)).findFirst().map(Holder::value).orElse(null);
        return level.structureManager().shouldGenerateStructures() && !chunks(level, villages, pos, radius).isEmpty();
    }

    /** The camp generated in this chunk, if there is one and the chunk is loaded. */
    public static CampPiece at(ServerLevel level, ChunkPos pos) {
        return at(level, pos, CAMP);
    }

    /** Makes a raiders' camp here, if the land is as it was generated. Null if it isn't. */
    public static RaiderPiece raidersAt(ServerLevel level, BlockPos pos) {
        if (at(level, ChunkPos.containing(pos), RaiderStructure.KEY) instanceof RaiderPiece piece) {
            return piece;
        }
        return RaiderPiece.build(level, pos, false);
    }

    private static CampPiece at(ServerLevel level, ChunkPos pos, ResourceKey<Structure> kind) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
        Structure structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(kind);
        StructureStart start = chunk == null || structure == null ? null : chunk.getStartForStructure(structure);
        return start != null && !start.getPieces().isEmpty() && start.getPieces().getFirst() instanceof CampPiece piece ? piece : null;
    }

    /** Camps in the loaded land around a player. */
    public static List<CampPiece> loaded(ServerLevel level, BlockPos from, int radius) {
        return chunks(level, set(level), from, radius).stream().map(c -> at(level, c)).filter(p -> p != null).toList();
    }
}
