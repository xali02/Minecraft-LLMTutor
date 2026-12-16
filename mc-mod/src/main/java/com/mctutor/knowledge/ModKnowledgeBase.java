package com.mctutor.knowledge;

import com.mojang.logging.LogUtils;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Retrieval layer over everything the game knows about its content, vanilla and modded alike:
 * one document per item, block, creature and mod, built lazily from the live registries, tags
 * and recipe list of a level (client or server), so a newly installed mod is covered without
 * a hand-written guide. Callers retrieve the documents matching a query or an id. Rebuilt after
 * {@link #invalidate} (new recipes or a datapack reload).
 */
public final class ModKnowledgeBase
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_TEXT = 420;
    private static final TagKey<Block> FORGE_ORES = BlockTags.create(new ResourceLocation("forge", "ores"));

    public enum Kind { ITEM, BLOCK, ENTITY, MOD }

    public record Doc(String id, Kind kind, String mod, String text)
    {
    }

    private static volatile Bm25Index<Doc> index;

    private ModKnowledgeBase()
    {
    }

    private static volatile Map<String, List<Doc>> byId;

    /** Drops the index; the next use rebuilds it (datapack reload, new recipes from the server). */
    public static void invalidate()
    {
        index = null;
        byId = null;
        ModCapabilities.clear();
    }

    public static List<Bm25Index.Hit<Doc>> search(Level level, String query, int limit)
    {
        return index(level).search(query, limit);
    }

    /** The documents about one id (an item and its block can both have one). */
    public static List<Doc> byId(Level level, String id)
    {
        Map<String, List<Doc>> ids = byId;
        if (ids == null)
        {
            Map<String, List<Doc>> built = new HashMap<>();
            index(level).documents().forEach(d -> built.computeIfAbsent(d.id(), k -> new ArrayList<>()).add(d));
            ids = built;
            byId = built;
        }
        return ids.getOrDefault(id, List.of());
    }

    /**
     * The built index, for reading from another thread: searching it does not touch the game.
     * Call on the thread that owns {@code level}, since building reads its recipes.
     */
    public static Bm25Index<Doc> snapshot(Level level)
    {
        return index(level);
    }

    /**
     * The text of every document by id ({@code <item>}, {@code block:<id>}, {@code entity:<id>},
     * {@code mod:<id>}), for reading from another thread. Call on the thread that owns {@code level}.
     */
    public static Map<String, String> texts(Level level)
    {
        Map<String, String> out = new HashMap<>();
        index(level).documents().forEach(d -> out.merge(d.id(), d.text(), (a, b) -> a + " | " + b));
        return out;
    }

    public static int size(Level level)
    {
        return index(level).size();
    }

    private static Bm25Index<Doc> index(Level level)
    {
        Bm25Index<Doc> current = index;
        if (current == null)
        {
            long start = System.nanoTime();
            current = build(level);
            index = current;
            LOGGER.info("Knowledge index built: {} documents in {} ms", current.size(), (System.nanoTime() - start) / 1_000_000);
        }
        return current;
    }

    private static Bm25Index<Doc> build(Level level)
    {
        Bm25Index<Doc> out = new Bm25Index<>();
        RegistryAccess access = level.registryAccess();
        Map<Item, List<String>> madeBy = new HashMap<>();
        Map<Item, Integer> usedIn = new HashMap<>();
        for (Recipe<?> recipe : level.getRecipeManager().getRecipes())
        {
            ItemStack result = recipe.getResultItem(access);
            ResourceLocation type = ForgeRegistries.RECIPE_TYPES.getKey(recipe.getType());
            if (result.isEmpty() || type == null)
            {
                continue;
            }
            List<String> via = madeBy.computeIfAbsent(result.getItem(), k -> new ArrayList<>());
            if (via.size() < 3)
            {
                via.add(how(type, recipe, result.getCount()));
            }
            for (Ingredient ingredient : recipe.getIngredients())
            {
                ItemStack[] options = ingredient.getItems();
                if (options.length > 0)
                {
                    usedIn.merge(options[0].getItem(), 1, Integer::sum);
                }
            }
        }
        for (var entry : ForgeRegistries.ITEMS.getEntries())
        {
            Item item = entry.getValue();
            ResourceLocation id = entry.getKey().location();
            StringBuilder text = new StringBuilder(id + " \"" + item.getDescription().getString() + "\" item from " + id.getNamespace());
            if (item instanceof DiggerItem digger)
            {
                text.append("; tool tier ").append(digger.getTier().getLevel()).append(" speed ").append(digger.getTier().getSpeed());
            }
            if (item instanceof SwordItem sword)
            {
                text.append("; melee weapon damage ").append(sword.getDamage());
            }
            FoodProperties food = item.getFoodProperties(new ItemStack(item), null);
            if (food != null)
            {
                text.append("; food, restores ").append(food.getNutrition()).append(" hunger");
            }
            int burn = ForgeHooks.getBurnTime(new ItemStack(item), null);
            if (burn > 0)
            {
                text.append("; fuel, burns ").append(burn / 200.0).append(" smelts");
            }
            if (item instanceof BlockItem blockItem)
            {
                text.append("; places block ").append(ForgeRegistries.BLOCKS.getKey(blockItem.getBlock()));
            }
            List<String> via = madeBy.get(item);
            if (via != null)
            {
                text.append("; made by ").append(String.join(" | ", via));
            }
            else
            {
                text.append("; no recipe makes it (gather, mine, loot or trade)");
            }
            if (usedIn.containsKey(item))
            {
                text.append("; ingredient in ").append(usedIn.get(item)).append(" recipes");
            }
            add(out, id.toString(), Kind.ITEM, id.getNamespace(), text);
        }
        for (var entry : ForgeRegistries.BLOCKS.getEntries())
        {
            Block block = entry.getValue();
            ResourceLocation id = entry.getKey().location();
            BlockState state = block.defaultBlockState();
            if (state.isAir())
            {
                continue;
            }
            StringBuilder text = new StringBuilder(id + " \"" + block.getName().getString() + "\" block from " + id.getNamespace());
            text.append("; ").append(harvest(state));
            if (state.is(FORGE_ORES))
            {
                text.append("; ore (mine it and smelt the drop)");
            }
            add(out, "block:" + id, Kind.BLOCK, id.getNamespace(), text);
        }
        for (var entry : ForgeRegistries.ENTITY_TYPES.getEntries())
        {
            EntityType<?> type = entry.getValue();
            ResourceLocation id = entry.getKey().location();
            StringBuilder text = new StringBuilder(id + " \"" + type.getDescription().getString() + "\" creature from "
                    + id.getNamespace() + ", category " + type.getCategory().getName());
            if (isLiving(type))
            {
                @SuppressWarnings("unchecked")
                AttributeSupplier attributes = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
                text.append("; health ").append(attributes.getBaseValue(Attributes.MAX_HEALTH));
                if (attributes.hasAttribute(Attributes.ATTACK_DAMAGE))
                {
                    text.append(", attack ").append(attributes.getBaseValue(Attributes.ATTACK_DAMAGE));
                }
            }
            add(out, "entity:" + id, Kind.ENTITY, id.getNamespace(), text);
        }
        for (ModCapabilities.Profile profile : ModCapabilities.all(level))
        {
            add(out, "mod:" + profile.modId(), Kind.MOD, profile.modId(), new StringBuilder("mod " + profile.name() + " ("
                    + profile.modId() + "): " + profile.summary()));
        }
        return out;
    }

    private static boolean isLiving(EntityType<?> type)
    {
        try
        {
            @SuppressWarnings("unchecked")
            EntityType<? extends LivingEntity> living = (EntityType<? extends LivingEntity>) type;
            return DefaultAttributes.hasSupplier(living);
        }
        catch (ClassCastException error)
        {
            return false;
        }
    }

    private static void add(Bm25Index<Doc> index, String id, Kind kind, String mod, StringBuilder text)
    {
        String body = text.length() > MAX_TEXT ? text.substring(0, MAX_TEXT) + "..." : text.toString();
        index.add(new Doc(id, kind, mod, body), body);
    }

    private static String how(ResourceLocation type, Recipe<?> recipe, int count)
    {
        Map<String, Integer> parts = new LinkedHashMap<>();
        for (Ingredient ingredient : recipe.getIngredients())
        {
            ItemStack[] options = ingredient.getItems();
            if (options.length > 0)
            {
                ResourceLocation key = ForgeRegistries.ITEMS.getKey(options[0].getItem());
                parts.merge(key + (options.length > 1 ? "(or similar)" : ""), 1, Integer::sum);
            }
        }
        StringBuilder out = new StringBuilder();
        String t = type.toString();
        out.append("minecraft:crafting".equals(t) ? "crafting" : t);
        out.append(" makes ").append(count).append(" from ");
        parts.forEach((name, n) -> out.append(n).append("x ").append(name).append(' '));
        return out.toString().trim();
    }

    private static String harvest(BlockState state)
    {
        List<String> tools = new ArrayList<>();
        if (state.is(BlockTags.MINEABLE_WITH_PICKAXE)) tools.add("pickaxe");
        if (state.is(BlockTags.MINEABLE_WITH_AXE)) tools.add("axe");
        if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) tools.add("shovel");
        if (state.is(BlockTags.MINEABLE_WITH_HOE)) tools.add("hoe");
        String tier = state.is(BlockTags.NEEDS_DIAMOND_TOOL) ? "diamond" : state.is(BlockTags.NEEDS_IRON_TOOL) ? "iron"
                : state.is(BlockTags.NEEDS_STONE_TOOL) ? "stone" : "any";
        StringBuilder out = new StringBuilder();
        out.append(tools.isEmpty() ? "no preferred tool" : "mined fastest with " + String.join("/", tools));
        out.append(state.requiresCorrectToolForDrops() ? "; drops only with the right tool (tier " + tier + ")" : "; drops by hand");
        return out.toString();
    }
}
