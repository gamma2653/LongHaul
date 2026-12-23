package net.longhaul.camp;

import java.util.List;
import java.util.Map;
import net.longhaul.data.Settings;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/** Which {@link Land} a place is in. */
public final class Lands {
    private static final Land BARE = new Land(Land.DEFAULT, 0, List.of(), Land.Look.PLAIN, Map.of(), Map.of());

    private Lands() {
    }

    public static Land of(Holder<Biome> biome) {
        for (Land land : Settings.server().lands()) {
            if (land.covers(biome)) {
                return land;
            }
        }
        return byId(Land.DEFAULT);
    }

    public static Land byId(String id) {
        return Settings.server().lands().stream().filter(l -> l.id().equals(id)).findFirst()
                .or(() -> Settings.server().lands().stream().filter(l -> l.id().equals(Land.DEFAULT)).findFirst()).orElse(BARE);
    }

    /** From the world generator, so it works for places nobody has been to. */
    public static Land at(ServerLevel level, int x, int z) {
        var generator = level.getChunkSource().getGenerator();
        var random = level.getChunkSource().randomState();
        int y = generator.getFirstFreeHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, level, random);
        var biomes = generator.getBiomeSource().createResolver(random.createClimateSampler(SamplerContext.EMPTY_UNCACHED));
        return of(biomes.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)));
    }
}
