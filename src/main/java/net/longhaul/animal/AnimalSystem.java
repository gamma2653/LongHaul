package net.longhaul.animal;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.longhaul.LongHaul;
import net.longhaul.balance.BalanceModel;
import net.longhaul.balance.Stumble;
import net.longhaul.balance.Terrain;
import net.longhaul.config.AnimalsConfig;
import net.longhaul.config.ExposureConfig;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.data.AnimalStats;
import net.longhaul.data.Settings;
import net.longhaul.item.ModItems;
import net.longhaul.pack.Exposure;
import net.longhaul.pack.ModSounds;
import net.longhaul.pack.PackAttachments;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Outposts;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.decoration.LeashFenceKnotEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Animals that carry: weight slows them, a lopsided or badly shaken load goes over the side, and they work on food.
 *
 * <p>An animal's load only sways while somebody leads or rides it. Nothing happens to one that was left to graze. Its cargo
 * stays in the vanilla chests, and its speed is a vanilla attribute, so a rider's client moves it as it should.
 */
public final class AnimalSystem {
    public static final AttachmentType<AnimalLoad> LOAD = AttachmentRegistry.create(LongHaul.id("animal_load"),
            b -> b.syncWith(AnimalLoad.STREAM_CODEC, AttachmentSyncPredicate.all()));
    /** The game time until which an animal is fed. */
    private static final AttachmentType<Long> FED = AttachmentRegistry.create(LongHaul.id("fed"), b -> b.persistent(Codec.LONG));

    private static final class Carrier {
        final BalanceModel.State state = new BalanceModel.State();
        Vec3 lastPos;
        float lastYaw;
        float noise;
        float noiseTarget;
        int grace;
        int soaked;
        /** Whether somebody has heard that it's hungry. */
        boolean toldHungry;
        /** The animal's own age when it was last seen to. */
        int lastTick = -1;
        /** Whether it may still show or feel a load. */
        boolean working;
    }

    private static final Identifier MODIFIER = LongHaul.id("load");
    private static final int SECOND = 20;
    private static final int PUBLISH_INTERVAL = 5;
    private static final double TELEPORT = 2;
    private static final float ON_ROAD = 0.4F;
    /** How near a camp's keeper an animal must be hitched for them to see to it. */
    private static final int CAMP = 14;

    private static final Map<AbstractHorse, Carrier> CARRIERS = new IdentityHashMap<>();

    private AnimalSystem() {
    }

