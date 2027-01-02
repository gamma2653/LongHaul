package net.longhaul.raider;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.longhaul.LongHaul;
import net.longhaul.camp.CampBuilder;
import net.longhaul.camp.CampSites;
import net.longhaul.camp.Lands;
import net.longhaul.camp.Names;
import net.longhaul.camp.RaiderPiece;
import net.longhaul.camp.RoadPlacement;
import net.longhaul.config.RaidersConfig;
import net.longhaul.data.Settings;
import net.longhaul.keeper.Trade;
import net.longhaul.mixin.MobAccessor;
import net.longhaul.pack.PackSlots;
import net.longhaul.raider.RaiderCamps.Camp;
import net.longhaul.raider.RaiderCamps.Taken;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Journey;
import net.longhaul.road.Outposts;
import net.longhaul.road.Outposts.Outpost;
import net.longhaul.road.Parcel;
import net.longhaul.road.Route;
import net.longhaul.road.RoutePlanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.RangedCrossbowAttackGoal;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Puts raiders beside the road, looks after their camps, and passes on what players do to them. */
public final class RaiderSystem {
    /** On a raider: the camp they belong to. */
    public static final AttachmentType<Integer> RAIDER = AttachmentRegistry.create(LongHaul.id("raider"),
            b -> b.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
    /** What players see of what they are up to. */
    public static final AttachmentType<Manner> MANNER = AttachmentRegistry.create(LongHaul.id("raider_manner"),
            b -> b.syncWith(Manner.STREAM_CODEC, AttachmentSyncPredicate.all()));

    private static final int INTERVAL = 20;
    private static final double OPEN_RANGE = 112;
    /** Nobody turns up while a player is this close to see it. */
    private static final double UNSEEN = 48;
    /** How long somebody may be missing before their place is free. */
    private static final int MISSING_TICKS = 200;
    /** Close enough to the stash to throw something in. */
    private static final double THROW = 3;
    /** Somebody who can't find the way there still gets it done. */
    private static final int LOST_TICKS = 1200;
    private static final double GUARDED = 16;
    private static final double SHARED = 48;
    private static final int GOODS = 3;
    /** Length of the way for a camp that isn't on the road. */
    private static final int NO_LEG = 800;

    private static final Map<Integer, Encounter> ENCOUNTERS = new HashMap<>();
    private static final Map<UUID, Long> MISSING = new HashMap<>();
    private static final Map<UUID, Long> RUNNING = new HashMap<>();

    private RaiderSystem() {
    }

    /** Before {@link net.longhaul.camp.SafeCamps}, whose goal must come after the vanilla ones are taken away. */
    public static void init() {
        Stolen.init();
        RaiderCommand.init();
        ServerTickEvents.END_SERVER_TICK.register(RaiderSystem::tick);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> RaiderCamps.get(server).all().stream().filter(c -> !c.opened)
                .forEach(c -> RoadPlacement.planRaiders(ChunkPos.containing(c.pos))));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            ENCOUNTERS.clear();
            MISSING.clear();
            RUNNING.clear();
        });
        ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
            if (entity.hasAttached(RAIDER)) {
                if (entity instanceof AbstractIllager raider && camp(raider) != null && camp(raider).crew.contains(raider.getUUID())) {
                    train(raider);
                } else {
                    entity.discard(); // Somebody else has taken their place.
                }
            }
        });
        // They would be a sorry lot if they kept walking into their own fire.
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !entity.hasAttached(RAIDER) || !source.is(DamageTypes.CAMPFIRE));
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
            if (entity instanceof AbstractIllager raider && raider.hasAttached(RAIDER) && taken > 0 && source.getEntity() != null) {
                hit(raider, source.getEntity());
            }
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof AbstractIllager raider && raider.hasAttached(RAIDER)) {
                fall(raider, source.getEntity());
            }
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (!entity.hasAttached(RAIDER) || player.isSpectator()) {
                return InteractionResult.PASS;
            }
            if (player instanceof ServerPlayer serverPlayer && hand == InteractionHand.MAIN_HAND && entity instanceof AbstractIllager raider && raider.isAlive()) {
                talk(raider, serverPlayer);
            }
            return InteractionResult.SUCCESS;
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (player instanceof ServerPlayer serverPlayer && hand == InteractionHand.MAIN_HAND) {
                touch(serverPlayer, hit.getBlockPos());
            }
            return InteractionResult.PASS;
        });
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
            if (player instanceof ServerPlayer serverPlayer) {
                touch(serverPlayer, pos);
            }
        });
    }

    private static final double CAMP_RADIUS = 16;

    private static RaidersConfig config() {
        return Settings.server().config().raiders();
    }

    static Camp camp(AbstractIllager raider) {
        Integer id = raider.getAttached(RAIDER);
        return id == null || !(raider.level() instanceof ServerLevel level) ? null : RaiderCamps.get(level.getServer()).byId(id);
    }

    public static Encounter encounter(Camp camp) {
        return ENCOUNTERS.computeIfAbsent(camp.id, id -> new Encounter(camp));
    }

    static float weigh(ItemStack stack) {
        return Settings.server().weights().weigh(stack);
    }

    /** How long the way past a camp is. */
    static int length(MinecraftServer server, Camp camp) {
        Outpost to = Outposts.get(server).byId(camp.to);
        return to == null || to.route.distance() == 0 ? NO_LEG : to.route.distance();
    }

    // Planning

    /**
     * Decides whether raiders wait on a leg, and where. Runs in the background.
     *
     * @param leg   number of the delivery it is for
     * @param known everything that needs room: outposts and other raiders
     */
    public static RaiderSites.Site plan(ServerLevel level, RoutePlanner.Ground ground, Route route, int leg, List<BlockPos> known) {
        RaidersConfig config = config();
        Random random = new Random(Names.seed(level.getSeed(), leg, 7919));
        if (!config.enabled() || leg < config.firstLeg() || random.nextFloat() >= config.chance()) {
            return null;
        }
        boolean generated = CampSites.areGenerated(level);
        Function<BlockPos, BlockPos> settle = generated ? pos -> CampSites.raiderSite(level, pos) : pos -> pos;
        var border = level.getWorldBorder();
        return RaiderSites.find(ground, (x, z) -> border.isWithinBounds(x, z), route, settle,
                pos -> known.stream().allMatch(k -> Route.flat(k, pos) >= RaiderSites.CLEAR)
                        && CampSites.around(level, pos, RaiderSites.CLEAR).isEmpty() && !CampSites.mayHaveVillage(level, pos, RaiderSites.CLEAR),
                config.detour(), random, Settings.server().config().boats());
    }

    /** Puts a planned camp on the road. */
    public static Camp settle(ServerLevel level, RaiderSites.Site site, Route route, int from, int to) {
        Camp camp = RaiderCamps.get(level.getServer()).add(site.pos(), from, to, size(level, site.pos()), site.detour().path(),
                Math.max(0, site.detour().effort() - route.effort()));
        if (CampSites.areGenerated(level)) {
            RoadPlacement.planRaiders(ChunkPos.containing(site.pos()));
        }
        LongHaul.LOGGER.info("Raiders wait at {}, {} blocks along the way. Going round takes {} more effort",
                site.pos().toShortString(), RaiderSites.along(route.path(), site.pos()), camp.extra);
        return camp;
    }

    private static int size(ServerLevel level, BlockPos pos) {
        RaidersConfig config = config();
        int more = Math.max(0, config.largest() - config.smallest());
        return config.smallest() + (int) Math.floorMod(Names.seed(level.getSeed(), pos.getX(), pos.getZ()), more + 1L);
    }

    /** Makes a camp right here, whatever was there. For operators and tests. Null if the land isn't loaded. */
    public static Camp place(ServerLevel level, BlockPos pos, int size) {
        RaiderPiece piece = RaiderPiece.build(level, pos, true);
        if (piece == null) {
            return null;
        }
        RaiderCamps camps = RaiderCamps.get(level.getServer());
        Camp camp = camps.add(pos, -1, -1, size > 0 ? size : size(level, pos), List.of(), 0);
        occupy(level, camps, camp, piece);
        muster(level, camps, camp);
        return camp;
    }

    /** Ends a camp for good. What they had taken is left there. */
    public static void remove(ServerLevel level, Camp camp) {
        RaiderCamps camps = RaiderCamps.get(level.getServer());
        camp.held.addAll(camp.carried.values());
        camp.carried.clear();
        fill(level, camps, camp);
        camp.held.forEach(stack -> Block.popResource(level, camp.pos.above(), stack));
        List<Entity> crew = camp.crew.stream().map(level::getEntity).filter(e -> e != null).toList();
        camps.remove(camp);
        ENCOUNTERS.remove(camp.id);
        crew.forEach(Entity::discard);
    }

    // Looking after them

    private static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        RaiderCamps camps = RaiderCamps.get(server);
        List<Camp> all = camps.all();
        boolean due = server.getTickCount() % INTERVAL == 0;
        for (Camp camp : all) {
            if (!level.isPositionEntityTicking(camp.pos) || !level.areEntitiesLoaded(ChunkPos.pack(camp.pos))) {
                // Nobody is missing from land that isn't there. Without this, the time away would count.
                camp.crew.forEach(MISSING::remove);
                Encounter encounter = ENCOUNTERS.get(camp.id);
                if (encounter != null) {
                    encounter.lookAway(level.players(), level.getGameTime());
                }
                continue;
            }
            if (due) {
                tend(level, camps, camp, level.getGameTime());
            }
            run(level, camp, level.players(), level.getGameTime());
        }
        if (due) {
            server.getPlayerList().getPlayers().forEach(player -> tell(player, all));
        }
    }

    /** Lets a camp deal with these players for a tick. Public for tests. */
    public static void run(ServerLevel level, Camp camp, List<ServerPlayer> players, long now) {
        RaiderCamps camps = RaiderCamps.get(level.getServer());
        List<AbstractIllager> crew = crew(level, camp);
        for (AbstractIllager raider : crew) {
            if (camp.carried.containsKey(raider.getUUID())) {
                long since = RUNNING.computeIfAbsent(raider.getUUID(), id -> now);
                if (raider.blockPosition().closerThan(encounter(camp).home(), THROW) || now - since > LOST_TICKS) {
                    RUNNING.remove(raider.getUUID());
                    camp.held.add(camp.carried.remove(raider.getUUID()));
                    fill(level, camps, camp);
                }
            } else {
                RUNNING.remove(raider.getUUID());
            }
        }
        encounter(camp).tick(level, camps, crew, config().enabled() ? players : List.of(), now);
    }

    public static List<AbstractIllager> crew(ServerLevel level, Camp camp) {
        List<AbstractIllager> out = new ArrayList<>();
        for (UUID id : camp.crew) {
            if (level.getEntity(id) instanceof AbstractIllager raider && raider.isAlive()) {
                out.add(raider);
            }
        }
        return out;
    }

    private static boolean isAnybodyWithin(ServerLevel level, Camp camp, double range) {
        return level.players().stream().anyMatch(p -> !p.isSpectator() && Route.flat(p.blockPosition(), camp.pos) < range);
    }

    /** Looks after one camp whose land is loaded. */
    public static void tend(ServerLevel level, RaiderCamps camps, Camp camp, long now) {
        boolean first = !camp.opened;
        if (first) {
            if (!config().enabled() || !isAnybodyWithin(level, camp, OPEN_RANGE) || !isLoaded(level, camp.pos)) {
                return;
            }
            RaiderPiece piece = CampSites.raidersAt(level, camp.pos);
            if (piece == null) {
                LongHaul.LOGGER.info("Somebody has been living at {}, so the raiders went elsewhere", camp.pos.toShortString());
                camps.remove(camp);
                return;
            }
            occupy(level, camps, camp, piece);
        }
        // Their load first: whoever is gone can't have it any more.
        for (UUID id : List.copyOf(camp.crew)) {
            if (level.getEntity(id) != null) {
                MISSING.remove(id);
            } else if (now - MISSING.computeIfAbsent(id, i -> now) > MISSING_TICKS) {
                MISSING.remove(id);
                camp.crew.remove(id);
                camps.setDirty();
            }
        }
        for (UUID id : List.copyOf(camp.carried.keySet())) {
            if (!camp.crew.contains(id)) {
                camp.held.add(camp.carried.remove(id));
                camps.setDirty();
            }
        }
        camp.passes.values().removeIf(until -> until <= now);
        if (camp.crew.size() < camp.size && now >= camp.quietUntil && config().enabled() && level.getDifficulty() != Difficulty.PEACEFUL
                && (first || !isAnybodyWithin(level, camp, UNSEEN))) {
            if (camp.crew.isEmpty() && camp.quietUntil > 0) {
                stock(level, camp);
            }
            muster(level, camps, camp);
        }
        fill(level, camps, camp);
        count(level, camps, camp);
    }

    private static boolean isLoaded(ServerLevel level, BlockPos pos) {
        ChunkPos middle = ChunkPos.containing(pos);
        for (int i = 0; i < 9; i++) {
            if (level.getChunkSource().getChunkNow(middle.x() + i % 3 - 1, middle.z() + i / 3 - 1) == null) {
                return false;
            }
        }
        return true;
    }

    private static void occupy(ServerLevel level, RaiderCamps camps, Camp camp, RaiderPiece piece) {
        camp.pos = piece.centre();
        camp.stash = piece.stash();
        camp.opened = true;
        if (level.getBlockEntity(piece.banner()) instanceof BannerBlockEntity banner) {
            banner.applyComponentsFromItemStack(Raid.getOminousBannerInstance(level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN)));
            banner.setChanged();
            level.sendBlockUpdated(piece.banner(), banner.getBlockState(), banner.getBlockState(), 3);
        }
        stock(level, camp);
        camps.setDirty();
    }

    /** A few goods of the land, from whoever came past before. */
    private static void stock(ServerLevel level, Camp camp) {
        List<Trade.Good> goods = new ArrayList<>(Lands.at(level, camp.pos.getX(), camp.pos.getZ()).goods());
        goods.removeIf(good -> !BuiltInRegistries.ITEM.containsKey(good.item()));
        Random random = new Random(camp.pos.asLong() + level.getGameTime());
        Collections.shuffle(goods, random);
        goods.stream().limit(GOODS).forEach(good -> camp.held.add(new ItemStack(BuiltInRegistries.ITEM.getValue(good.item()), good.count())));
        camp.held.add(new ItemStack(Items.EMERALD, random.nextInt(2, 6)));
    }

    /** Fills the empty places. */
    private static void muster(ServerLevel level, RaiderCamps camps, Camp camp) {
        camp.untold.clear(); // It's too late to tell anybody that the camp is empty.
        while (camp.crew.size() < camp.size) {
            int guards = (int) crew(level, camp).stream().filter(Pillager.class::isInstance).count();
            // One to do the talking, and one more in a large camp. The rest have their hands free.
            boolean guard = guards == 0 || guards == 1 && camp.size > 3;
            AbstractIllager raider = (guard ? EntityTypes.PILLAGER : EntityTypes.VINDICATOR).create(level, EntitySpawnReason.EVENT);
            if (raider == null) {
                return;
            }
            double angle = Math.PI * 2 * camp.crew.size() / camp.size;
            int x = camp.pos.getX() + (int) Math.round(Math.cos(angle) * 3);
            int z = camp.pos.getZ() + (int) Math.round(Math.sin(angle) * 3);
            int y = CampBuilder.surface(level, x, z);
            boolean even = Math.abs(y - camp.pos.getY()) <= 3;
            raider.snapTo(x + 0.5, even ? y : camp.pos.getY(), z + 0.5, (float) Math.toDegrees(angle) + 90, 0);
            if (guard) {
                raider.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
            }
            raider.setCanJoinRaid(false);
            raider.setPersistenceRequired();
            raider.setAttached(RAIDER, camp.id);
            camp.crew.add(raider.getUUID());
            level.addFreshEntity(raider);
        }
        camps.setDirty();
    }

    /** Gives a raider the mod's ideas of what to do in place of the vanilla ones, which are to kill on sight. */
    private static void train(AbstractIllager raider) {
        raider.removeAllGoals(goal -> true);
        ((MobAccessor) raider).longhaul$targetSelector().removeAllGoals(goal -> true);
        raider.setTarget(null);
        raider.setAttached(MANNER, Manner.PLAIN);
        raider.getGoalSelector().addGoal(0, new FloatGoal(raider));
        if (raider instanceof Pillager pillager) {
            raider.getGoalSelector().addGoal(2, new RangedCrossbowAttackGoal<>(pillager, 1, 8));
        }
        raider.getGoalSelector().addGoal(3, new RaiderGoal(raider));
    }

    // The stash

    private static Container chest(ServerLevel level, Camp camp) {
        BlockState state = camp.stash == null ? null : level.getBlockState(camp.stash);
        return state != null && state.getBlock() instanceof ChestBlock block ? ChestBlock.getContainer(block, state, level, camp.stash, true) : null;
    }

    /** Puts what they have taken in the chest, or in a new one if somebody took that away. What doesn't fit waits. */
    private static void fill(ServerLevel level, RaiderCamps camps, Camp camp) {
        if (camp.held.isEmpty() || camp.stash == null) {
            return;
        }
        if (chest(level, camp) == null && level.getBlockState(camp.stash).canBeReplaced()) {
            level.setBlock(camp.stash, Blocks.CHEST.defaultBlockState(), 3);
        }
        Container chest = chest(level, camp);
        for (int slot = 0; chest != null && slot < chest.getContainerSize() && !camp.held.isEmpty(); slot++) {
            if (chest.getItem(slot).isEmpty()) {
                chest.setItem(slot, camp.held.removeFirst());
                camps.setDirty();
            }
        }
    }

    private static boolean isVoid(MinecraftServer server, Parcel parcel) {
        ServerPlayer owner = parcel == null ? null : server.getPlayerList().getPlayer(parcel.owner());
        return owner != null && !Journey.of(owner).isActive(parcel.run());
    }

    /** Works out whose parcels are here, and clears away those nobody is waiting for any more. */
    private static void count(ServerLevel level, RaiderCamps camps, Camp camp) {
        MinecraftServer server = level.getServer();
        List<ItemStack> all = new ArrayList<>();
        if (camp.held.removeIf(stack -> isVoid(server, Parcel.of(stack)))) {
            camps.setDirty();
        }
        all.addAll(camp.held);
        all.addAll(camp.carried.values());
        Container chest = chest(level, camp);
        for (int slot = 0; chest != null && slot < chest.getContainerSize(); slot++) {
            if (isVoid(server, Parcel.of(chest.getItem(slot)))) {
                chest.setItem(slot, ItemStack.EMPTY);
            }
            all.add(chest.getItem(slot));
        }
        Map<Taken, Integer> counts = new HashMap<>();
        for (ItemStack stack : all) {
            Parcel parcel = Parcel.of(stack);
            if (parcel != null) {
                counts.merge(new Taken(parcel.owner(), parcel.run(), 0), 1, Integer::sum);
            }
        }
        List<Taken> parcels = counts.entrySet().stream().map(e -> new Taken(e.getKey().owner(), e.getKey().run(), e.getValue()))
                .sorted(Comparator.comparing(Taken::owner).thenComparing(Taken::run)).toList();
        if (!parcels.equals(camp.parcels)) {
            camp.parcels = parcels;
            camps.setDirty();
        }
    }

    /** Tells a player which of their parcels are in these camps, and once of those in a camp that has been beaten. Public for tests. */
    public static void tell(ServerPlayer player, List<Camp> camps) {
        Journey journey = Journey.of(player);
        List<Stolen> stolen = new ArrayList<>();
        for (Camp camp : camps) {
            int here = 0;
            for (Taken taken : camp.parcels) {
                if (taken.owner().equals(player.getUUID()) && journey.isActive(taken.run())) {
                    stolen.add(new Stolen(taken.run(), taken.count(), camp.pos));
                    here += taken.count();
                }
            }
            if (camp.untold.remove(player.getUUID())) {
                RaiderCamps.get(player.level().getServer()).setDirty();
                // Somebody may have fetched them in the meantime.
                if (here > 0) {
                    Deliveries.tell(player, Component.translatable("message.longhaul.raiders_stash", here));
                }
            }
        }
        if (!stolen.equals(player.getAttachedOrElse(Stolen.TYPE, List.of()))) {
            player.setAttached(Stolen.TYPE, List.copyOf(stolen));
        }
    }

    // What players do

    /** Somebody speaks to a raider. Public for tests. */
    public static void talk(AbstractIllager raider, ServerPlayer player) {
        Camp camp = camp(raider);
        if (camp != null && config().enabled() && !player.isSpectator()) {
            encounter(camp).talk(RaiderCamps.get(player.level().getServer()), raider, player, player.level().getGameTime());
        }
    }

    private static void hit(AbstractIllager raider, Entity by) {
        Camp camp = camp(raider);
        if (camp == null || !(raider.level() instanceof ServerLevel level)) {
            return;
        }
        RaiderCamps camps = RaiderCamps.get(level.getServer());
        encounter(camp).drop(level, camps, raider);
        if (by instanceof ServerPlayer player && config().enabled()) {
            encounter(camp).provoke(level, camps, crew(level, camp), player, true);
        }
    }

    private static void fall(AbstractIllager raider, Entity by) {
        Camp camp = camp(raider);
        if (camp == null || !(raider.level() instanceof ServerLevel level)) {
            return;
        }
        RaiderCamps camps = RaiderCamps.get(level.getServer());
        encounter(camp).drop(level, camps, raider);
        camp.crew.remove(raider.getUUID());
        camp.quietUntil = level.getGameTime() + config().quietTicks();
        camps.setDirty();
        // A blow that kills doesn't count as damage, but the others saw it all the same.
        if (by instanceof ServerPlayer player && config().enabled()) {
            encounter(camp).provoke(level, camps, crew(level, camp), player, true);
        }
        if (camp.crew.isEmpty()) {
            camp.passes.clear();
            // What the last of them dropped isn't in the stash, so count again.
            if (camp.stash != null && level.isLoaded(camp.stash)) {
                count(level, camps, camp);
            }
            camp.untold.clear();
            camp.parcels.stream().map(Taken::owner).distinct().forEach(camp.untold::add);
            if (by instanceof ServerPlayer) {
                level.players().stream().filter(p -> Route.flat(p.blockPosition(), camp.pos) <= SHARED && !PackSlots.isExempt(p)).forEach(p -> beaten(p, camp));
            }
        }
    }

    /** Both ends of the leg are glad. An outpost the player hasn't been to yet leaves its thanks with the other. */
    public static void beaten(ServerPlayer player, Camp camp) {
        Journey journey = Journey.of(player);
        List<Integer> ends = List.of(camp.from, camp.to).stream().filter(journey::isLinked).toList();
        for (int end : ends) {
            journey = journey.addStanding(end, config().standing() * 2 / ends.size());
        }
        journey.save(player);
        Deliveries.tell(player, Component.translatable(ends.isEmpty() ? "message.longhaul.raiders_beaten" : "message.longhaul.raiders_beaten_thanks"));
    }

    /** Somebody opened or broke a block. If it was a stash, whoever sees it minds. */
    private static void touch(ServerPlayer player, BlockPos pos) {
        if (PackSlots.isExempt(player) || player.level().dimension() != Level.OVERWORLD) {
            return;
        }
        Camp camp = RaiderCamps.get(player.level().getServer()).nearest(pos, CAMP_RADIUS);
        if (camp != null && pos.equals(camp.stash)) {
            rummage(player.level(), camp, player);
        }
    }

    private static void rummage(ServerLevel level, Camp camp, ServerPlayer player) {
        List<AbstractIllager> near = crew(level, camp).stream().filter(r -> r.distanceTo(player) <= GUARDED && r.hasLineOfSight(player)).toList();
        if (!near.isEmpty() && config().enabled()) {
            encounter(camp).provoke(level, RaiderCamps.get(level.getServer()), crew(level, camp), player, false);
        }
    }
}
