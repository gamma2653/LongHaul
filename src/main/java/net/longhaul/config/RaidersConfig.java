package net.longhaul.config;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * Raiders who camp beside the road and want what's on your back.
 *
 * @param chance          how many of the legs with room for a camp have one. About one in four has no room
 * @param firstLeg        the first delivery that can lead past one
 * @param detour          how much harder than the road the way round may be, 0.25 is a quarter. With none that good there is no camp
 * @param smallest        raiders in the smallest camp
 * @param largest         and in the largest
 * @param sight           how far they notice an ordinary walker, in blocks. See {@link net.longhaul.raider.Noticing}
 * @param patienceSeconds how long they wait for an answer
 * @param tollShare       toll, as a share of what an order over the same way would pay
 * @param tollLeast       never less than this many emeralds
 * @param passMinutes     how long they leave somebody alone who paid, or was robbed
 * @param quietDays       how long a beaten camp stays empty
 * @param snatchDamage    of the hit that takes something
 * @param fightDamage     of a hit by one of them once you've started a fight
 * @param orderBonus      extra pay for orders that lead past a camp
 * @param standing        with the outposts at both ends, for beating a camp
 */
public record RaidersConfig(boolean enabled, float chance, int firstLeg, float detour, int smallest, int largest, float sight, int patienceSeconds,
                            float tollShare, int tollLeast, int passMinutes, float quietDays, float snatchDamage, float fightDamage,
                            float orderBonus, int standing) {
    public static final RaidersConfig DEFAULT = new RaidersConfig(true, 0.45F, 5, 0.25F, 3, 5, 32, 8, 0.5F, 4, 20, 7, 1, 3, 0.25F, 5);
    public static final Codec<RaidersConfig> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("enabled", DEFAULT.enabled).forGetter(RaidersConfig::enabled),
            Codec.floatRange(0, 1).optionalFieldOf("chance", DEFAULT.chance).forGetter(RaidersConfig::chance),
            Codec.intRange(1, 1000).optionalFieldOf("first_leg", DEFAULT.firstLeg).forGetter(RaidersConfig::firstLeg),
            Codec.floatRange(0, 10).optionalFieldOf("detour", DEFAULT.detour).forGetter(RaidersConfig::detour),
            Codec.intRange(1, 12).optionalFieldOf("smallest", DEFAULT.smallest).forGetter(RaidersConfig::smallest),
            Codec.intRange(1, 12).optionalFieldOf("largest", DEFAULT.largest).forGetter(RaidersConfig::largest),
            Codec.floatRange(0, 64).optionalFieldOf("sight", DEFAULT.sight).forGetter(RaidersConfig::sight),
            Codec.intRange(1, 120).optionalFieldOf("patience_seconds", DEFAULT.patienceSeconds).forGetter(RaidersConfig::patienceSeconds),
            Codec.floatRange(0, 10).optionalFieldOf("toll_share", DEFAULT.tollShare).forGetter(RaidersConfig::tollShare),
            Codec.intRange(0, 1000).optionalFieldOf("toll_least", DEFAULT.tollLeast).forGetter(RaidersConfig::tollLeast),
            Codec.intRange(0, 100_000).optionalFieldOf("pass_minutes", DEFAULT.passMinutes).forGetter(RaidersConfig::passMinutes),
            Codec.floatRange(0, 1000).optionalFieldOf("quiet_days", DEFAULT.quietDays).forGetter(RaidersConfig::quietDays),
            Codec.floatRange(0, 100).optionalFieldOf("snatch_damage", DEFAULT.snatchDamage).forGetter(RaidersConfig::snatchDamage),
            Codec.floatRange(0, 100).optionalFieldOf("fight_damage", DEFAULT.fightDamage).forGetter(RaidersConfig::fightDamage),
            Codec.floatRange(0, 10).optionalFieldOf("order_bonus", DEFAULT.orderBonus).forGetter(RaidersConfig::orderBonus),
            Codec.intRange(0, 1000).optionalFieldOf("standing", DEFAULT.standing).forGetter(RaidersConfig::standing)
    ).apply(i, RaidersConfig::new));

    JsonObject write() {
        JsonObject json = new JsonObject();
        json.addProperty("enabled", enabled);
        json.addProperty("chance", chance);
        json.addProperty("first_leg", firstLeg);
        json.addProperty("detour", detour);
        json.addProperty("smallest", smallest);
        json.addProperty("largest", largest);
        json.addProperty("sight", sight);
        json.addProperty("patience_seconds", patienceSeconds);
        json.addProperty("toll_share", tollShare);
        json.addProperty("toll_least", tollLeast);
        json.addProperty("pass_minutes", passMinutes);
        json.addProperty("quiet_days", quietDays);
        json.addProperty("snatch_damage", snatchDamage);
        json.addProperty("fight_damage", fightDamage);
        json.addProperty("order_bonus", orderBonus);
        json.addProperty("standing", standing);
        return json;
    }

    public long quietTicks() {
        return (long) (quietDays * 24000);
    }

    public long passTicks() {
        return passMinutes * 1200L;
    }
}
