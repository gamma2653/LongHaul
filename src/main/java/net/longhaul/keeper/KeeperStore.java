package net.longhaul.keeper;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.longhaul.LongHaul;
import net.longhaul.keeper.Minding.Kind;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** What every player has left with every keeper, bought from them today, and done for them. In the Overworld, like the outposts. */
public final class KeeperStore extends SavedData {
    /**
     * A stack that a keeper is working through, one item after another.
     *
     * @param id      tells a player's jobs at one keeper apart
     * @param input   what was left
     * @param result  what one item of it becomes
     * @param started game time
     * @param ticks   how long one item takes
     * @param taken   how many of the input's items have been collected as results
     */
    public record Job(int id, Kind kind, ItemStackTemplate input, ItemStackTemplate result, long started, int ticks, int taken) {
        static final Codec<Job> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.optionalFieldOf("id", 0).forGetter(Job::id),
                Kind.CODEC.optionalFieldOf("kind", Kind.SMELTING).forGetter(Job::kind),
                ItemStackTemplate.CODEC.fieldOf("input").forGetter(Job::input),
                ItemStackTemplate.CODEC.fieldOf("result").forGetter(Job::result),
                Codec.LONG.optionalFieldOf("started", 0L).forGetter(Job::started),
                Codec.INT.optionalFieldOf("ticks", 200).forGetter(Job::ticks),
                Codec.INT.optionalFieldOf("taken", 0).forGetter(Job::taken)
        ).apply(i, Job::new));

        /** Items of the input that are finished and not collected. Each is worth one {@link #result}. */
        public int ready(long now) {
            return Minding.ready(input.count(), started, ticks, taken, now);
        }

        /** Items of the input that still have to be done. */
        public int unfinished(long now) {
            return input.count() - Math.max(taken, Minding.done(input.count(), started, ticks, now));
        }

        /** Until all of it is done. */
        public long ticksLeft(long now) {
            return Math.max(0, started + (long) input.count() * ticks - now);
        }

        Job withTaken(int all) {
            return new Job(id, kind, input, result, started, ticks, all);
        }
    }

    /**
     * One player's business with one keeper.
     *
     * @param day    the day {@code bought} is about
     * @param bought how many lots of each good
     * @param requests ids of the {@link Request}s that are finished
     */
    private record Account(List<Job> jobs, long day, Map<Identifier, Integer> bought, List<String> requests) {
        static final Account EMPTY = new Account(List.of(), 0, Map.of(), List.of());
        static final Codec<Account> CODEC = RecordCodecBuilder.create(i -> i.group(
                Job.CODEC.listOf().optionalFieldOf("jobs", List.of()).forGetter(Account::jobs),
                Codec.LONG.optionalFieldOf("day", 0L).forGetter(Account::day),
                Codec.unboundedMap(Identifier.CODEC, Codec.INT).optionalFieldOf("bought", Map.of()).forGetter(Account::bought),
                Codec.STRING.listOf().optionalFieldOf("requests", List.of()).forGetter(Account::requests)
        ).apply(i, Account::new));
    }

    public static final Codec<KeeperStore> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.unboundedMap(Codec.STRING, Account.CODEC).optionalFieldOf("accounts", Map.of()).forGetter(s -> s.accounts)
    ).apply(i, KeeperStore::new));
    private static final SavedDataType<KeeperStore> TYPE = new SavedDataType<>(LongHaul.id("keepers"), KeeperStore::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    private final Map<String, Account> accounts;

    public KeeperStore() {
        this(Map.of());
    }

    private KeeperStore(Map<String, Account> accounts) {
        this.accounts = new HashMap<>(accounts);
    }

    public static KeeperStore get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    private Account account(int outpost, UUID player) {
        return accounts.getOrDefault(outpost + "/" + player, Account.EMPTY);
    }

    private void save(int outpost, UUID player, Account account) {
        if (account.jobs.isEmpty() && account.bought.isEmpty() && account.requests.isEmpty()) {
            accounts.remove(outpost + "/" + player);
        } else {
            accounts.put(outpost + "/" + player, account);
        }
        setDirty();
    }

    /** Oldest first. */
    public List<Job> jobs(int outpost, UUID player) {
        return account(outpost, player).jobs;
    }

    public void setJobs(int outpost, UUID player, List<Job> jobs) {
        Account old = account(outpost, player);
        save(outpost, player, new Account(List.copyOf(jobs), old.day, old.bought, old.requests));
    }

    void addJob(int outpost, UUID player, Minding.Plan plan, ItemStackTemplate input, long now) {
        List<Job> jobs = new ArrayList<>(jobs(outpost, player));
        int id = jobs.stream().mapToInt(Job::id).max().orElse(0) + 1;
        jobs.add(new Job(id, plan.kind(), input, plan.result(), now, plan.ticks(), 0));
        setJobs(outpost, player, jobs);
    }

    /** How many lots of a good the player has had here on this day. */
    public int bought(int outpost, UUID player, Identifier item, long day) {
        Account account = account(outpost, player);
        return account.day == day ? account.bought.getOrDefault(item, 0) : 0;
    }

    void addBought(int outpost, UUID player, Identifier item, long day) {
        Account old = account(outpost, player);
        Map<Identifier, Integer> bought = new HashMap<>(old.day == day ? old.bought : Map.of());
        bought.merge(item, 1, Integer::sum);
        save(outpost, player, new Account(old.jobs, day, Map.copyOf(bought), old.requests));
    }

    /** Ids of the requests this player has finished here, oldest first. */
    public List<String> requests(int outpost, UUID player) {
        return account(outpost, player).requests;
    }

    void addRequest(int outpost, UUID player, String request) {
        Account old = account(outpost, player);
        List<String> requests = new ArrayList<>(old.requests);
        requests.add(request);
        save(outpost, player, new Account(old.jobs, old.day, old.bought, List.copyOf(requests)));
    }
}
