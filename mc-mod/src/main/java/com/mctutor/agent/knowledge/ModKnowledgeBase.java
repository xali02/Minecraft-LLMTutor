package com.mctutor.agent.knowledge;

import com.mctutor.agent.adapter.AdapterRegistry;
import com.mctutor.agent.adapter.MachineSpec;
import com.mctutor.agent.adapter.ModAdapter;
import com.mctutor.agent.adapter.ModCapabilities;
import com.mctutor.agent.combat.CombatProfile;
import com.mctutor.agent.combat.CombatProfiles;
import com.mojang.logging.LogUtils;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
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
 * Retrieval layer over everything the server knows about its content, vanilla and modded alike:
 * one document per item, block, creature, machine, adapter note and mod. Built lazily from the
 * live registries, tags and recipe list, so a newly installed mod is covered without an adapter.
 * The planner retrieves the documents matching a goal instead of receiving the whole game.
 * Rebuilt after {@link #invalidate} (datapack reload).
 */
public final class ModKnowledgeBase
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MAX_TEXT = 420;
    private static final TagKey<Block> FORGE_ORES = BlockTags.create(new ResourceLocation("forge", "ores"));

    public enum Kind { ITEM, BLOCK, ENTITY, MACHINE, NOTE, MOD }

    public record Doc(String id, Kind kind, String mod, String text)
    {
    }

    private static volatile Bm25Index<Doc> index;

    private ModKnowledgeBase()
    {
    }

    public static void invalidate()
    {
        index = null;
    }

    public static List<Bm25Index.Hit<Doc>> search(ServerLevel level, String query, int limit)
    {
        return index(level).search(query, limit);
    }

    /** The documents about one id (an item and its block can both have one). */
    public static List<Doc> byId(ServerLevel level, String id)
    {
        return index(level).documents().stream().filter(d -> d.id().equals(id)).toList();
    }

    public static int size(ServerLevel level)
    {
        return index(level).size();
    }

    private static Bm25Index<Doc> index(ServerLevel level)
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

    private static Bm25Index<Doc> build(ServerLevel level)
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
                text.append("; ore (mine with gather_blocks; smelt the drop with smelt_item)");
            }
            AdapterRegistry.machineFor(block).ifPresent(m -> text.append("; machine for ").append(m.kind())
                    .append(" (smelt_item uses it)"));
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
            CombatProfiles.get(id.toString()).ifPresent(p -> text.append("; combat: ").append(describe(p)));
            add(out, "entity:" + id, Kind.ENTITY, id.getNamespace(), text);
        }
        for (MachineSpec machine : AdapterRegistry.machines())
        {
            add(out, "machine:" + machine.kind() + ":" + machine.blocks(), Kind.MACHINE, machine.mod(), new StringBuilder(
                    "machine " + machine.kind() + " blocks " + machine.blocks() + " runs " + machine.recipeType()
                            + " recipes; operate with smelt_item (input, fuel, output handled)"));
        }
        for (var mod : AdapterRegistry.byMod().entrySet())
        {
            for (ModAdapter adapter : mod.getValue())
            {
                int n = 0;
                for (String note : adapter.notes())
                {
                    add(out, "note:" + adapter.source() + "#" + n++, Kind.NOTE, adapter.mod(), new StringBuilder(adapter.mod() + " note: " + note));
                }
                for (ModAdapter.ItemNote item : adapter.items())
                {
                    add(out, "note:" + item.item(), Kind.NOTE, adapter.mod(), new StringBuilder(item.item() + " roles " + item.roles()
                            + ": " + item.notes()));
                }
            }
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
        boolean machine = AdapterRegistry.machines().stream().anyMatch(m -> m.recipeType().equals(type));
        out.append(switch (t)
        {
            case "minecraft:crafting" -> "crafting (craft_item)";
            default -> machine ? t + " in a machine (smelt_item)" : t + " (no skill for this recipe type yet)";
        });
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
        AdapterRegistry.protectedBy(state).ifPresent(source -> out.append("; PROTECTED, never mine (").append(source).append(')'));
        return out.toString();
    }

    private static String describe(CombatProfile p)
    {
        return p.attack() + " attacker, threat " + p.threat() + "/10, tactic " + p.tactic()
                + (p.mechanics().isBlank() ? "" : ", " + p.mechanics());
    }
}
