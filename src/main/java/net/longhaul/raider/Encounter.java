package net.longhaul.raider;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.longhaul.animal.AnimalSystem;
import net.longhaul.animal.Robbery;
import net.longhaul.balance.BalanceSystem;
import net.longhaul.camp.SafeCamps;
import net.longhaul.config.RaidersConfig;
import net.longhaul.data.Settings;
import net.longhaul.item.Attachments;
import net.longhaul.pack.ModSounds;
import net.longhaul.pack.PackAttachments;
import net.longhaul.pack.PackLoad;
import net.longhaul.pack.PackSlots;
import net.longhaul.raider.Manner.Line;
import net.longhaul.raider.Manner.Mood;
import net.longhaul.raider.RaiderCamps.Camp;
import net.longhaul.road.Deliveries;
import net.longhaul.road.Parcel;
import net.longhaul.road.Route;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * What goes on between one camp and whoever comes past. It deals with one player at a time, and is forgotten when the
 * server stops: what has to last is in {@link RaiderCamps}.
 */
public final class Encounter {
    public enum Phase {
        CALM, WATCHING, THREATENING, STILL, CHASING, CELEBRATING, LETTING_BY
    }

    /** Somebody on their way past, and whether they have been noticed. */
    private static final class Passing {
        final Vec3 from;
        boolean unnoticed = true;
        /** Whether they came close enough for it to count. */
        boolean close;

        Passing(Vec3 from) {
            this.from = from;
        }
    }

    static final int LOOK_INTERVAL = 10;
    /** They have business with nobody further from their camp than this. */
    static final double REACH = 64;
    /** Coming this close to a camp counts as passing it. */
    private static final double PAST = RaiderSites.FURTHEST + 4;
    /** With this many stacks, passing unnoticed is something to be proud of. */
    private static final int PROUD = 8;
    private static final int SUSPICIOUS_TICKS = 30;
    private static final int FORGET_TICKS = 60;
    private static final int APPROACH_TICKS = 100;
    private static final double ARRIVED = 5;
    /** Getting this much further from the camp than where you were stopped is leaving. */
    private static final double BACKED_OFF = 10;
    private static final int STILL_TICKS = 30;
    private static final int CHASE_TICKS = 1200;
    private static final int CELEBRATE_TICKS = 140;
    private static final int NOD_TICKS = 50;
    private static final int LINE_TICKS = 70;
    private static final int LEAVE_ALONE_TICKS = 300;
    private static final int DAZED_TICKS = 40;
    /** From one try to the next: as long as a hit shields somebody from another. Shields wear with every try. */
    private static final int HIT_TICKS = 10;
    private static final int PRICE_TICKS = 300;
    /** Somebody with nothing to take keeps them busy, and they pay less heed to others. */
    private static final float DISTRACTED = 0.5F;
    private static final int KNOCKED = 12;
    /** Nobody is killed for their cargo: with less health than this left, they only shove. */
    private static final float MERCY = 2;
    /** What the game makes of a monster's hit on Hard. */
    private static final float HARD = 1.5F;

    final Camp camp;
    private Phase phase = Phase.CALM;
    private long since;
    private UUID mark;
    private UUID spokesman;
    private int seen;
    private int unseen;
    private long answerBy;
    private Vec3 stoppedAt = Vec3.ZERO;
    private int toll;
    /** Whether somebody hit them first. */
    private boolean fought;
    /** Whether they've been fooled already, and look at what they take. */
    private boolean picky;
    private int wanted;
    private int taken;
    /** Whether the chase is done but for those still running with something. */
    private boolean over;
    private final Map<UUID, Long> dazed = new HashMap<>();
    private final Map<UUID, Long> hush = new HashMap<>();
    private final Map<UUID, Long> leaveAlone = new HashMap<>();
    private final Map<UUID, Long> priced = new HashMap<>();
    /** The price each was told. */
    private final Map<UUID, Integer> named = new HashMap<>();
    /** When each raider may try to hit again. */
    private final Map<UUID, Long> nextHit = new HashMap<>();
    private final Map<UUID, Passing> passing = new HashMap<>();

    Encounter(Camp camp) {
        this.camp = camp;
    }

    public Phase phase() {
        return phase;
    }

    public int toll() {
        return toll;
    }

