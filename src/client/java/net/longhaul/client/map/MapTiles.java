package net.longhaul.client.map;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.longhaul.LongHaul;
import net.longhaul.map.Atlas;
import net.longhaul.map.MapView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.MapColor;

/** What the server has told this client about its map, with a texture for each tile. */
public final class MapTiles {
    private record Tile(Identifier id, TextureResources resources) {
    }

    private static final Long2ObjectOpenHashMap<Tile> TILES = new Long2ObjectOpenHashMap<>();
    private static MapView view;

    private MapTiles() {
    }

    public static MapView view() {
        return view;
    }

    public static void setView(MapView newView) {
        view = newView;
    }

    public static boolean isEmpty() {
        return TILES.isEmpty();
    }

    public static Identifier get(long key) {
        Tile tile = TILES.get(key);
        return tile == null ? null : tile.id;
    }

    public static void set(long key, byte[] colors) {
        if (colors.length != Atlas.TILE * Atlas.TILE) {
            return;
        }
        Tile tile = TILES.computeIfAbsent(key, MapTiles::create);
        try (NativeImage pixels = new NativeImage(Atlas.TILE, Atlas.TILE, false)) {
            for (int i = 0; i < colors.length; i++) {
                pixels.setPixel(i % Atlas.TILE, i / Atlas.TILE, colors[i] == 0 ? 0 : MapColor.getColorFromPackedId(colors[i]));
            }
            pixels.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), tile.resources.texture());
        }
    }

    private static Tile create(long key) {
        Identifier id = LongHaul.id("map/" + Atlas.tileX(key) + "_" + Atlas.tileZ(key));
        GpuDevice device = RenderSystem.getDevice();
        GpuTexture texture = device.createTexture(() -> "Long Haul map " + id.getPath(), GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM, Atlas.TILE, Atlas.TILE, 1, 1);
        GpuTextureView textureView = device.createTextureView(texture);
        GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        TextureResources resources = new TextureResources(texture, textureView, sampler);
        Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(resources));
        return new Tile(id, resources);
    }

    /** Another world has another map. */
    public static void clear() {
        for (Tile tile : TILES.values()) {
            Minecraft.getInstance().getTextureManager().release(tile.id);
            tile.resources.close();
        }
        TILES.clear();
        view = null;
    }
}
