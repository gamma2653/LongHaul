package net.longhaul.camp;

import com.mojang.serialization.MapCodec;
import java.util.Optional;
import net.longhaul.LongHaul;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/** A raiders' camp, generated with the world where {@link net.longhaul.raider.RaiderSites} found a place for one. */
public final class RaiderStructure extends Structure {
    static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, LongHaul.id("raider_camp"));
    public static final MapCodec<RaiderStructure> CODEC = simpleCodec(RaiderStructure::new);
    public static final StructureType<RaiderStructure> TYPE =
            Registry.register(BuiltInRegistries.STRUCTURE_TYPE, LongHaul.id("raider_camp"), () -> CODEC);
    public static final StructurePieceType PIECE =
            Registry.register(BuiltInRegistries.STRUCTURE_PIECE, LongHaul.id("raider_camp"), (context, tag) -> new RaiderPiece(tag));

    public RaiderStructure(StructureSettings settings) {
        super(settings);
    }

    static void init() {
        // Loads the class, which registers the types.
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        BlockPos centre = CampStructure.site(context.chunkGenerator(), context.heightAccessor(), context.randomState(), context.chunkPos(), true);
        return centre == null ? Optional.empty() : Optional.of(new GenerationStub(centre,
                builder -> builder.addPiece(new RaiderPiece(centre, Names.seed(context.seed(), centre.getX(), centre.getZ())))));
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }
}