    UUID mark() {
        return mark;
    }

    boolean isSpokesman(AbstractIllager raider) {
        return raider.getUUID().equals(spokesman);
    }

    private void enter(Phase next, long now) {
        phase = next;
        since = now;
    }

    private void calm(long now) {
        enter(Phase.CALM, now);
        mark = null;
        spokesman = null;
        fought = false;
        picky = false;
        taken = 0;
        seen = 0;
        unseen = 0;
    }

    // Who is out there

    private static boolean isFair(ServerPlayer player) {
        return player.isAlive() && !PackSlots.isExempt(player) && SafeCamps.at(player.level(), player.blockPosition()) == null;
    }

    private double away(ServerPlayer player) {
        return Route.flat(camp.pos, player.blockPosition());
    }

    private ServerPlayer find(List<ServerPlayer> players, UUID id) {
        return players.stream().filter(p -> p.getUUID().equals(id)).findFirst().orElse(null);
    }

    /** What there is to take from somebody: off their own back, and off their animals. Nearest to a raider first. */
    static List<LivingEntity> prey(ServerPlayer player, boolean picky) {
        List<LivingEntity> out = new ArrayList<>();
        if (Loot.top(player, picky) >= 0) {
            out.add(player);
        }
        for (AbstractHorse animal : Robbery.loaded(player)) {
            if (Robbery.has(animal, picky ? Loot.JUNK : null)) {
                out.add(animal);
            }
        }
        return out;
    }

    /** The raider who notices somebody, or their animals, or null. */
    static AbstractIllager noticing(ServerLevel level, List<AbstractIllager> crew, ServerPlayer player, float share) {
        float sight = Settings.server().config().raiders().sight() * share;
        boolean dark = level.isDarkOutside() || level.isRaining();
        Noticing.Carrier walker = new Noticing.Carrier(PackLoad.of(player).height(), dark, Attachments.stats(player).light() > 0,
                player.isShiftKeyDown(), player.isSprinting(), BalanceSystem.balance(player));
        AbstractIllager by = noticing(crew, player, Noticing.distance(sight, walker), Noticing.isLoud(walker));
        for (AbstractHorse animal : by == null ? Robbery.loaded(player) : List.<AbstractHorse>of()) {
            Noticing.Carrier beast = new Noticing.Carrier(Robbery.stacks(animal), dark, false, false, false, AnimalSystem.balance(animal));
            by = by != null ? by : noticing(crew, animal, Noticing.distance(sight, beast), Noticing.isLoud(beast));
        }
        return by;
    }

    private static AbstractIllager noticing(List<AbstractIllager> crew, LivingEntity who, float distance, boolean loud) {
        return crew.stream().filter(r -> r.distanceTo(who) <= distance && (loud || r.hasLineOfSight(who)))
                .min(Comparator.comparingDouble(r -> r.distanceToSqr(who))).orElse(null);
    }

    // What happens

    /** One tick. {@code crew} is everybody of the camp who is there. */
    void tick(ServerLevel level, RaiderCamps camps, List<AbstractIllager> crew, List<ServerPlayer> players, long now) {
        if (crew.isEmpty()) {
            passing.clear();
            if (phase != Phase.CALM) {
                calm(now);
            }
            return;
        }
        boolean looks = now % LOOK_INTERVAL == 0;
        if (looks) {
            // Whoever left the game or the Overworld didn't get past.
            passing.keySet().removeIf(id -> find(players, id) == null);
            players.forEach(p -> pass(p, now));
        }
        ServerPlayer player = mark == null ? null : find(players, mark);
        if (phase != Phase.CALM && phase != Phase.CHASING && (player == null || !isFair(player) || away(player) > REACH)) {
            calm(now);
        }
        switch (phase) {
            case CALM -> {
                if (looks) {
                    look(level, crew, players, 1, now);
                }
            }
            case WATCHING -> {
                if (looks) {
                    watch(level, crew, players, player, now);
                }
            }
            case THREATENING -> threaten(crew, player, now);
            case STILL -> {
                if (now - since >= STILL_TICKS) {
                    chase(level, crew, player, now);
                }
            }
            case CHASING -> chase(level, camps, crew, player, now);
            case CELEBRATING -> {
                if (now - since >= CELEBRATE_TICKS) {
                    calm(now);
                }
            }
            case LETTING_BY -> {
                if (now - since >= NOD_TICKS) {
                    calm(now);
                }
            }
        }
        crew.forEach(raider -> behave(raider, now));
    }

