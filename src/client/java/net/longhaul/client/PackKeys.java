package net.longhaul.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.longhaul.LongHaul;
import net.longhaul.client.screen.JournalScreen;
import net.longhaul.client.screen.MapScreen;
import net.longhaul.item.Attachments;
import net.longhaul.net.AttachmentPayload;
import net.longhaul.net.LeanPayload;
import net.longhaul.net.OpenPackPayload;
import net.longhaul.net.OutpostActionPayload;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.longhaul.pack.PackSystem;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Lean and pack keys.
 *
 * <p>Lean shares Q and E with vanilla's drop and inventory keys. While a load is on, presses of a shared key
 * belong to leaning; with an empty pack, or after rebinding either side, vanilla gets them as usual. The pack
 * key works either way, so there is always a way in.
 */
public final class PackKeys {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(LongHaul.id("main"));
    public static final KeyMapping LEAN_LEFT = key("lean_left", InputConstants.KEY_Q);
    public static final KeyMapping LEAN_RIGHT = key("lean_right", InputConstants.KEY_E);
    public static final KeyMapping OPEN_PACK = key("open_pack", InputConstants.KEY_B);
    public static final KeyMapping JOURNAL = key("journal", InputConstants.KEY_J);
    public static final KeyMapping MAP = key("map", InputConstants.KEY_M);
    public static final KeyMapping THANK = key("thank", InputConstants.KEY_G);
    public static final KeyMapping VENT = key("vent", InputConstants.KEY_V);

    private static int sentLean;

    private PackKeys() {
    }

    private static KeyMapping key(String name, int code) {
        return KeyMappingHelper.registerKeyMapping(
                new KeyMapping("key.longhaul." + name, InputConstants.Type.KEYBOARD, code, CATEGORY));
    }

    public static void init() {
        // Runs before the game reads its own key presses for the tick.
        ClientTickEvents.START_CLIENT_TICK.register(PackKeys::tick);
        ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> sentLean = 0);
    }

    /** Whether the lean keys are live: a load is on and nothing else has the keyboard. */
    public static boolean isLeaning(LocalPlayer player) {
        return !PackSlots.isExempt(player) && !PackLoad.of(player).isEmpty();
    }

    private static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null || !ClientPlayNetworking.canSend(LeanPayload.TYPE)) {
            return;
        }

        boolean leaning = isLeaning(player);
        if (leaning) {
            claim(client.options.keyDrop);
            claim(client.options.keyInventory);
        }
        int lean = leaning ? (LEAN_RIGHT.isDown() ? 1 : 0) - (LEAN_LEFT.isDown() ? 1 : 0) : 0;
        if (lean != sentLean) {
            ClientPlayNetworking.send(new LeanPayload(lean));
            sentLean = lean;
        }

        boolean open = false;
        while (OPEN_PACK.consumeClick()) {
            open = true;
        }
        if (open && !player.isSpectator()) {
            ClientPlayNetworking.send(new OpenPackPayload());
        }

        while (JOURNAL.consumeClick()) {
            client.gui.setScreen(new JournalScreen());
        }
        while (MAP.consumeClick()) {
            client.gui.setScreen(new MapScreen());
        }
        while (THANK.consumeClick()) {
            ClientPlayNetworking.send(new OutpostActionPayload(-1, OutpostActionPayload.Action.THANK, 0));
        }

        while (VENT.consumeClick()) {
            if (Attachments.stats(player).boost().isPresent()) {
                ClientPlayNetworking.send(new AttachmentPayload(AttachmentPayload.Action.BLOW));
            }
        }

        // The ground can turn into a slope, or the load grow, in the middle of a sprint.
        if (player.isSprinting() && !PackSystem.canSprint(player)) {
            player.setSprinting(false);
        }
    }

    private static void claim(KeyMapping vanilla) {
        if (vanilla.same(LEAN_LEFT) || vanilla.same(LEAN_RIGHT)) {
            while (vanilla.consumeClick()) {
                // Swallowed: this press was a lean.
            }
        }
    }
}
