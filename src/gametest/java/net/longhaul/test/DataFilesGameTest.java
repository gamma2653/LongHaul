package net.longhaul.test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.longhaul.LongHaul;
import net.longhaul.config.LongHaulConfig;
import net.longhaul.road.Deliveries;
import net.longhaul.works.BedrollBlock;
import net.longhaul.works.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;

/**
 * The mod's recipes, advancements, loot tables and tags. Minecraft reads those itself, and a mistake in one is only a
 * line in the log, or nothing at all.
 */
public class DataFilesGameTest {
    /** Blocks that drop nothing on purpose. None of them has an item. */
    private static final Set<Block> NO_DROPS = Set.of(ModBlocks.BRIDGE_DECK, ModBlocks.STEW_POT, ModBlocks.KIT_CANVAS_STAIRS,
            ModBlocks.KIT_CANVAS_SLAB, ModBlocks.KIT_BEDROLL, ModBlocks.KIT_CRAFTING_TABLE, ModBlocks.KIT_CAMPFIRE);

    /** The mod's own data files in a folder such as {@code recipe}, in any namespace. */
    private static Map<Identifier, JsonElement> files(String folder) {
        Path root = FabricLoader.getInstance().getModContainer(LongHaul.MOD_ID).orElseThrow().findPath("data").orElseThrow();
        Map<Identifier, JsonElement> out = new TreeMap<>();
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".json")).toList()) {
                String name = root.relativize(path).toString().replace('\\', '/');
                int slash = name.indexOf('/');
                String rest = name.substring(slash + 1, name.length() - ".json".length());
                if (slash > 0 && rest.startsWith(folder + "/")) {
                    out.put(Identifier.fromNamespaceAndPath(name.substring(0, slash), rest.substring(folder.length() + 1)),
                            JsonParser.parseString(Files.readString(path)));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out;
    }

    private static void walk(JsonElement json, Consumer<JsonElement> visitor) {
        visitor.accept(json);
        if (json.isJsonArray()) {
            json.getAsJsonArray().forEach(e -> walk(e, visitor));
        } else if (json.isJsonObject()) {
            json.getAsJsonObject().entrySet().forEach(e -> walk(e.getValue(), visitor));
        }
    }

    /** All text in some JSON, for fields that take one id or a list of them. Nothing for a missing field. */
    private static List<String> strings(JsonElement json) {
        List<String> out = new ArrayList<>();
        if (json != null) {
            walk(json, e -> {
                if (e.isJsonPrimitive() && e.getAsJsonPrimitive().isString()) {
                    out.add(e.getAsString());
                }
            });
        }
        return out;
    }

    /** Whether there is something with this id, or anything in this tag if it starts with a #. */
    private static <T> boolean exists(Registry<T> registry, String reference) {
        if (reference.startsWith("#")) {
            return registry.getTagOrEmpty(TagKey.create(registry.key(), Identifier.parse(reference.substring(1)))).iterator().hasNext();
        }
        return registry.containsKey(Identifier.parse(reference));
    }

    private static boolean isRecipe(MinecraftServer server, Identifier id) {
        return server.getRecipeManager().byKey(ResourceKey.create(Registries.RECIPE, id)).isPresent();
    }

    /** Recipes and advancements only name tags of items. A pattern such as "#D#" is no tag: those have a colon. */
    private static void checkItemTags(String file, JsonElement json, List<String> problems) {
        for (String text : strings(json)) {
            if (text.startsWith("#") && text.contains(":") && !exists(BuiltInRegistries.ITEM, text)) {
                problems.add(file + " names " + text + ", which has no items");
            }
        }
    }

    private static void finish(GameTestHelper helper, List<String> problems) {
        helper.assertTrue(problems.isEmpty(), String.join("; ", problems));
        helper.succeed();
    }

    /** The recipe book only shows what an advancement or a rank has unlocked. */
    @GameTest
    public void everyRecipeCanBeLearned(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        List<String> problems = new ArrayList<>();

        Set<Identifier> byRank = new HashSet<>();
        for (int rank = 1; rank <= LongHaulConfig.DEFAULT.ranks().size(); rank++) {
            for (String name : Deliveries.learned(rank)) {
                byRank.add(LongHaul.id(name));
                if (!isRecipe(server, LongHaul.id(name))) {
                    problems.add("rank " + rank + " teaches " + name + ", which is no recipe");
                }
            }
        }

        Set<Identifier> byAdvancement = new HashSet<>();
        files("advancement").forEach((id, json) -> {
            String file = "advancement " + id;
            JsonObject advancement = json.getAsJsonObject();
            if (server.getAdvancements().get(id) == null) {
                problems.add(file + " was not loaded, the log says why");
            }
            if (advancement.has("parent") && server.getAdvancements().get(Identifier.parse(advancement.get("parent").getAsString())) == null) {
                problems.add(file + " has a parent that doesn't exist");
            }
            checkItemTags(file, json, problems);

            List<String> gives = advancement.has("rewards") ? strings(advancement.getAsJsonObject("rewards").get("recipes")) : List.of();
            for (String recipe : gives) {
                Identifier given = Identifier.parse(recipe);
                byAdvancement.add(given);
                if (!isRecipe(server, given)) {
                    problems.add(file + " unlocks " + recipe + ", which is no recipe");
                }
                if (byRank.contains(given)) {
                    problems.add(file + " unlocks " + recipe + ", which comes with a rank");
                }
            }
            checkUnlock(file, advancement, gives, problems);
        });

        Map<Identifier, JsonElement> recipes = files("recipe");
        helper.assertFalse(recipes.isEmpty(), "found no recipes");
        recipes.forEach((id, json) -> {
            if (!isRecipe(server, id)) {
                problems.add("recipe " + id + " was not loaded, the log says why");
            }
            if (!byAdvancement.contains(id) && !byRank.contains(id)) {
                problems.add("nothing unlocks recipe " + id + ": it needs a file in advancement/recipes");
            }
            checkItemTags("recipe " + id, json, problems);
        });
        finish(helper, problems);
    }

    /** Knowing the recipe already is one way to be done with an unlock. It must be the same recipe, and not the only way. */
    private static void checkUnlock(String file, JsonObject advancement, List<String> gives, List<String> problems) {
        Set<String> known = new HashSet<>();
        for (Map.Entry<String, JsonElement> entry : advancement.getAsJsonObject("criteria").entrySet()) {
            JsonObject criterion = entry.getValue().getAsJsonObject();
            if (criterion.get("trigger").getAsString().equals("minecraft:recipe_unlocked")) {
                known.add(entry.getKey());
                if (!gives.containsAll(strings(criterion.getAsJsonObject("conditions").get("recipes")))) {
                    problems.add(file + " waits for another recipe than it unlocks");
                }
            }
        }
        if (known.isEmpty()) {
            return;
        }
        // Without requirements, every criterion has to be met.
        boolean shut = !advancement.has("requirements");
        if (!shut) {
            for (JsonElement group : advancement.getAsJsonArray("requirements")) {
                shut |= known.containsAll(strings(group));
            }
        }
        if (shut) {
            problems.add(file + " only unlocks its recipe for those who know it");
        }
    }

    @GameTest
    public void everyBlockGivesItselfBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 3, 4));
        List<String> problems = new ArrayList<>();
        Map<Identifier, JsonElement> tables = files("loot_table");

        for (Block block : BuiltInRegistries.BLOCK) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            if (!id.getNamespace().equals(LongHaul.MOD_ID)) {
                continue;
            }
            boolean hasTable = tables.containsKey(LongHaul.id("blocks/" + id.getPath()));
            if (NO_DROPS.contains(block)) {
                if (hasTable) {
                    problems.add(id + " should drop nothing, but has a loot table");
                }
                continue;
            }
            if (!hasTable) {
                problems.add(id + " has no loot table. If it should drop nothing, add it to NO_DROPS");
                continue;
            }
            BlockState state = block.defaultBlockState();
            if (block == ModBlocks.BEDROLL) {
                // Two blocks, one item.
                state = state.setValue(BedrollBlock.PART, BedPart.HEAD);
            }
            level.setBlockAndUpdate(pos, state);
            level.destroyBlock(pos, true);
            List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(2));
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (drops.stream().noneMatch(drop -> drop.getItem().is(item))) {
                problems.add(id + " doesn't drop itself");
            }
            drops.forEach(ItemEntity::discard);
        }

        for (Identifier id : tables.keySet()) {
            if (id.getPath().startsWith("chests/")) {
                level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
                RandomizableContainer.setBlockEntityLootTable(level, level.getRandom(), pos, ResourceKey.create(Registries.LOOT_TABLE, id));
                // Looking inside fills it.
                if (!(level.getBlockEntity(pos) instanceof ChestBlockEntity chest) || chest.isEmpty()) {
                    problems.add("loot table " + id + " leaves a chest empty");
                }
                level.removeBlock(pos, false);
            }
        }
        finish(helper, problems);
    }

    @GameTest
    public void tagsAndLootNameRealThings(GameTestHelper helper) {
        List<String> problems = new ArrayList<>();
        files("tags").forEach((file, json) -> {
            int slash = file.getPath().indexOf('/');
            String kind = file.getPath().substring(0, Math.max(slash, 0));
            Identifier tag = Identifier.fromNamespaceAndPath(file.getNamespace(), file.getPath().substring(slash + 1));
            switch (kind) {
                case "item" -> checkTag(BuiltInRegistries.ITEM, tag, json, problems);
                case "block" -> checkTag(BuiltInRegistries.BLOCK, tag, json, problems);
                default -> problems.add("tags/" + file.getPath() + " is for neither items nor blocks. If that is right, teach this test about it");
            }
        });

        files("loot_table").forEach((id, json) -> {
            String path = id.getPath();
            if (path.startsWith("blocks/") && !BuiltInRegistries.BLOCK.containsKey(Identifier.fromNamespaceAndPath(id.getNamespace(), path.substring("blocks/".length())))) {
                problems.add("loot table " + id + " is for a block that doesn't exist");
            }
            walk(json, part -> {
                if (!part.isJsonObject()) {
                    return;
                }
                JsonObject object = part.getAsJsonObject();
                if (strings(object.get("type")).contains("minecraft:item")) {
                    strings(object.get("name")).stream().filter(name -> !exists(BuiltInRegistries.ITEM, name))
                            .forEach(name -> problems.add("loot table " + id + " gives " + name + ", which doesn't exist"));
                }
                strings(object.get("blocks")).stream().filter(name -> !exists(BuiltInRegistries.BLOCK, name))
                        .forEach(name -> problems.add("loot table " + id + " asks for " + name + ", which doesn't exist"));
            });
        });
        finish(helper, problems);
    }

    /** One entry that doesn't exist costs the whole tag. */
    private static <T> void checkTag(Registry<T> registry, Identifier tag, JsonElement json, List<String> problems) {
        for (JsonElement value : json.getAsJsonObject().getAsJsonArray("values")) {
            String entry;
            if (value.isJsonObject()) {
                JsonObject object = value.getAsJsonObject();
                if (object.has("required") && !object.get("required").getAsBoolean()) {
                    continue;
                }
                entry = object.get("id").getAsString();
            } else {
                entry = value.getAsString();
            }
            if (!exists(registry, entry)) {
                problems.add("tag " + tag + " names " + entry + ", which doesn't exist");
            }
        }
        if (!exists(registry, "#" + tag)) {
            problems.add("tag " + tag + " is empty or was not loaded");
        }
    }
}