    /** Looks for somebody new. {@code share} is how much heed they pay. */
    private boolean look(ServerLevel level, List<AbstractIllager> crew, List<ServerPlayer> players, float share, long now) {
        for (ServerPlayer player : players) {
            if (player.getUUID().equals(mark) || !isFair(player) || away(player) > REACH || camp.lets(player.getUUID(), now)
                    || leaveAlone.getOrDefault(player.getUUID(), 0L) > now || share < 1 && prey(player, false).isEmpty()) {
                continue;
            }
            AbstractIllager by = noticing(level, crew, player, share);
            if (by != null) {
                calm(now);
                mark = player.getUUID();
                notice(player);
                enter(Phase.WATCHING, now);
                say(by, prey(player, false).isEmpty() ? Line.NOTHING : Line.WATCH, now);
                return true;
            }
        }
        return false;
    }

    private void notice(ServerPlayer player) {
        Passing past = passing.get(player.getUUID());
        if (past != null) {
            past.unnoticed = false;
        }
    }

    private void watch(ServerLevel level, List<AbstractIllager> crew, List<ServerPlayer> players, ServerPlayer player, long now) {
        AbstractIllager by = noticing(level, crew, player, 1);
        if (by == null) {
            unseen += LOOK_INTERVAL;
            if (unseen >= FORGET_TICKS) {
                calm(now);
            }
            return;
        }
        unseen = 0;
        seen += LOOK_INTERVAL;
        if (prey(player, false).isEmpty()) {
            seen = 0;
            look(level, crew, players, DISTRACTED, now);
        } else if (seen >= SUSPICIOUS_TICKS) {
            enter(Phase.THREATENING, now);
            // Whoever carries a crossbow does the talking.
            AbstractIllager speaker = crew.stream().filter(r -> !(r instanceof Vindicator)).min(Comparator.comparingDouble(r -> r.distanceToSqr(player))).orElse(by);
            spokesman = speaker.getUUID();
            toll = price(player);
            stoppedAt = player.position();
            answerBy = -1;
            say(speaker, Line.THREAT, now, toll);
            tell(player, Component.translatable("message.longhaul.raiders_toll", toll));
        }
    }

    private void threaten(List<AbstractIllager> crew, ServerPlayer player, long now) {
        AbstractIllager speaker = crew.stream().filter(this::isSpokesman).findFirst().orElse(null);
        if (speaker == null) {
            spokesman = crew.getFirst().getUUID();
            return;
        }
        if (answerBy < 0 && (speaker.distanceTo(player) <= ARRIVED || now - since >= APPROACH_TICKS)) {
            answerBy = now + Settings.server().config().raiders().patienceSeconds() * 20L;
        }
        if (prey(player, false).isEmpty()) {
            enter(Phase.WATCHING, now);
            seen = 0;
        } else if (hasLeft(player)) {
            if (isBehind(stoppedAt, player.position())) {
                refuse(speaker, now);
            } else {
                say(speaker, Line.LEAVE, now);
                leaveAlone.put(player.getUUID(), now + LEAVE_ALONE_TICKS);
                calm(now);
            }
        } else if (answerBy >= 0 && now >= answerBy) {
            refuse(speaker, now);
        }
    }

    private boolean hasLeft(ServerPlayer player) {
        double was = Math.hypot(stoppedAt.x - camp.pos.getX(), stoppedAt.z - camp.pos.getZ());
        return away(player) > was + BACKED_OFF;
    }

    /** Whether the camp lies between two places, more or less. */
    private boolean isBehind(Vec3 from, Vec3 to) {
        Vec3 centre = Vec3.atBottomCenterOf(camp.pos);
        return from.subtract(centre).multiply(1, 0, 1).dot(to.subtract(centre).multiply(1, 0, 1)) < 0;
    }

    private void refuse(AbstractIllager speaker, long now) {
        say(speaker, Line.REFUSED, now);
        enter(Phase.STILL, now);
    }

