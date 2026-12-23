package net.longhaul.kit;

import net.longhaul.works.BedrollBlock;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a pitched camp kit is made of. They look and work like the blocks they stand in for, but never drop anything:
 * {@link CampKits} gives the kit back as a whole, and hears from each piece that goes missing.
 */
public final class KitBlocks {
    private KitBlocks() {
    }

    public static class Stairs extends StairBlock {
        public Stairs(Properties properties) {
            super(ModBlocks.CANVAS.defaultBlockState(), properties);
        }

        @Override
        protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
            super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
            CampKits.pieceGone(level, pos);
        }
    }

    public static class Slab extends SlabBlock {
        public Slab(Properties properties) {
            super(properties);
        }

        @Override
        protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
            super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
            CampKits.pieceGone(level, pos);
        }
    }

    public static class Bedroll extends BedrollBlock {
        public Bedroll(Properties properties) {
            super(properties);
        }

        @Override
        protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
            super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
            CampKits.pieceGone(level, pos);
        }
    }

    public static class Fire extends CampfireBlock {
        public Fire(Properties properties) {
            super(true, 1, properties);
        }

        @Override
        protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
            super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
            CampKits.pieceGone(level, pos);
        }
    }

    public static class Table extends CraftingTableBlock {
        public Table(Properties properties) {
            super(properties);
        }

        @Override
        protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
            ContainerLevelAccess access = ContainerLevelAccess.create(level, pos);
            return new SimpleMenuProvider((id, inventory, player) -> new CraftingMenu(id, inventory, access) {
                /** Vanilla's only stays open on its own crafting table. */
                @Override
                public boolean stillValid(Player user) {
                    return stillValid(access, user, Table.this);
                }
            }, getName());
        }

        @Override
        protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
            super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
            CampKits.pieceGone(level, pos);
        }
    }
}
