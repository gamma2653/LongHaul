package net.longhaul.camp;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.longhaul.LongHaul;
import net.longhaul.works.BedrollBlock;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * What stands where in a camp. The same land and seed always give the same camp, so more can be added to one years after
 * it was generated and still fit.
 *
 * <p>Drawn with the keeper at 0, 0 looking south (+z) over the fire. The whole camp is then turned by {@link #turn}. The
 * ground is level with y 0 being the first free block.
 */
public final class CampLayout {
    /** How far the levelled ground reaches along the axes. */
    public static final int RADIUS = 8;
    /** Corners further out than this, counting both axes, are left alone. */
    private static final int CORNER = 12;
    public static final int HEIGHT = 8;

    /** Where a keeper's own things go: behind them. */
    public static final List<BlockPos> DECOR = List.of(new BlockPos(-1, 0, -2), new BlockPos(1, 0, -2), new BlockPos(0, 0, -2));

    /** In a raiders' camp. */
    static final BlockPos STASH = new BlockPos(0, 0, -4);
    static final BlockPos BANNER = new BlockPos(3, 3, -3);

    public record Part(BlockPos at, BlockState state) {
    }

    /** Things that only make sense together. {@code stage} is how grown the camp must be to have them. */
    public record Prop(String kind, int stage, List<Part> parts) {
    }

    private final Land.Look look;
    private final Random random;
    private final List<Prop> props = new ArrayList<>();
    private List<Part> parts;

    private CampLayout(Land.Look look, long seed) {
        this.look = look;
        this.random = new Random(seed);
    }

    public static Rotation turn(long seed) {
        return Rotation.values()[(int) (seed >>> 13 & 3)];
    }

    static boolean covers(int dx, int dz) {
        return Math.abs(dx) <= RADIUS && Math.abs(dz) <= RADIUS && Math.abs(dx) + Math.abs(dz) <= CORNER;
    }

    static Block block(Identifier id, Block fallback) {
        return BuiltInRegistries.BLOCK.getOptional(id).filter(b -> b != Blocks.AIR).orElse(fallback);
    }

    private Block wood(String part, Block fallback) {
        return block(Identifier.withDefaultNamespace(look.wood() + "_" + part), fallback);
    }

    private Block cloth(String part, Block fallback) {
        return block(LongHaul.id(look.cloth() + part), fallback);
    }

    private void begin(String kind, int stage) {
        parts = new ArrayList<>();
        props.add(new Prop(kind, stage, parts));
    }

    private void set(int x, int y, int z, BlockState state) {
        parts.add(new Part(new BlockPos(x, y, z), state));
    }

    private void set(int x, int y, int z, Block block) {
        set(x, y, z, block.defaultBlockState());
    }

    private static BlockState facing(Block stairs, Direction high) {
        BlockState state = stairs.defaultBlockState();
        return state.hasProperty(StairBlock.FACING) ? state.setValue(StairBlock.FACING, high) : state;
    }

    public static List<Prop> of(Land.Look look, long seed) {
        CampLayout layout = new CampLayout(look, seed);
        layout.build();
        return layout.props;
    }

    /** A raiders' camp. It never grows, and there is no keeper: the fire is in the middle. */
    static List<Prop> raiders(Land.Look look, long seed) {
        CampLayout layout = new CampLayout(look, seed);
        layout.buildForRaiders();
        return layout.props;
    }

    private void buildForRaiders() {
        Block fence = wood("fence", Blocks.OAK_FENCE);
        BlockState log = wood("log", Blocks.OAK_LOG).defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
        // Hay under the fire makes its smoke rise high enough to be seen from the road.
        begin("fire", 0);
        set(0, -1, 0, Blocks.HAY_BLOCK);
        set(0, 0, 0, Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.SIGNAL_FIRE, true));
        begin("seat", 0);
        set(0, 0, 3, log);
        set(1, 0, 3, log);
        begin("banner", 0);
        for (int y = 0; y < BANNER.getY(); y++) {
            set(BANNER.getX(), y, BANNER.getZ(), fence);
        }
        set(BANNER.getX(), BANNER.getY(), BANNER.getZ(), Blocks.BANNER.white());
        begin("stash", 0);
        set(STASH.getX(), STASH.getY(), STASH.getZ(), turned(Blocks.CHEST, Direction.SOUTH));
        set(-1, 0, -4, ModBlocks.CRATE);
        if (random.nextBoolean()) {
            set(-1, 1, -4, ModBlocks.CRATE);
        }
        // Shelters without anything to sleep on, so nobody takes this for somewhere to rest.
        roof(-5, -1, fence);
        roof(5, 0, fence);
    }

    /** A sheet over four poles, sloping to the back. */
    private void roof(int cx, int z, Block fence) {
        begin("roof", 0);
        for (int x : new int[] {-1, 1}) {
            set(cx + x, 0, z, fence);
            set(cx + x, 1, z, fence);
            set(cx + x, 0, z - 2, fence);
        }
        for (int x = -1; x <= 1; x++) {
            set(cx + x, 2, z, cloth("_slab", ModBlocks.CANVAS_SLAB));
            set(cx + x, 1, z - 2, facing(cloth("_stairs", ModBlocks.CANVAS_STAIRS), Direction.SOUTH));
            set(cx + x, 2, z - 1, cloth("_slab", ModBlocks.CANVAS_SLAB));
        }
    }

    private void build() {
        Block stairs = wood("stairs", Blocks.OAK_STAIRS);
        Block fence = wood("fence", Blocks.OAK_FENCE);
        Block log = wood("log", Blocks.OAK_LOG);

        begin("fire", 0);
        set(0, 0, 3, Blocks.CAMPFIRE);
        begin("seat", 0);
        set(-2, 0, 3, facing(stairs, Direction.WEST));
        begin("seat", 0);
        set(2, 0, 3, facing(stairs, Direction.EAST));
        begin("seat", 0);
        BlockState bench = log.defaultBlockState();
        set(0, 0, 5, bench.hasProperty(RotatedPillarBlock.AXIS) ? bench.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X) : bench);

        shelter(look.shelters().get(random.nextInt(look.shelters().size())), -5, 0);

        pole("pole", 0, 4, 6, 4, fence);

        begin("stores", 0);
        set(4, 0, 2, Blocks.BARREL);
        set(5, 0, 2, ModBlocks.CRATE);
        if (random.nextBoolean()) {
            set(5, 1, 2, ModBlocks.CRATE);
        }
        if (random.nextBoolean()) {
            set(5, 0, 3, ModBlocks.CRATE);
        }
        begin("cairn", 0);
        set(2, 0, 8, ModBlocks.CAIRN);

        int[][] corners = {{-5, 4}, {-6, 3}, {-4, 5}, {6, 4}};
        int first = random.nextInt(corners.length);
        for (int i = 0; i < 2 && !look.extras().isEmpty(); i++) {
            int[] at = corners[(first + i) % corners.length];
            begin("extra", 0);
            set(at[0], 0, at[1], block(look.extras().get(random.nextInt(look.extras().size())), Blocks.HAY_BLOCK));
        }

        // Once somebody has shown that things do arrive here.
        shelter(look.shelters().get(random.nextInt(look.shelters().size())), 5, 1);
        pole("lamp", 1, -5, 6, 3, fence);

        begin("stall", 2);
        for (int x : new int[] {-2, 2}) {
            for (int z : new int[] {-1, -4}) {
                for (int y = 0; y < 3; y++) {
                    set(x, y, z, fence);
                }
            }
        }
        for (int x = -2; x <= 2; x++) {
            for (int z = -4; z <= -1; z++) {
                set(x, 3, z, cloth("_slab", ModBlocks.CANVAS_SLAB));
            }
        }
        begin("goods", 2);
        set(-1, 0, -3, ModBlocks.CRATE);
        set(1, 0, -3, ModBlocks.CRATE);
        set(1, 1, -3, ModBlocks.CRATE);

        // A flag to steer by.
        begin("mast", 3);
        for (int y = 0; y < 7; y++) {
            set(0, y, -6, fence);
        }
        for (int x = 1; x <= 3; x++) {
            set(x, 6, -6, cloth("", ModBlocks.CANVAS));
            if (x < 3) {
                set(x, 5, -6, cloth("", ModBlocks.CANVAS));
            }
        }
        pole("lamp", 3, -5, -6, 3, fence);
        pole("lamp", 3, 5, -6, 3, fence);
        begin("goods", 3);
        set(7, 0, 2, Blocks.HAY_BLOCK);
        set(7, 0, 3, Blocks.HAY_BLOCK);
        set(7, 1, 2, Blocks.HAY_BLOCK);

        stations();
    }

    /**
     * What a keeper works with, and lets anybody use. See {@link CampWorks}, which goes by the first part of each. Comes
     * last, so that the rest of a camp is the same as it was before there were any.
     */
    private void stations() {
        station(CampWorks.Station.STEW_POT, 1, 4, ModBlocks.STEW_POT.defaultBlockState());
        station(CampWorks.Station.TABLE, 3, 4, Blocks.CRAFTING_TABLE.defaultBlockState());
        station(CampWorks.Station.FURNACE, 3, 5, turned(Blocks.FURNACE, Direction.WEST));
        station(CampWorks.Station.SMOKER, 3, 6, turned(Blocks.SMOKER, Direction.WEST));
        garden(-2, 7);
        station(CampWorks.Station.HITCH, -7, 5, wood("fence", Blocks.OAK_FENCE).defaultBlockState());
        station(CampWorks.Station.STONECUTTER, 6, 5, turned(Blocks.STONECUTTER, Direction.WEST));
        station(CampWorks.Station.GRINDSTONE, 6, 6, turned(Blocks.GRINDSTONE, Direction.WEST).setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR));
        station(CampWorks.Station.ANVIL, 5, 7, turned(Blocks.ANVIL, Direction.WEST));
    }

    private void station(CampWorks.Station station, int x, int z, BlockState state) {
        begin(station.kind(), station.stage());
        set(x, 0, z, state);
    }

    private static BlockState turned(Block block, Direction facing) {
        return block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing);
    }

    /** A raised bed around a little water. The soil on all four sides holds the water in. */
    private void garden(int x, int z) {
        BlockState basin = wood("slab", Blocks.OAK_SLAB).defaultBlockState();
        if (!basin.hasProperty(BlockStateProperties.WATERLOGGED)) {
            basin = Blocks.OAK_SLAB.defaultBlockState();
        }
        station(CampWorks.Station.GARDEN, x, z, basin.setValue(BlockStateProperties.WATERLOGGED, true));
        BlockState crop = switch (random.nextInt(4)) {
            case 0 -> Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 3);
            case 1 -> Blocks.CARROTS.defaultBlockState().setValue(CropBlock.AGE, 3);
            case 2 -> Blocks.POTATOES.defaultBlockState().setValue(CropBlock.AGE, 3);
            default -> Blocks.BEETROOTS.defaultBlockState();
        };
        for (Direction side : Direction.Plane.HORIZONTAL) {
            set(x + side.getStepX(), 0, z + side.getStepZ(), Blocks.FARMLAND.defaultBlockState().setValue(FarmlandBlock.MOISTURE, FarmlandBlock.MAX_MOISTURE));
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            set(x + side.getStepX(), 1, z + side.getStepZ(), crop);
        }
    }

    private void pole(String kind, int stage, int x, int z, int height, Block fence) {
        begin(kind, stage);
        for (int y = 0; y < height; y++) {
            set(x, y, z, fence);
        }
        set(x, height, z, Blocks.LANTERN);
    }

    /** Five wide and four deep with its open side to the south, and two bedrolls inside. */
    private void shelter(String kind, int cx, int stage) {
        begin("shelter", stage);
        Block canvas = cloth("", ModBlocks.CANVAS);
        Block stairs = cloth("_stairs", ModBlocks.CANVAS_STAIRS);
        Block log = wood("log", Blocks.OAK_LOG);
        switch (kind) {
            case "lean_to" -> {
                for (int x : new int[] {-2, 2}) {
                    for (int y = 0; y < 3; y++) {
                        set(cx + x, y, 0, log);
                    }
                }
                for (int x = -2; x <= 2; x++) {
                    for (int i = 0; i < 4; i++) {
                        set(cx + x, 3 - i, -i, facing(stairs, Direction.SOUTH));
                    }
                }
            }
            case "hut" -> {
                Block planks = wood("planks", Blocks.OAK_PLANKS);
                for (int x = -2; x <= 2; x++) {
                    for (int z = -3; z <= 0; z++) {
                        boolean side = Math.abs(x) == 2;
                        boolean end = z == -3 || z == 0;
                        for (int y = 0; y < 3 && (side || end); y++) {
                            boolean door = x == 0 && z == 0 && y < 2;
                            if (!door) {
                                set(cx + x, y, z, side && end ? log : planks);
                            }
                        }
                        set(cx + x, 3, z, wood("slab", Blocks.OAK_SLAB));
                    }
                }
                set(cx, 2, -2, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
            }
            default -> {
                for (int z = -3; z <= 0; z++) {
                    set(cx - 2, 0, z, facing(stairs, Direction.EAST));
                    set(cx + 2, 0, z, facing(stairs, Direction.WEST));
                    set(cx - 1, 1, z, facing(stairs, Direction.EAST));
                    set(cx + 1, 1, z, facing(stairs, Direction.WEST));
                    set(cx, 2, z, cloth("_slab", ModBlocks.CANVAS_SLAB));
                }
                for (int x = -1; x <= 1; x++) {
                    set(cx + x, 0, -3, canvas);
                }
                set(cx, 1, -3, canvas);
            }
        }
        bed(cx - 1, -1);
        bed(cx + 1, -1);
    }

    private void bed(int x, int z) {
        BlockState foot = ModBlocks.BEDROLL.defaultBlockState().setValue(BedrollBlock.FACING, Direction.NORTH);
        set(x, 0, z, foot);
        set(x, 0, z - 1, foot.setValue(BedrollBlock.PART, BedPart.HEAD));
    }
}