    /** Whether this one does the taking: those with their hands free, or anybody if there are none. */
    static boolean isSnatcher(AbstractIllager raider, List<AbstractIllager> crew) {
        return raider instanceof Vindicator || crew.stream().noneMatch(Vindicator.class::isInstance);
    }

    /** The horn sounds, and they come. */
    private void chase(ServerLevel level, List<AbstractIllager> crew, ServerPlayer player, long now) {
        mark = player.getUUID();
        notice(player);
        enter(Phase.CHASING, now);
        over = false;
        wanted = (int) crew.stream().filter(r -> isSnatcher(r, crew)).count();
        AbstractIllager blows = crew.stream().filter(r -> !(r instanceof Vindicator)).findFirst().orElse(crew.getFirst());
        level.playSound(null, blows, ModSounds.HORN, SoundSource.HOSTILE, 3, 1);
        tell(player, Component.translatable("message.longhaul.raiders_come"));
    }

    private void chase(ServerLevel level, RaiderCamps camps, List<AbstractIllager> crew, ServerPlayer player, long now) {
        boolean carrying = crew.stream().anyMatch(r -> camp.carried.containsKey(r.getUUID()));
        boolean gone = player == null || !isFair(player) || away(player) > REACH || now - since > CHASE_TICKS;
        over = gone || taken >= wanted || !fought && prey(player, picky).isEmpty();
        if (over && !carrying) {
            if (taken > 0) {
                camp.passes.put(mark, now + Settings.server().config().raiders().passTicks());
                camps.setDirty();
                if (player != null) {
                    tell(player, Component.translatable("message.longhaul.raiders_content"));
                }
                say(crew.getFirst(), Line.GLOAT, now);
                enter(Phase.CELEBRATING, now);
            } else {
                // Whoever had nothing on their back to begin with didn't get away: they may be about to fill it from the stash.
                if (mark != null && (gone || picky)) {
                    leaveAlone.put(mark, now + LEAVE_ALONE_TICKS);
                }
                calm(now);
            }
            return;
        }
        for (AbstractIllager raider : crew) {
            boolean free = !over && !camp.carried.containsKey(raider.getUUID()) && dazed.getOrDefault(raider.getUUID(), 0L) <= now;
            LivingEntity target = free && isSnatcher(raider, crew) ? target(raider, player) : null;
            if (target != null && nextHit.getOrDefault(raider.getUUID(), 0L) <= now && raider.isWithinMeleeAttackRange(target)
                    && !snatch(level, camps, raider, player, target, now)) {
                nextHit.put(raider.getUUID(), now + HIT_TICKS);
            }
            // Whoever has something runs with it instead. Somebody else may have joined the fight since the last shot.
            boolean shoots = fought && !over && !(raider instanceof Vindicator) && !camp.carried.containsKey(raider.getUUID());
            ServerPlayer aim = shoots ? player : null;
            if (raider.getTarget() != aim) {
                raider.setTarget(aim);
            }
        }
    }

    /** Whom a snatcher goes for: whatever is nearest of what there is to take, or the player themselves in a fight. */
    LivingEntity target(AbstractIllager raider, ServerPlayer player) {
        if (over || taken >= wanted) {
            return null;
        }
        return prey(player, picky).stream().min(Comparator.comparingDouble(raider::distanceToSqr)).orElse(fought ? player : null);
    }

    boolean isFree(AbstractIllager raider, long now) {
        return dazed.getOrDefault(raider.getUUID(), 0L) <= now;
    }

    /** One of them gets their hands on somebody. Returns whether anything was taken. Public for tests. */
    public boolean snatch(ServerLevel level, RaiderCamps camps, AbstractIllager raider, ServerPlayer player, LivingEntity target, long now) {
        RaidersConfig config = Settings.server().config().raiders();
        ItemStack loot;
        raider.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        if (target instanceof AbstractHorse animal) {
            loot = Robbery.take(animal, picky ? Loot.JUNK : null);
            AnimalSystem.push(animal, Settings.server().config().balance().hit() * (animal.getRandom().nextBoolean() ? 0.5F : -0.5F));
        } else {
            boolean empty = Loot.top(player, picky) < 0;
            if (!strike(level, raider, player, empty ? config.fightDamage() : config.snatchDamage())) {
                return false; // Behind a shield, or just hit by somebody else.
            }
            loot = Loot.take(player, picky);
        }
        if (loot.isEmpty()) {
            return false;
        }
        level.playSound(null, target, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.HOSTILE, 1, 0.7F);
        if (!picky && loot.is(Loot.JUNK)) {
            // They won't fall for that again.
            picky = true;
            raider.spawnAtLocation(level, loot);
            dazed.put(raider.getUUID(), now + DAZED_TICKS);
            say(raider, Line.JUNK, now);
            return false;
        }
        tell(player, Component.translatable("message.longhaul.snatched", loot.getHoverName()));
        say(raider, Line.ROBBED, now);
        Parcel.wear(loot, KNOCKED);
        taken++;
        camp.carried.put(raider.getUUID(), loot);
        camps.setDirty();
        return true;
    }

