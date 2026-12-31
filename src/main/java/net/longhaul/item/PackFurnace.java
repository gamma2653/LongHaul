package net.longhaul.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.longhaul.road.Deliveries;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.providers.number.floats.ResolvableFloat;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

/**
 * The small furnace on a worn frame, opened up. What is in it is kept on the attachment as a {@link State}, and
 * written back after every change. If somebody else changed that in the meantime, this one no longer counts.
 */
public final class PackFurnace implements Container, ContainerData {
    private static final int INPUT = 0;
    private static final int FUEL = 1;
    private static final int RESULT = 2;
    private static final int SIZE = 3;
    private static final int STANDARD_TICKS = 200;
    /** Fuels ask which block they burn in, because some blocks burn them faster. */
    private static final ContextKeySet BURNING = new ContextKeySet.Builder().required(LootContextParams.BLOCK_STATE).build();
    private static final RecipeManager.CachedCheck<SingleRecipeInput, SmeltingRecipe> RECIPES = RecipeManager.createCheck(RecipeType.SMELTING);

    /**
     * @param lit        ticks of fire left
     * @param litTotal   ticks of fire the last fuel gave
     * @param cooked     ticks the input has been cooking
     * @param speed      how fast the fuel cooks
     * @param experience earned by what is in the result slot
     */
    public record State(ItemContainerContents items, int lit, int litTotal, int cooked, float speed, float experience) {
        public static final State EMPTY = new State(ItemContainerContents.EMPTY, 0, 0, 0, 1, 0);
        public static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
                ItemContainerContents.CODEC.optionalFieldOf("items", ItemContainerContents.EMPTY).forGetter(State::items),
                Codec.INT.optionalFieldOf("lit", 0).forGetter(State::lit),
                Codec.INT.optionalFieldOf("lit_total", 0).forGetter(State::litTotal),
                Codec.INT.optionalFieldOf("cooked", 0).forGetter(State::cooked),
                Codec.FLOAT.optionalFieldOf("speed", 1F).forGetter(State::speed),
                Codec.FLOAT.optionalFieldOf("experience", 0F).forGetter(State::experience)
        ).apply(i, State::new));
    }

    private final ServerPlayer player;
    private final NonNullList<ItemStack> items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
    private State saved;
    private int lit;
    private int litTotal;
    private int cooked;
    private int total = STANDARD_TICKS;
    private float speed;
    private float experience;
    private int results;

    private PackFurnace(ServerPlayer player, State state) {
        this.player = player;
        saved = state;
        state.items.copyInto(items);
        lit = state.lit;
        litTotal = state.litTotal;
        cooked = state.cooked;
        speed = state.speed;
        experience = state.experience;
        results = items.get(RESULT).getCount();
        findRecipe().ifPresent(recipe -> total = time(recipe));
    }

    /** The furnace on the player's back, or null if there is none. */
    public static PackFurnace of(ServerPlayer player) {
        int slot = slot(player);
        return slot < 0 ? null : new PackFurnace(player, state(player, slot));
    }

    private static int slot(ServerPlayer player) {
        return Attachments.find(player, stats -> stats.smeltTicks() > 0);
    }

    private static State state(ServerPlayer player, int slot) {
        return Attachments.at(player.getItemBySlot(EquipmentSlot.CHEST), slot).getOrDefault(ModItems.FURNACE, State.EMPTY);
    }

    /** Burns and cooks for a while. Standing still, it is banked: nothing burns down and nothing cools. */
    public void cook(int ticks) {
        for (int i = 0; i < ticks; i++) {
            if (!step()) {
                break;
            }
        }
        setChanged();
    }

    /** The same rules as a furnace. Returns false once there is nothing left to do. */
    private boolean step() {
        if (lit == 0 && (items.get(INPUT).isEmpty() || items.get(FUEL).isEmpty())) {
            boolean cooling = cooked > 0;
            cooked = Math.max(0, cooked - 2);
            return cooling;
        }
        if (lit > 0) {
            lit--;
        }
        RecipeHolder<SmeltingRecipe> recipe = findRecipe().orElse(null);
        ItemStack result = recipe == null ? ItemStack.EMPTY : recipe.value().assemble(new SingleRecipeInput(items.get(INPUT)));
        if (result.isEmpty() || !fits(result)) {
            cooked = 0;
            return lit > 0;
        }
        if (lit == 0 && !light()) {
            cooked = Math.max(0, cooked - 2);
            return cooked > 0;
        }
        total = time(recipe);
        if (++cooked >= total) {
            cooked = 0;
            items.get(INPUT).shrink(1);
            if (items.get(RESULT).isEmpty()) {
                items.set(RESULT, result.copy());
            } else {
                items.get(RESULT).grow(result.getCount());
            }
            results = items.get(RESULT).getCount();
            experience += recipe.value().experience();
        }
        return true;
    }

    private Optional<RecipeHolder<SmeltingRecipe>> findRecipe() {
        return items.get(INPUT).isEmpty() ? Optional.empty() : RECIPES.getRecipeFor(new SingleRecipeInput(items.get(INPUT)), player.level());
    }

    private int time(RecipeHolder<SmeltingRecipe> recipe) {
        int slot = slot(player);
        int ticks = slot < 0 ? STANDARD_TICKS : Attachments.stats(player, Attachments.at(player.getItemBySlot(EquipmentSlot.CHEST), slot)).smeltTicks();
        return Math.max(1, Mth.ceil(recipe.value().cookingTime() * (ticks / (float) STANDARD_TICKS) / (speed > 0 ? speed : 1)));
    }

    private boolean fits(ItemStack result) {
        ItemStack there = items.get(RESULT);
        return there.isEmpty() || ItemStack.isSameItemSameComponents(there, result) && there.getCount() + result.getCount() <= result.getMaxStackSize();
    }

    private boolean light() {
        ItemStack fuel = items.get(FUEL);
        if (fuel.isEmpty()) {
            return false;
        }
        ServerLevel level = player.level();
        LootContext context = new LootContext.Builder(new LootParams.Builder(level)
                .withParameter(LootContextParams.BLOCK_STATE, Blocks.FURNACE.defaultBlockState()).create(BURNING)).create(Optional.empty());
        int burns = ResolvableInt.getFromItem(fuel, DataComponents.COOKING_FUEL, CookingFuel::burnTime, context, 0);
        if (burns <= 0) {
            return false;
        }
        speed = ResolvableFloat.getFromItem(fuel, DataComponents.COOKING_FUEL, CookingFuel::speedMultiplier, context, 1);
        lit = burns;
        litTotal = burns;
        ItemStackTemplate left = fuel.getItem().getCraftingRemainder();
        fuel.shrink(1);
        if (left != null) {
            if (fuel.isEmpty()) {
                items.set(FUEL, left.create());
            } else {
                Deliveries.give(player, left.create());
            }
        }
        return true;
    }

    // Slots

    @Override
    public int getContainerSize() {
        return SIZE;
    }

    @Override
    public boolean isEmpty() {
        return items.stream().allMatch(ItemStack::isEmpty);
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int count) {
        ItemStack out = ContainerHelper.removeItem(items, slot, count);
        setChanged();
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        boolean same = !stack.isEmpty() && ItemStack.isSameItemSameComponents(items.get(slot), stack);
        items.set(slot, stack);
        if (slot == INPUT && !same) {
            cooked = 0;
            findRecipe().ifPresent(recipe -> total = time(recipe));
        }
        setChanged();
    }

    /** Writes it back to the attachment, and pays out for results that were taken. */
    @Override
    public void setChanged() {
        if (!stillValid(player)) {
            return;
        }
        int left = items.get(RESULT).getCount();
        if (left < results) {
            float earned = experience * (results - left) / results;
            experience = left == 0 ? 0 : experience - earned;
            int whole = Mth.floor(earned);
            ExperienceOrb.award(player.level(), player.position(), whole + (player.getRandom().nextFloat() < earned - whole ? 1 : 0));
        }
        results = left;
        State now = new State(ItemContainerContents.fromItems(items), lit, litTotal, cooked, speed, experience);
        if (!now.equals(saved)) {
            ItemStack frame = player.getItemBySlot(EquipmentSlot.CHEST);
            int slot = slot(player);
            ItemStack attachment = Attachments.at(frame, slot);
            if (now.equals(State.EMPTY)) {
                attachment.remove(ModItems.FURNACE);
            } else {
                attachment.set(ModItems.FURNACE, now);
            }
            Attachments.set(frame, slot, attachment);
            saved = now;
        }
    }

    @Override
    public boolean stillValid(Player viewer) {
        int slot = slot(player);
        return viewer == player && slot >= 0 && state(player, slot).equals(saved);
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }

    // Progress, numbered as in a vanilla furnace

    @Override
    public int get(int id) {
        return switch (id) {
            case 0 -> lit;
            case 1 -> litTotal;
            case 2 -> cooked;
            default -> total;
        };
    }

    @Override
    public void set(int id, int value) {
        // Only the server's side of the screen is backed by this, and nothing sets it there.
    }

    @Override
    public int getCount() {
        return 4;
    }
}
