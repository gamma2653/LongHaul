package net.longhaul.works;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.longhaul.LongHaul;
import net.longhaul.kit.KitBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.sounds.BlockSoundCollection;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** Blocks for making the way easier, for you and whoever comes after. */
public final class ModBlocks {
    /** Good footing: faster, and easier to balance on. */
    public static final TagKey<Block> ROADS = TagKey.create(Registries.BLOCK, LongHaul.id("roads"));
    /** Ground a paver may turn into road. */
    public static final TagKey<Block> PAVABLE = TagKey.create(Registries.BLOCK, LongHaul.id("pavable"));
    /** What a paver takes. */
    public static final TagKey<Item> PAVING = TagKey.create(Registries.ITEM, LongHaul.id("paving"));

    public static final Block ROAD = block("road", WorkBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.COBBLESTONE).requiresCorrectToolForDrops().strength(1.5F, 6));
    public static final Block ROAD_PAVER = block("road_paver", RoadPaverBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.SPRUCE_PLANKS));
    public static final Block ROPE_LADDER = block("rope_ladder", RopeLadderBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.LADDER));
    public static final Block BRIDGE_DECK = block("bridge_deck", BridgeDeckBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.SPRUCE_PLANKS).noOcclusion().noLootTable());
    public static final Block ZIPLINE_ANCHOR = block("zipline_anchor", ZiplineAnchorBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.SPRUCE_PLANKS).noOcclusion());
    public static final Block CAIRN = block("cairn", CairnBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.COBBLESTONE).strength(1, 6).noOcclusion());
    private static final List<Block> WORKS = List.of(ROAD, ROAD_PAVER, ROPE_LADDER, BRIDGE_DECK, ZIPLINE_ANCHOR, CAIRN);

    // Camp gear.
    public static final Block BEDROLL = block("bedroll", BedrollBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.STRAW_BED).mapColor(MapColor.COLOR_BROWN));
    public static final Block CRATE = block("crate", Block::new, BlockBehaviour.Properties.ofFullCopy(Blocks.SPRUCE_PLANKS));
    public static final Block STEW_POT = block("stew_pot", StewPotBlock::new, BlockBehaviour.Properties.ofFullCopy(Blocks.CAULDRON).noOcclusion().noLootTable());
    public static final Block CANVAS = block("canvas", Block::new, cloth(MapColor.SAND));
    public static final Block CANVAS_STAIRS = block("canvas_stairs", p -> new StairBlock(CANVAS.defaultBlockState(), p), cloth(MapColor.SAND));
    public static final Block CANVAS_SLAB = block("canvas_slab", SlabBlock::new, cloth(MapColor.SAND));
    public static final Block RED_CANVAS = block("red_canvas", Block::new, cloth(MapColor.TERRACOTTA_RED));
    public static final Block RED_CANVAS_STAIRS = block("red_canvas_stairs", p -> new StairBlock(RED_CANVAS.defaultBlockState(), p), cloth(MapColor.TERRACOTTA_RED));
    public static final Block RED_CANVAS_SLAB = block("red_canvas_slab", SlabBlock::new, cloth(MapColor.TERRACOTTA_RED));
    public static final Block BLUE_CANVAS = block("blue_canvas", Block::new, cloth(MapColor.TERRACOTTA_BLUE));
    public static final Block BLUE_CANVAS_STAIRS = block("blue_canvas_stairs", p -> new StairBlock(BLUE_CANVAS.defaultBlockState(), p), cloth(MapColor.TERRACOTTA_BLUE));
    public static final Block BLUE_CANVAS_SLAB = block("blue_canvas_slab", SlabBlock::new, cloth(MapColor.TERRACOTTA_BLUE));

    // A pitched camp kit. Only the kit as a whole gives anything back, and nobody can knock it over for its owner.
    public static final Block KIT_CANVAS_STAIRS = block("kit_canvas_stairs", KitBlocks.Stairs::new, kit(cloth(MapColor.SAND)));
    public static final Block KIT_CANVAS_SLAB = block("kit_canvas_slab", KitBlocks.Slab::new, kit(cloth(MapColor.SAND)));
    public static final Block KIT_BEDROLL = block("kit_bedroll", KitBlocks.Bedroll::new, kit(BlockBehaviour.Properties.ofFullCopy(BEDROLL)));
    public static final Block KIT_CRAFTING_TABLE = block("kit_crafting_table", KitBlocks.Table::new, kit(BlockBehaviour.Properties.ofFullCopy(Blocks.CRAFTING_TABLE)));
    public static final Block KIT_CAMPFIRE = block("kit_campfire", KitBlocks.Fire::new, kit(BlockBehaviour.Properties.ofFullCopy(Blocks.CAMPFIRE)));
    private static final List<Block> KIT = List.of(KIT_CANVAS_STAIRS, KIT_CANVAS_SLAB, KIT_BEDROLL, KIT_CRAFTING_TABLE, KIT_CAMPFIRE);

    private ModBlocks() {
    }

    private static BlockBehaviour.Properties kit(BlockBehaviour.Properties properties) {
        return properties.noLootTable().pushReaction(PushReaction.IMMOVEABLE).explosionResistance(3_600_000);
    }

    private static BlockBehaviour.Properties cloth(MapColor color) {
        return BlockBehaviour.Properties.ofFullCopy(Blocks.WOOL.white()).mapColor(color);
    }

    private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties properties) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, LongHaul.id(name));
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(properties.setId(key)));
    }

    public static void init() {
        // Loads the class, which registers the blocks.
        BlockEntityTypes.CAMPFIRE.addValidBlock(KIT_CAMPFIRE);
    }

    public static boolean isWork(Block block) {
        return WORKS.contains(block);
    }

    public static boolean isKitPiece(BlockState state) {
        return KIT.contains(state.getBlock());
    }

    public static void placeSound(Level level, BlockPos pos, BlockSoundCollection<Optional<Holder<SoundEvent>>> sounds) {
        sounds.placeSound().ifPresent(sound -> level.playSound(null, pos, sound, SoundSource.BLOCKS, 1, 0.8F));
    }

    /** Whether something is standing on a road. */
    public static boolean onRoad(Entity entity) {
        if (!entity.onGround()) {
            return false;
        }
        BlockState on = entity.level().getBlockState(entity.getOnPos());
        return on.is(ROADS) || on.is(BRIDGE_DECK);
    }
}