    private static boolean strike(ServerLevel level, AbstractIllager raider, ServerPlayer player, float damage) {
        float felt = level.getDifficulty() == Difficulty.HARD ? damage * HARD : damage;
        if (damage <= 0 || player.getHealth() - felt < MERCY) {
            float shove = Settings.server().config().balance().hit() * 0.5F;
            BalanceSystem.push(player, player.getRandom().nextBoolean() ? shove : -shove);
            return true;
        }
        return player.hurtServer(level, level.damageSources().mobAttack(raider), damage);
    }

    /** Something hit one of them, or they are no more: they lose what they were carrying. */
    void drop(ServerLevel level, RaiderCamps camps, AbstractIllager raider) {
        ItemStack loot = camp.carried.remove(raider.getUUID());
        if (loot != null) {
            taken = Math.max(0, taken - 1);
            raider.spawnAtLocation(level, loot);
            dazed.put(raider.getUUID(), level.getGameTime() + DAZED_TICKS);
            camps.setDirty();
        }
    }

    /** Somebody hit one of them, or has their hands in the stash. */
    void provoke(ServerLevel level, RaiderCamps camps, List<AbstractIllager> crew, ServerPlayer player, boolean fight) {
        long now = level.getGameTime();
        if (crew.isEmpty() || !isFair(player)) {
            return;
        }
        if (camp.passes.remove(player.getUUID()) != null) {
            camps.setDirty();
        }
        leaveAlone.remove(player.getUUID());
        if (phase != Phase.CHASING || !player.getUUID().equals(mark)) {
            int before = phase == Phase.CHASING ? taken : 0;
            chase(level, crew, player, now);
            taken = before;
            fought = false;
        }
        since = now;
        fought |= fight;
        if (!fight) {
            say(crew.stream().min(Comparator.comparingDouble(r -> r.distanceToSqr(player))).orElseThrow(), Line.THIEF, now);
        }
    }

    /** Somebody walked up and spoke to one of them: they name their price, or take it. */
    void talk(RaiderCamps camps, AbstractIllager raider, ServerPlayer player, long now) {
        boolean asked = phase == Phase.THREATENING && player.getUUID().equals(mark);
        if (camp.lets(player.getUUID(), now)) {
            say(raider, Line.PAID, now);
            return;
        }
        if (phase != Phase.CALM && phase != Phase.WATCHING && !asked) {
            return;
        }
        int price = asked ? toll : price(player);
        // Nobody pays more than they were told: with more on their back by now, they hear the new price first.
        if (!asked && (priced.getOrDefault(player.getUUID(), 0L) <= now || price > named.getOrDefault(player.getUUID(), 0))) {
            say(raider, Line.PRICE, now, price);
            tell(player, Component.translatable("message.longhaul.raiders_toll", price));
            priced.put(player.getUUID(), now + PRICE_TICKS);
            named.put(player.getUUID(), price);
            return;
        }
        if (Loot.emeralds(player) < price) {
            say(raider, Line.BROKE, now, price);
            return;
        }
        Loot.pay(player, price);
        for (int left = price; left > 0; left -= 64) {
            camp.held.add(new ItemStack(Items.EMERALD, Math.min(left, 64)));
        }
        camp.passes.put(player.getUUID(), now + Settings.server().config().raiders().passTicks());
        camps.setDirty();
        priced.remove(player.getUUID());
        notice(player);
        mark = player.getUUID();
        spokesman = raider.getUUID();
        say(raider, Line.PAID, now);
        tell(player, Component.translatable("message.longhaul.raiders_paid", Settings.server().config().raiders().passMinutes()));
        enter(Phase.LETTING_BY, now);
    }