    public static void init() {
        Tack.init();
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity instanceof AbstractHorse animal) {
                CARRIERS.put(animal, new Carrier());
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
            if (entity instanceof AbstractHorse animal) {
                CARRIERS.remove(animal);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> CARRIERS.clear());
        ServerTickEvents.END_SERVER_TICK.register(server -> List.copyOf(CARRIERS.keySet()).forEach(AnimalSystem::tick));
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (entity instanceof AbstractHorse animal && taken > 0 && stats(animal) != null) {
                Burden burden = Burden.of(animal, stats(animal));
                float shove = Settings.server().config().balance().hit() * Math.min(1 + taken / 4, 3) * Math.min(0.3F + burden.instability(), 1)
                        * (1 - burden.tack().footing());
                push(animal, animal.getRandom().nextBoolean() ? shove : -shove);
            }
        });
    }

    /** What this kind of animal can carry, or null if it doesn't. */
    static AnimalStats stats(AbstractHorse animal) {
        return Settings.server().animal(animal.getType());
    }

    private static Carrier carrier(AbstractHorse animal) {
        return CARRIERS.computeIfAbsent(animal, a -> new Carrier());
    }

    public static float balance(AbstractHorse animal) {
        return carrier(animal).state.balance;
    }

    public static void push(AbstractHorse animal, float velocity) {
        carrier(animal).state.velocity += velocity;
    }

    /** Whoever rides or leads this animal, or null. */
    public static ServerPlayer handler(AbstractHorse animal) {
        for (Entity passenger : animal.getPassengers()) {
            if (passenger instanceof ServerPlayer rider) {
                return rider;
            }
        }
        return animal.getLeashHolder() instanceof ServerPlayer leader ? leader : null;
    }

    public static void tick(AbstractHorse animal) {
        if (!animal.isAlive()) {
            return;
        }
        AnimalStats stats = stats(animal);
        Carrier c = carrier(animal);
        if (stats == null) {
            release(animal, c);
            return;
        }
        // Where the land stands still, so does the animal: it doesn't age, and nothing happens to its load.
        if (animal.tickCount == c.lastTick) {
            return;
        }
        c.lastTick = animal.tickCount;
        c.working = true;
        ServerPlayer handler = handler(animal);
        boolean due = (animal.tickCount + animal.getId()) % PUBLISH_INTERVAL == 0;
        // Most animals in the world carry nothing and belong to nobody.
        if (handler == null && !due) {
            c.state.reset();
            c.lastPos = null;
            return;
        }
        Burden burden = Burden.of(animal, stats);
        if (due) {
            if (burden.weight() > 0) {
                live(animal, c, burden, handler);
            }
            LongHaulConfig.LoadTier tier = Settings.server().config().tierFor(burden.ratio());
            apply(animal, Attributes.MOVEMENT_SPEED, tier.speed());
            // Never so little that it can't get up a step.
            apply(animal, Attributes.JUMP_STRENGTH, Math.sqrt(1 + Math.max(tier.jump(), -0.5F)) - 1);
            publish(animal, burden);
        }
        balance(animal, c, burden, handler);
    }

    /** Its kind no longer carries anything, after a reload: it goes back to how it is in vanilla. */
    private static void release(AbstractHorse animal, Carrier c) {
        if (!c.working) {
            return;
        }
        c.working = false;
        c.state.reset();
        c.lastPos = null;
        apply(animal, Attributes.MOVEMENT_SPEED, 0);
        apply(animal, Attributes.JUMP_STRENGTH, 0);
        animal.removeAttached(LOAD);
        animal.removeAttached(PackAttachments.BALANCE);
    }

    // Food and rain

    /** Once every few ticks for an animal with a load. */
    private static void live(AbstractHorse animal, Carrier c, Burden burden, ServerPlayer handler) {
        ServerLevel level = (ServerLevel) animal.level();
        if (!animal.hasAttached(FED)) {
            feed(animal, false);
        }
        if (isHungry(animal) && isSeenTo(level, animal)) {
            feed(animal, true);
        }
        if (!isHungry(animal)) {
            c.toldHungry = false;
        } else if (!c.toldHungry && handler != null) {
            tell(handler, Component.translatable("message.longhaul.animal_hungry", animal.getDisplayName()));
            c.toldHungry = true;
        }

        ExposureConfig exposure = Settings.server().config().exposure();
        if (level.isRaining() && !burden.tack().covers() && exposure.rainWear() > 0
                && level.isRainingAt(BlockPos.containing(animal.getEyePosition())) && Exposure.isExposed(Burden.chests(animal))) {
            c.soaked += PUBLISH_INTERVAL;
            if (c.soaked >= exposure.rainSeconds() * SECOND) {
                c.soaked = 0;
                Exposure.wet(Burden.chests(animal), exposure.rainWear());
                if (handler != null) {
                    tell(handler, Component.translatable("message.longhaul.animal_wet", animal.getDisplayName()));
                }
            }
        }
        if (handler != null && burden.cargo() > 0) {
            Deliveries.award(handler, "pack_animal");
        }
    }

    /** Weight in an animal's chests, 0 for one that isn't a pack animal. */
    public static float cargo(AbstractHorse animal) {
        return stats(animal) == null ? 0 : Burden.of(animal, stats(animal)).cargo();
    }

    /** Spray and the like. Returns whether anything was worn. Never for one that isn't a pack animal. */
    public static boolean wet(AbstractHorse animal, int amount) {
        return stats(animal) != null && !Tack.stats(animal).covers() && Exposure.wet(Burden.chests(animal), amount);
    }

    /** Keepers feed what is hitched at their camp. */
    private static boolean isSeenTo(ServerLevel level, AbstractHorse animal) {
        return animal.getLeashHolder() instanceof LeashFenceKnotEntity && level.dimension() == Level.OVERWORLD
                && Outposts.get(level.getServer()).campWithin(animal.blockPosition(), CAMP) != null;
    }

    private static long fedFor(AbstractHorse animal) {
        return animal.getAttachedOrElse(FED, Long.MAX_VALUE) - animal.level().getGameTime();
    }

    private static int fedTicks() {
        return Settings.server().config().animals().fedMinutes() * 60 * SECOND;
    }

    /** One that was never put to work isn't. */
    public static boolean isHungry(AbstractHorse animal) {
        return fedTicks() > 0 && fedFor(animal) <= 0;
    }

    /** Whether it would eat this for the sake of work: from when half of its last feed is used up. */
    public static boolean wants(AbstractHorse animal, ItemStack food) {
        return !animal.level().isClientSide() && animal.isTamed() && !animal.isBaby() && animal.isFood(food) && stats(animal) != null
                && fedTicks() > 0 && fedFor(animal) < fedTicks() / 2;
    }

    public static void feed(AbstractHorse animal, boolean loudly) {
        if (animal.level().isClientSide() || stats(animal) == null) {
            return;
        }
        setFedUntil(animal, animal.level().getGameTime() + fedTicks());
        if (loudly) {
            animal.level().playSound(null, animal, SoundEvents.HORSE_EAT, SoundSource.NEUTRAL, 1, 1);
        }
    }

    /** The game time from which it is hungry. */
    public static void setFedUntil(AbstractHorse animal, long time) {
        animal.setAttached(FED, time);
    }

    // Balance

    private static void balance(AbstractHorse animal, Carrier c, Burden burden, ServerPlayer handler) {
        Vec3 pos = animal.position();
        Vec3 moved = c.lastPos == null ? Vec3.ZERO : pos.subtract(c.lastPos);
        float turn = c.lastPos == null ? 0 : Mth.wrapDegrees(animal.getYRot() - c.lastYaw);
        c.lastPos = pos;
        c.lastYaw = animal.getYRot();

        LongHaulConfig config = Settings.server().config();
        if (handler == null || burden.cargo() <= 0 || animal.isPassenger() || moved.lengthSqr() > TELEPORT * TELEPORT) {
            c.state.reset();
        } else if (c.grace > 0) {
            c.grace--;
            c.state.reset();
        } else {
            if (animal.tickCount % SECOND == 0) {
                c.noiseTarget = animal.getRandom().nextFloat() * 2 - 1;
            }
            c.noise += (c.noiseTarget - c.noise) * 0.08F;
            float road = ModBlocks.onRoad(animal) ? ON_ROAD : 1;
            float speed = (float) moved.horizontalDistance();
            float slope = animal.onGround() ? Terrain.sideSlope(animal) * road : 0;
            float water = animal.isInWater() ? Math.min(0.3F + speed * 3, 1) : 0;
            AnimalsConfig rules = config.animals();
            BalanceModel.step(c.state, AnimalBalance.input(burden.instability(), burden.tilt(rules), burden.ratio(), slope, burden.footing(), speed, turn, water,
                    c.noise * road, power(animal, burden, Math.abs(c.state.balance) > 0.05F), rules), config.balance());
            if (c.state.fallen()) {
                float side = Math.signum(c.state.balance);
                c.state.reset();
                c.grace = config.stumble().graceTicks();
                spill(animal, handler, side);
            }
        }
        int step = Math.round(c.state.balance * PackAttachments.BALANCE_STEPS);
        if (animal.getAttachedOrElse(PackAttachments.BALANCE, 0) != step) {
            animal.setAttached(PackAttachments.BALANCE, step);
        }
    }

    /** The redstone harness: like the frame, it burns redstone only while there's something to put right. The dust is in the chests. */
    private static float power(AbstractHorse animal, Burden burden, boolean working) {
        if (burden.tack().autoSteady() == 0 || !working) {
            return 0;
        }
        ItemStack harness = Tack.of(animal).stream().filter(s -> Settings.server().tack(s.getItem()).autoSteady() > 0).findFirst().orElse(ItemStack.EMPTY);
        int charge = harness.getOrDefault(ModItems.CHARGE, 0);
        if (charge <= 0) {
            Container chests = Burden.chests(animal);
            int dust = -1;
            for (int slot = 0; slot < chests.getContainerSize() && dust < 0; slot++) {
                dust = chests.getItem(slot).is(Items.REDSTONE) ? slot : -1;
            }
            if (dust < 0) {
                return 0;
            }
            chests.removeItem(dust, 1);
            harness.set(ModItems.CHARGE, Settings.server().config().secondsPerRedstone());
        } else if (animal.tickCount % SECOND == 0) {
            harness.set(ModItems.CHARGE, charge - 1);
        }
        return burden.tack().autoSteady();
    }

    /** Loses some of the load: first from the side it leans to, then from the top. Returns how many slots were emptied. */
    public static int spill(AbstractHorse animal, ServerPlayer handler, float side) {
        LongHaulConfig.Stumble rules = Settings.server().config().stumble();
        int slots = Mth.nextInt(animal.getRandom(), rules.minSlots(), Math.max(rules.minSlots(), rules.maxSlots()));
        Container chests = Burden.chests(animal);
        List<Integer> order = new ArrayList<>();
        for (int row : new int[] {side < 0 ? Burden.LEFT : Burden.RIGHT, Burden.TOP}) {
            for (int slot = chests.getContainerSize() - 1; slot >= 0; slot--) {
                if (Burden.row(chests, slot) == row && !chests.getItem(slot).isEmpty()) {
                    order.add(slot);
                }
            }
        }
        int broken = 0;
        List<Integer> lost = order.subList(0, Math.min(slots, order.size()));
        for (int slot : lost) {
            broken += Stumble.throwOff(animal, chests.removeItemNoUpdate(slot), side, rules);
        }
        if (lost.isEmpty()) {
            return 0;
        }
        chests.setChanged();
        animal.level().playSound(null, animal, ModSounds.TUMBLE, SoundSource.NEUTRAL, 1, 0.9F);
        if (handler != null) {
            tell(handler, broken > 0 ? Component.translatable("message.longhaul.animal_spill_broken", animal.getDisplayName(), broken)
                    : Component.translatable("message.longhaul.animal_spill", animal.getDisplayName()));
        }
        publish(animal);
        return lost.size();
    }

    private static void tell(ServerPlayer player, Component message) {
        if (player.connection != null) {
            player.sendOverlayMessage(message);
        }
    }

    // What others see

    private static void apply(AbstractHorse animal, Holder<Attribute> attribute, double amount) {
        AttributeInstance instance = animal.getAttribute(attribute);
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

    static void publish(AbstractHorse animal) {
        AnimalStats stats = stats(animal);
        if (stats != null) {
            publish(animal, Burden.of(animal, stats));
        }
    }

    private static void publish(AbstractHorse animal, Burden burden) {
        Container chests = Burden.chests(animal);
        AnimalLoad old = animal.getAttached(LOAD);
        // A horse that only carries its rider's pack still shows how it bears it. A plain one is left alone.
        if (chests.getContainerSize() == 0 && burden.weight() == 0 && Tack.of(animal).isEmpty()) {
            if (old != null) {
                animal.removeAttached(LOAD);
            }
            return;
        }
        List<List<ItemStack>> rows = burden.rows().stream().map(row -> row.stream().map(PackAttachments::toVisible).toList()).toList();
        Optional<UUID> owner = Optional.ofNullable(animal.getOwnerReference()).map(EntityReference::getUUID);
        AnimalLoad load = new AnimalLoad(rows.get(Burden.LEFT), rows.get(Burden.TOP), rows.get(Burden.RIGHT),
                Tack.of(animal).stream().map(ItemStack::copy).toList(), Math.round(burden.weight()), Math.round(burden.rating()),
                List.of(Math.round(burden.sides()[Burden.LEFT]), Math.round(burden.sides()[Burden.TOP]), Math.round(burden.sides()[Burden.RIGHT])),
                chests.getContainerSize() - burden.filled(), isHungry(animal), owner);
        if (!load.matches(old)) {
            animal.setAttached(LOAD, load);
        }
    }
}
