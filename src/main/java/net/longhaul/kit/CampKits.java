package net.longhaul.kit;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.longhaul.LongHaul;
import net.longhaul.item.ModItems;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;

/**
 * The camp kits standing in a level. Each is one item: it comes back once, when its owner packs it up or when the last
 * piece of it is gone, and nothing else about it drops anything.
 */
public final class CampKits extends SavedData {
    /** @param item what was used to pitch it, and what comes back */
    public record Kit(UUID owner, String name, Direction facing, List<BlockPos> pieces, ItemStack item) {
        static final Codec<Kit> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("owner").forGetter(Kit::owner),
                Codec.STRING.optionalFieldOf("name", "").forGetter(Kit::name),
                Direction.CODEC.optionalFieldOf("facing", Direction.NORTH).forGetter(Kit::facing),
                BlockPos.CODEC.listOf().fieldOf("pieces").forGetter(Kit::pieces),
                ItemStack.OPTIONAL_CODEC.lenientOptionalFieldOf("item", ItemStack.EMPTY).forGetter(Kit::item)
        ).apply(i, Kit::new));

        ItemStack folded() {
            return item.isEmpty() ? new ItemStack(ModItems.CAMP_KIT) : item.copy();
        }
    }

    public static final Codec<CampKits> CODEC = RecordCodecBuilder.create(i -> i.group(
            Kit.CODEC.listOf().optionalFieldOf("kits", List.of()).forGetter(k -> k.kits)
    ).apply(i, CampKits::new));
    private static final SavedDataType<CampKits> TYPE = new SavedDataType<>(LongHaul.id("camp_kits"),
            () -> new CampKits(List.of()), CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final List<Kit> kits = new ArrayList<>();
    /** Where a kit has lost a piece, a newer one may have put its own. */
    private final Long2ObjectOpenHashMap<Kit> byPos = new Long2ObjectOpenHashMap<>();

    private CampKits(List<Kit> saved) {
        saved.forEach(this::add);
    }

    public static CampKits get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public static void init() {
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            Kit kit = level instanceof ServerLevel serverLevel && ModBlocks.isKitPiece(state) ? get(serverLevel).at(pos) : null;
            if (kit == null) {
                return true;
            }
            tryPack((ServerPlayer) player, kit, pos);
            return false; // Either it is all gone by now, or none of it goes.
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            BlockPos pos = hit.getBlockPos();
            if (hand != InteractionHand.MAIN_HAND || !player.isSecondaryUseActive() || player.isSpectator() || !ModBlocks.isKitPiece(level.getBlockState(pos))) {
                return InteractionResult.PASS;
            }
            if (player instanceof ServerPlayer serverPlayer) {
                Kit kit = get(serverPlayer.level()).at(pos);
                if (kit == null || !tryPack(serverPlayer, kit, pos)) {
                    return InteractionResult.FAIL;
                }
            }
            return InteractionResult.SUCCESS;
        });
    }

    public Kit at(BlockPos pos) {
        return byPos.get(pos.asLong());
    }

    void add(Kit kit) {
        kits.add(kit);
        kit.pieces.forEach(pos -> byPos.put(pos.asLong(), kit));
        setDirty();
    }

    private boolean forget(Kit kit) {
        // By identity: two kits can be equal as records, and only this one is going.
        if (!kits.removeIf(k -> k == kit)) {
            return false;
        }
        kit.pieces.stream().filter(pos -> at(pos) == kit).forEach(pos -> byPos.remove(pos.asLong()));
        setDirty();
        return true;
    }

    /** Packs up for the owner or somebody in creative mode. Tells anybody else whose it is. */
    private static boolean tryPack(ServerPlayer player, Kit kit, BlockPos pos) {
        boolean owner = kit.owner.equals(player.getUUID());
        if (!owner && !player.isCreative()) {
            if (player.connection != null) {
                player.sendOverlayMessage(Component.translatable("message.longhaul.kit_owner", kit.name));
            }
            return false;
        }
        ServerLevel level = player.level();
        CampKits kits = get(level);
        List<BlockPos> standing = kit.pieces.stream().filter(p -> kits.at(p) == kit && ModBlocks.isKitPiece(level.getBlockState(p))).toList();
        // Forgotten first, so that the last piece to go doesn't bring back a second one.
        if (!kits.forget(kit)) {
            return false;
        }
        standing.forEach(p -> level.removeBlock(p, false));
        ModBlocks.placeSound(level, pos, SoundEvents.WOOL);
        if (owner) {
            give(player, kit);
        } else {
            drop(level, Vec3.atCenterOf(pos), kit.owner, kit.folded());
        }
        return true;
    }

    private static void give(ServerPlayer player, Kit kit) {
        ItemStack folded = kit.folded();
        if (player.hasInfiniteMaterials() && player.getInventory().contains(folded)) {
            return; // Pitching it didn't take it.
        }
        player.getInventory().add(folded);
        if (!folded.isEmpty()) {
            drop(player.level(), player.position(), kit.owner, folded);
        }
    }

    /** Lies there until its owner comes for it. */
    private static void drop(ServerLevel level, Vec3 at, UUID owner, ItemStack folded) {
        ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, folded);
        item.setDefaultPickUpDelay();
        item.setTarget(owner);
        item.setUnlimitedLifetime();
        level.addFreshEntity(item);
    }

    /** Called for every piece that stops being there. When nothing is left to pack up, the kit itself is left behind. */
    static void pieceGone(ServerLevel level, BlockPos pos) {
        CampKits kits = get(level);
        Kit kit = kits.at(pos);
        if (kit != null && kit.pieces.stream().noneMatch(p -> kits.at(p) == kit && (!level.isLoaded(p) || ModBlocks.isKitPiece(level.getBlockState(p))))
                && kits.forget(kit)) {
            drop(level, Vec3.atCenterOf(pos), kit.owner, kit.folded());
        }
    }
}