    private int price(ServerPlayer player) {
        PackLoad load = PackLoad.of(player);
        float weight = load.weight();
        int stacks = load.height();
        for (AbstractHorse animal : Robbery.loaded(player)) {
            weight += Robbery.weight(animal);
            stacks += Robbery.stacks(animal);
        }
        return Toll.of(Settings.server().config().raiders(), RaiderSystem.length(player.level().getServer(), camp), weight, stacks);
    }

    /**
     * The camp's land is no longer there, so nobody can be watched any more. Whoever is out of reach by now got past, and
     * the rest are forgotten: they may come back from anywhere. Public for tests.
     */
    public void lookAway(List<ServerPlayer> players, long now) {
        if (!passing.isEmpty()) {
            players.stream().filter(p -> passing.containsKey(p.getUUID())).forEach(p -> pass(p, now));
            passing.clear();
        }
    }

    /** Keeps an eye on who gets by without being noticed at all. */
    private void pass(ServerPlayer player, long now) {
        if (!player.isAlive()) {
            passing.remove(player.getUUID());
            return;
        }
        Passing past = passing.get(player.getUUID());
        double away = away(player);
        int stacks = PackLoad.of(player).height();
        if (past == null) {
            if (away <= REACH && stacks >= PROUD && isFair(player) && !camp.lets(player.getUUID(), now)) {
                passing.put(player.getUUID(), new Passing(player.position()));
            }
        } else if (away > REACH) {
            passing.remove(player.getUUID());
            // Out again somewhere else than where they came in.
            if (past.unnoticed && past.close && stacks >= PROUD && past.from.distanceTo(player.position()) >= REACH) {
                Deliveries.award(player, "unnoticed");
            }
        } else if (stacks < PROUD || PackSlots.isExempt(player)) {
            past.unnoticed = false;
        } else {
            past.close |= away <= PAST;
        }
    }

    // How it looks

    private Mood mood(AbstractIllager raider, long now) {
        if (camp.carried.containsKey(raider.getUUID())) {
            return Mood.RUNNING;
        }
        return switch (phase) {
            case CALM -> Mood.IDLE;
            case WATCHING -> Mood.WATCHING;
            case THREATENING -> isSpokesman(raider) ? Mood.THREATENING : Mood.LOOMING;
            case STILL -> Mood.STILL;
            case CHASING -> isFree(raider, now) ? Mood.CHASING : Mood.STILL;
            case CELEBRATING -> Mood.CELEBRATING;
            case LETTING_BY -> isSpokesman(raider) ? Mood.NODDING : Mood.WATCHING;
        };
    }

    private void behave(AbstractIllager raider, long now) {
        Manner old = raider.getAttachedOrElse(RaiderSystem.MANNER, Manner.PLAIN);
        Manner manner = old.in(mood(raider, now), now);
        Long until = hush.get(raider.getUUID());
        if (manner.line().isPresent() && (until == null || until <= now)) {
            manner = manner.saying(null);
            hush.remove(raider.getUUID());
        }
        ItemStack loot = camp.carriedBy(raider.getUUID());
        if (loot.isEmpty() != manner.carries().isEmpty()) {
            manner = manner.carrying(loot.isEmpty() ? ItemStack.EMPTY : PackAttachments.toVisible(loot));
        }
        if (manner != old) {
            raider.setAttached(RaiderSystem.MANNER, manner);
        }
        if (phase != Phase.CHASING && raider.getTarget() != null) {
            raider.setTarget(null);
        }
    }

    void say(AbstractIllager raider, Line line, long now, Object... with) {
        Component text = Component.translatable(line.key(raider.getRandom().nextInt(line.versions)), with);
        raider.setAttached(RaiderSystem.MANNER, raider.getAttachedOrElse(RaiderSystem.MANNER, Manner.PLAIN).saying(text));
        hush.put(raider.getUUID(), now + LINE_TICKS);
        raider.playAmbientSound();
    }

    private static void tell(ServerPlayer player, Component message) {
        if (player.connection != null) {
            player.sendOverlayMessage(message);
        }
    }

    BlockPos home() {
        return camp.stash == null ? camp.pos : camp.stash;
    }
}
