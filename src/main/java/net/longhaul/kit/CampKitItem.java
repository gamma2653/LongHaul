package net.longhaul.kit;

import java.util.List;
import java.util.Map;
import net.longhaul.camp.CampLayout;
import net.longhaul.config.CampKitRules;
import net.longhaul.data.Settings;
import net.longhaul.road.Outposts;
import net.longhaul.works.BuiltBlocks;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** A tent, a bedroll, a fire and a crafting table, all on your back. Used on the ground, it unfolds. */
public class CampKitItem extends Item {
    /** Camps on the surface don't mind who sleeps in the caves below. */
    private static final int CAMP_DEPTH = 16;

    public CampKitItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        BlockPos clicked = context.getClickedPos();
        boolean replaces = context.getLevel().getBlockState(clicked).canBeReplaced();
        if (context.getPlayer() == null || context.getClickedFace() != Direction.UP && !replaces) {
            return InteractionResult.PASS;
        }
        if (!(context.getPlayer() instanceof ServerPlayer player)) {
            return InteractionResult.SUCCESS;
        }
        ServerLevel level = player.level();
        Direction ahead = context.getHorizontalDirection();
        Map<BlockPos, BlockState> pieces = CampKitLayout.fit(level, replaces ? clicked : clicked.above(), ahead);
        String problem = problem(player, List.copyOf(pieces.keySet()));
        if (problem != null) {
            if (player.connection != null) {
                player.sendOverlayMessage(Component.translatable(problem));
            }
            return InteractionResult.FAIL;
        }
        ItemStack kit = context.getItemInHand().copyWithCount(1);
        pieces.forEach((pos, state) -> {
            level.setBlockAndUpdate(pos, state);
            if (level.dimension() == Level.OVERWORLD) {
                // Whatever grew here is gone, and the tent isn't a building.
                BuiltBlocks.get(level.getServer()).remove(pos);
            }
        });
        CampKits.get(level).add(new CampKits.Kit(player.getUUID(), player.getGameProfile().name(), ahead, List.copyOf(pieces.keySet()), kit));
        ModBlocks.placeSound(level, clicked, SoundEvents.WOOL);
        context.getItemInHand().consume(1, player);
        return InteractionResult.SUCCESS;
    }

    /** Why a kit can't go here, as a translation key, or null if it can. */
    private static String problem(ServerPlayer player, List<BlockPos> cells) {
        ServerLevel level = player.level();
        CampKitRules rules = Settings.server().config().campKit();
        if (!rules.otherDimensions() && level.dimension() != Level.OVERWORLD) {
            return "message.longhaul.kit_overworld";
        }
        if (cells.isEmpty() || !cells.stream().allMatch(pos -> level.mayInteract(player, pos))) {
            return "message.longhaul.kit_no_room";
        }
        if (level.dimension() != Level.OVERWORLD) {
            return null; // No outposts there, and nobody's building is on record.
        }
        Outposts outposts = Outposts.get(level.getServer());
        if (cells.stream().anyMatch(pos -> isInCamp(outposts, pos))) {
            return "message.longhaul.kit_in_camp";
        }
        return isNearOthersWork(player, cells, rules.clearance()) ? "message.longhaul.kit_near_builds" : null;
    }

    private static boolean isInCamp(Outposts outposts, BlockPos pos) {
        // The layout is a square, whose corners are further out than its radius.
        Outposts.Outpost camp = outposts.campWithin(pos, 2 * CampLayout.RADIUS);
        return camp != null && Math.abs(camp.pos().getX() - pos.getX()) <= CampLayout.RADIUS && Math.abs(camp.pos().getZ() - pos.getZ()) <= CampLayout.RADIUS
                && Math.abs(camp.pos().getY() - pos.getY()) <= CAMP_DEPTH;
    }

    private static boolean isNearOthersWork(ServerPlayer player, List<BlockPos> cells, int clearance) {
        BuiltBlocks built = BuiltBlocks.get(player.level().getServer());
        BlockPos min = cells.stream().reduce(BlockPos::min).orElseThrow().offset(-clearance, -clearance, -clearance);
        BlockPos max = cells.stream().reduce(BlockPos::max).orElseThrow().offset(clearance, clearance, clearance);
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            BuiltBlocks.Builder builder = built.at(pos);
            // Records can outlive what they are about: things burn, or get blown up.
            if (builder != null && !builder.id.equals(player.getUUID()) && !player.level().getBlockState(pos).isAir()) {
                return true;
            }
        }
        return false;
    }
}
