package net.longhaul.camp;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.longhaul.LongHaul;
import net.minecraft.world.entity.player.Player;

/** What a player has eaten from camps' stew pots today, by outpost id. */
public record Meals(long day, Map<String, Integer> bowls) {
    private static final Codec<Meals> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("day").forGetter(Meals::day),
            Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("bowls", Map.of()).forGetter(Meals::bowls)
    ).apply(i, Meals::new));
    private static final AttachmentType<Meals> TYPE = AttachmentRegistry.create(LongHaul.id("meals"), b -> b.persistent(CODEC).copyOnDeath());
    private static final int DAY = 24000;

    public static void init() {
        // Loads the class, which registers the type.
    }

    private static Meals today(Player player) {
        long day = Math.floorDiv(player.level().getOverworldClockTime(), (long) DAY);
        Meals meals = player.getAttached(TYPE);
        return meals != null && meals.day == day ? meals : new Meals(day, Map.of());
    }

    public static int eaten(Player player, int camp) {
        return today(player).bowls.getOrDefault(String.valueOf(camp), 0);
    }

    static void eat(Player player, int camp) {
        Meals today = today(player);
        Map<String, Integer> bowls = new HashMap<>(today.bowls);
        bowls.merge(String.valueOf(camp), 1, Integer::sum);
        player.setAttached(TYPE, new Meals(today.day, Map.copyOf(bowls)));
    }

    /** Fills a bowl for somebody at a camp, unless they've had their share or aren't hungry. Returns what to tell them. */
    public static String serve(Player player, int camp, int food, float saturation, int perDay) {
        if (!player.getFoodData().needsFood()) {
            return "message.longhaul.stew_full";
        }
        if (eaten(player, camp) >= perDay) {
            return "message.longhaul.stew_eaten";
        }
        eat(player, camp);
        player.getFoodData().eat(food, saturation);
        return SERVED;
    }

    public static final String SERVED = "message.longhaul.stew_served";
}
