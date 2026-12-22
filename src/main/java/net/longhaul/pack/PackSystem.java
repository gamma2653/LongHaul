package net.longhaul.pack;

import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.longhaul.LongHaul;
import net.longhaul.balance.Terrain;
import net.longhaul.config.LongHaulConfig.LoadTier;
import net.longhaul.data.Settings;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Keeps each player's pack settled, applies what its weight does to them, and publishes what others see. */
public final class PackSystem {
    private static final Identifier MODIFIER = LongHaul.id("load");
    private static final int PUBLISH_INTERVAL = 5;

    private PackSystem() {
    }

    public static void init() {
        ServerTickEvents.END_SERVER_TICK.register(server -> server.getPlayerList().getPlayers().forEach(PackSystem::tick));
    }

    public static void tick(ServerPlayer player) {
        // While something is on the cursor the player is rearranging, so leave the gap where they took it from.
        if (!isExemptFromSettling(player) && player.containerMenu.getCarried().isEmpty()) {
            PackSlots.settle(player.getInventory());
        }

        LoadTier tier = tier(player);
        apply(player, Attributes.MOVEMENT_SPEED, tier.speed());
        // Height goes with the square of jump strength.
        apply(player, Attributes.JUMP_STRENGTH, Math.sqrt(1 + tier.jump()) - 1);
        apply(player, Attributes.FALL_DAMAGE_MULTIPLIER, tier.fallDamage());
        if (player.isSprinting() && !canSprint(player)) {
            player.setSprinting(false);
        }

        if (player.tickCount % PUBLISH_INTERVAL == 0) {
            publish(player);
        }
    }

    private static boolean isExemptFromSettling(ServerPlayer player) {
        return PackSlots.isExempt(player) || !Settings.of(player).config().blockMainInventory();
    }

    public static LoadTier tier(Player player) {
        return PackSlots.isExempt(player) ? LoadTier.NONE : Settings.of(player).config().tierFor(PackLoad.of(player).ratio());
    }

    /** Asked on both sides: the client decides when to start sprinting, the server has the last word. */
    public static boolean canSprint(Player player) {
        LoadTier tier = tier(player);
        return tier.sprint() && (tier.sprintUphill() || !Terrain.isUphill(player));
    }

    private static void apply(Player player, Holder<Attribute> attribute, double amount) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier current = instance.getModifier(MODIFIER);
        if (amount == 0) {
            if (current != null) {
                instance.removeModifier(MODIFIER);
            }
        } else if (current == null || current.amount() != amount) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(MODIFIER, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    private static void publish(ServerPlayer player) {
        List<ItemStack> visible = PackLoad.of(player).items().stream().map(PackAttachments::toVisible).toList();
        List<ItemStack> old = player.getAttachedOrElse(PackAttachments.VISIBLE_LOAD, List.of());
        if (!sameStacks(old, visible)) {
            player.setAttached(PackAttachments.VISIBLE_LOAD, visible);
        }
    }

    private static boolean sameStacks(List<ItemStack> a, List<ItemStack> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!ItemStack.matches(a.get(i), b.get(i))) {
                return false;
            }
        }
        return true;
    }
}
