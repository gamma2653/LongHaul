package net.longhaul.keeper;

import com.mojang.serialization.Codec;
import java.util.Locale;
import java.util.Optional;
import net.longhaul.config.Keepers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;

/**
 * What keepers can do with the things left with them, and how far they have got. Progress is worked out from the game
 * time when somebody asks, so nothing has to be loaded or ticking meanwhile.
 */
public final class Minding {
    /** How far a camp must have grown before its keeper cooks faster and grows things. */
    public static final int GROWN = 1;

    public enum Kind {
        SMELTING, COOKING, GROWING;

        static final Codec<Kind> CODEC = Codec.STRING.xmap(s -> valueOf(s.toUpperCase(Locale.ROOT)), k -> k.name().toLowerCase(Locale.ROOT));
    }

    /**
     * What will be done with a stack.
     *
     * @param result what each item of it becomes
     * @param ticks  how long each item takes
     */
    public record Plan(Kind kind, ItemStackTemplate result, int ticks) {
    }

    private Minding() {
    }

    // Arithmetic

    /** How many items of a stack are finished by now, whether or not they have been collected. */
    public static int done(int count, long started, int ticks, long now) {
        return (int) Math.clamp((now - started) / Math.max(1, ticks), 0L, (long) count);
    }

    /** How many finished items are waiting to be collected. */
    public static int ready(int count, long started, int ticks, int taken, long now) {
        return Math.max(0, done(count, started, ticks, now) - taken);
    }

    /** How long one item takes on the fire. */
    public static int ticks(Kind kind, Keepers config, int stage) {
        if (kind == Kind.SMELTING) {
            return config.smeltTicks();
        }
        return stage < GROWN ? config.cookTicks() : Math.max(1, Math.round(config.cookTicks() / config.smokerSpeed()));
    }

    public static boolean canGrow(int stage) {
        return stage >= GROWN;
    }

    // Rules

    /** What the keeper of a camp this far grown makes of a stack put on the fire, or in the ground. Empty if nothing. */
    public static Optional<Plan> plan(ServerLevel level, ItemStack stack, boolean ground, int stage, Keepers config) {
        if (stack.isEmpty()) {
            return Optional.empty();
        }
        if (ground) {
            Growing growing = canGrow(stage) ? Growing.of(stack) : null;
            return Optional.ofNullable(growing).map(g ->
                    new Plan(Kind.GROWING, new ItemStackTemplate(BuiltInRegistries.ITEM.getValue(g.crop()), g.yield()), g.ticks()));
        }
        Optional<ItemStack> cooked = cook(level, RecipeType.SMOKING, stack).or(() -> cook(level, RecipeType.CAMPFIRE_COOKING, stack));
        if (cooked.isPresent()) {
            return cooked.map(result -> plan(Kind.COOKING, result, stage, config));
        }
        return stack.has(DataComponents.FOOD) ? Optional.empty()
                : cook(level, RecipeType.SMELTING, stack).map(result -> plan(Kind.SMELTING, result, stage, config));
    }

    private static Plan plan(Kind kind, ItemStack result, int stage, Keepers config) {
        return new Plan(kind, ItemStackTemplate.fromNonEmptyStack(result), ticks(kind, config, stage));
    }

    private static <T extends AbstractCookingRecipe> Optional<ItemStack> cook(ServerLevel level, RecipeType<T> type, ItemStack stack) {
        SingleRecipeInput input = new SingleRecipeInput(stack);
        return level.recipeAccess().getRecipeFor(type, input, level).map(r -> r.value().assemble(input)).filter(result -> !result.isEmpty());
    }
}
