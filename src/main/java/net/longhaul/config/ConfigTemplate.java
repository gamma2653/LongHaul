package net.longhaul.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import net.longhaul.balance.BalanceModel;
import net.longhaul.data.FrameStats;

/** Writes a complete config file. Codecs leave out fields that hold their default, which makes a poor starting point to edit. */
final class ConfigTemplate {
    private ConfigTemplate() {
    }

    static JsonElement write(LongHaulConfig c) {
        JsonObject root = new JsonObject();
        root.addProperty("block_main_inventory", c.blockMainInventory());
        root.add("no_frame", FrameStats.CODEC.encodeStart(JsonOps.INSTANCE, c.noFrame()).getOrThrow());

        JsonArray tiers = new JsonArray();
        for (LongHaulConfig.LoadTier t : c.loadTiers()) {
            JsonObject o = new JsonObject();
            o.addProperty("above", t.above());
            o.addProperty("speed", t.speed());
            o.addProperty("jump_height", t.jump());
            o.addProperty("fall_damage", t.fallDamage());
            o.addProperty("can_sprint", t.sprint());
            o.addProperty("can_sprint_uphill", t.sprintUphill());
            o.addProperty("can_climb", t.climb());
            tiers.add(o);
        }
        root.add("load_tiers", tiers);

        BalanceModel.Params b = c.balance();
        JsonObject balance = new JsonObject();
        balance.addProperty("topple", b.topple());
        balance.addProperty("grip", b.grip());
        balance.addProperty("steady", b.steady());
        balance.addProperty("damping", b.damping());
        balance.addProperty("slope", b.slope());
        balance.addProperty("turn", b.turn());
        balance.addProperty("sway", b.sway());
        balance.addProperty("water", b.water());
        balance.addProperty("lean", b.lean());
        balance.addProperty("hit", b.hit());
        balance.addProperty("auto_steady", b.autoSteady());
        root.add("balance", balance);

        JsonObject stumble = new JsonObject();
        stumble.addProperty("min_slots", c.stumble().minSlots());
        stumble.addProperty("max_slots", c.stumble().maxSlots());
        stumble.addProperty("fragile_break_chance", c.stumble().fragileBreakChance());
        stumble.addProperty("grace_ticks", c.stumble().graceTicks());
        root.add("stumble", stumble);
        root.addProperty("seconds_per_redstone", c.secondsPerRedstone());
        root.addProperty("road", c.road());

        JsonArray ranks = new JsonArray();
        for (LongHaulConfig.Rank r : c.ranks()) {
            JsonObject o = new JsonObject();
            o.addProperty("deliveries", r.deliveries());
            o.addProperty("rating", r.rating());
            o.addProperty("stability", r.stability());
            ranks.add(o);
        }
        root.add("ranks", ranks);

        JsonObject territory = new JsonObject();
        territory.addProperty("enabled", c.territory().enabled());
        territory.addProperty("radius_chunks", c.territory().radius());
        JsonArray allowances = new JsonArray();
        for (LongHaulConfig.Allowance a : c.territory().tiers()) {
            JsonObject o = new JsonObject();
            o.addProperty("standing", a.standing());
            o.addProperty("blocks", a.blocks());
            allowances.add(o);
        }
        territory.add("tiers", allowances);
        root.add("territory", territory);

        JsonObject camps = new JsonObject();
        camps.addProperty("safe_radius", c.camps().safeRadius());
        JsonArray growth = new JsonArray();
        c.camps().growth().forEach(growth::add);
        camps.add("growth", growth);
        camps.addProperty("stew_food", c.camps().stewFood());
        camps.addProperty("stew_saturation", c.camps().stewSaturation());
        camps.addProperty("stew_per_day", c.camps().stewPerDay());
        root.add("camps", camps);
        root.addProperty("map_radius_chunks", c.mapRadius());
        root.add("exposure", c.exposure().write());

        JsonObject campKit = new JsonObject();
        campKit.addProperty("clearance", c.campKit().clearance());
        campKit.addProperty("other_dimensions", c.campKit().otherDimensions());
        root.add("camp_kit", campKit);
        root.add("keepers", c.keepers().template());
        root.add("boats", c.boats().write());
        root.add("animals", c.animals().write());
        root.add("raiders", c.raiders().write());
        return root;
    }
}
