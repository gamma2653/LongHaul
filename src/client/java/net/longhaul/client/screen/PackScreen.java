package net.longhaul.client.screen;

import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.longhaul.client.HaulTooltips;
import net.longhaul.client.PackKeys;
import net.longhaul.client.hud.LoadHud;
import net.longhaul.config.LongHaulConfig.LoadTier;
import net.longhaul.data.AttachmentStats;
import net.longhaul.item.Attachments;
import net.longhaul.menu.PackMenu;
import net.longhaul.net.AttachmentPayload;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.longhaul.pack.PackSystem;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The load from the side, with what it is doing to you. */
public class PackScreen extends AbstractContainerScreen<PackMenu> {
    private static final int TEXT = 0xFF404040;
    private static final int PANEL = 0xFFC6C6C6;
    private static final int LIGHT = 0xFFFFFFFF;
    private static final int SHADOW = 0xFF555555;
    private static final int SLOT = 0xFF8B8B8B;
    private static final int SLOT_DARK = 0xFF373737;
    private static final int INFO_X = 174;
    private static final int PORTRAIT_TOP = 18;
    private static final int PORTRAIT_BOTTOM = 120;

    private Button craft;
    private Button smelt;

    public PackScreen(PackMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, PackMenu.WIDTH, PackMenu.HEIGHT);
    }

    @Override
    protected void init() {
        super.init();
        // E is a lean key while loaded, so this is the way to armour and the crafting grid.
        addRenderableWidget(Button.builder(Component.translatable("button.longhaul.inventory"), button -> openInventory())
                .bounds(leftPos + INFO_X, topPos + 122, 66, 18).build());
        craft = addRenderableWidget(Button.builder(Component.translatable("button.longhaul.craft"), button -> use(AttachmentPayload.Action.CRAFT))
                .bounds(0, topPos + 144, 37, 12).build());
        smelt = addRenderableWidget(Button.builder(Component.translatable("button.longhaul.smelt"), button -> use(AttachmentPayload.Action.SMELT))
                .bounds(0, topPos + 144, 37, 12).build());
        placeButtons();
    }

    /** The game treats the frame, its attachments and the offhand as one block of slots, which covers the buttons between them. */
    @Override
    public Optional<GuiEventListener> getChildAt(double x, double y) {
        for (Button button : List.of(craft, smelt)) {
            if (button.isMouseOver(x, y)) {
                return Optional.of(button);
            }
        }
        return super.getChildAt(x, y);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        placeButtons();
    }

    /** A button for each thing on the frame that opens something, side by side under the slots. */
    private void placeButtons() {
        AttachmentStats fitted = Attachments.stats(minecraft.player);
        craft.setVisible(fitted.crafting());
        smelt.setVisible(fitted.smeltTicks() > 0);
        craft.setX(leftPos + PackMenu.FRAME_X);
        smelt.setX(leftPos + PackMenu.FRAME_X + (fitted.crafting() ? 39 : 0));
    }

    private static void use(AttachmentPayload.Action action) {
        ClientPlayNetworking.send(new AttachmentPayload(action));
    }

    private void openInventory() {
        LocalPlayer player = minecraft.player;
        player.closeContainer();
        minecraft.gui.setScreen(new InventoryScreen(player));
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (PackKeys.OPEN_PACK.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        int x = leftPos;
        int y = topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xFF000000);
        graphics.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, LIGHT);
        graphics.fill(x + 3, y + 3, x + imageWidth - 1, y + imageHeight - 1, SHADOW);
        graphics.fill(x + 3, y + 3, x + imageWidth - 3, y + imageHeight - 3, PANEL);

        for (Slot slot : menu.slots) {
            if (slot.isActive()) {
                int sx = x + slot.x;
                int sy = y + slot.y;
                graphics.fill(sx - 1, sy - 1, sx + 17, sy + 17, LIGHT);
                graphics.fill(sx - 1, sy - 1, sx + 16, sy + 16, SLOT_DARK);
                graphics.fill(sx, sy, sx + 16, sy + 16, SLOT);
            }
        }

        graphics.fill(x + 7, y + PORTRAIT_TOP, x + 80, y + PORTRAIT_BOTTOM, 0xFF000000);
        extractPortrait(graphics, x + 8, y + PORTRAIT_TOP + 1, x + 79, y + PORTRAIT_BOTTOM - 1);
    }

    /** The player from behind and a little to the side, so the load is in view. */
    private void extractPortrait(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1) {
        LocalPlayer player = minecraft.player;
        EntityRenderState state = minecraft.getEntityRenderDispatcher().getRenderer(player).createRenderState(player, 1);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        if (state instanceof LivingEntityRenderState living) {
            living.bodyRot = 35;
            living.yRot = 0;
            living.xRot = 0;
        }
        int layers = Math.max(PackLoad.of(player).height(), 4);
        // Back away from tall loads.
        float size = Math.min(38, 100F / (1.1F + Math.max(0.9F, layers * 0.165F)));
        graphics.entity(state, size, new Vector3f(0, 1.0F + Math.max(0, layers - 6) * 0.08F, 0),
                new Quaternionf().rotateZ((float) Math.PI), null, x0, y0, x1, y1);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics) {
        graphics.text(font, title, titleLabelX, titleLabelY, TEXT, false);

        LocalPlayer player = minecraft.player;
        PackLoad load = PackLoad.of(player);
        int y = PORTRAIT_TOP;
        graphics.text(font, Component.translatable("screen.longhaul.weight"), INFO_X, y, TEXT, false);
        graphics.text(font, HaulTooltips.number(load.weight()) + " / " + HaulTooltips.number(load.frame().rating()), INFO_X, y + 10, TEXT, false);
        bar(graphics, y + 20, load.ratio(), LoadHud.weightColor(load.ratio()));

        y += 30;
        graphics.text(font, Component.translatable("screen.longhaul.height", load.height(), PackSlots.capacity(player)), INFO_X, y, TEXT, false);

        y += 13;
        graphics.text(font, Component.translatable("screen.longhaul.stability", Math.round(load.stability() * 100)), INFO_X, y, TEXT, false);
        bar(graphics, y + 10, load.stability(), net.longhaul.client.hud.BalanceHud.color(1 - load.stability()));

        y += 20;
        LoadTier tier = PackSystem.tier(player);
        for (String effect : new String[] {
                tier.speed() < 0 ? "slow" : null,
                !tier.sprint() ? "no_sprint" : !tier.sprintUphill() ? "no_uphill" : null,
                tier.jump() <= -1 ? "no_jump" : tier.jump() < 0 ? "low_jump" : null,
                !tier.climb() ? "no_climb" : null}) {
            if (effect != null) {
                graphics.text(font, Component.translatable("screen.longhaul.effect." + effect, Math.round(-tier.speed() * 100)), INFO_X, y, 0xFF9A2A1E, false);
                y += 10;
            }
        }
    }

    private static void bar(GuiGraphicsExtractor graphics, int y, float amount, int color) {
        int width = 66;
        graphics.fill(INFO_X, y, INFO_X + width, y + 4, SLOT_DARK);
        graphics.fill(INFO_X + 1, y + 1, INFO_X + 1 + Math.round((width - 2) * Math.clamp(amount, 0F, 1F)), y + 3, color);
    }
}
