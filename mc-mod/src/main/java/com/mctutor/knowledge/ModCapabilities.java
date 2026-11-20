package com.mctutor.knowledge;

import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What can be worked out about any installed mod from the registries
 * and the live recipe list: how much content it adds, which items are tools, weapons, armour and
 * food, which blocks are ores, which creatures are hostile, and which recipe types it uses. Recipe
 * types other than plain crafting are listed as machine recipe types. Cached per
 * server; {@link #clear} on reload.
 */
public final class ModCapabilities
{
    /** Recipe types made at a crafting table rather than in a machine. */
    public static final Set<String> NATIVE_RECIPE_TYPES = Set.of("minecraft:crafting");

    private static final TagKey<Block> FORGE_ORES = BlockTags.create(new ResourceLocation("forge", "ores"));
    private static final Map<String, Profile> CACHE = new ConcurrentHashMap<>();

    public record Profile(String modId, String name, String version, String support, int items, int blocks, int entities,
                          List<String> tools, List<String> weapons, int armor, List<String> food, List<String> ores,
                          List<String> hostiles, Map<String, Integer> recipeTypes, List<String> unsupportedRecipeTypes,
                          List<String> notes)
    {
        public String summary()
        {
            return modId + " [" + support + "] " + items + " items, " + blocks + " blocks, " + entities + " entities"
                    + (tools.isEmpty() ? "" : ", " + tools.size() + " tools")
                    + (weapons.isEmpty() ? "" : ", " + weapons.size() + " weapons")
                    + (food.isEmpty() ? "" : ", " + food.size() + " foods")
                    + (ores.isEmpty() ? "" : ", " + ores.size() + " ores")
                    + (hostiles.isEmpty() ? "" : ", " + hostiles.size() + " hostile mobs")
                    + (unsupportedRecipeTypes.isEmpty() ? "" : "; machine recipe types " + unsupportedRecipeTypes);
        }
    }

    private ModCapabilities()
    {
    }

    public static void clear()
    {
        CACHE.clear();
    }

    public static List<Profile> all(ServerLevel level)
    {
        List<Profile> out = new ArrayList<>();
        for (IModInfo info : ModList.get().getMods())
        {
            out.add(of(level, info.getModId()));
        }
        return out;
    }

    public static Profile of(ServerLevel level, String modId)
    {
        return CACHE.computeIfAbsent(modId, id -> build(level, id));
    }

    private static Profile build(ServerLevel level, String modId)
    {
        String name = modId;
        String version = "";
        var container = ModList.get().getModContainerById(modId);
        if (container.isPresent())
        {
            name = container.get().getModInfo().getDisplayName();
            version = container.get().getModInfo().getVersion().toString();
        }
        int items = 0;
        int blocks = 0;
        int entities = 0;
        int armor = 0;
        List<String> tools = new ArrayList<>();
        List<String> weapons = new ArrayList<>();
        List<String> food = new ArrayList<>();
        List<String> ores = new ArrayList<>();
        List<String> hostiles = new ArrayList<>();
        for (Map.Entry<net.minecraft.resources.ResourceKey<Item>, Item> entry : ForgeRegistries.ITEMS.getEntries())
        {
            ResourceLocation id = entry.getKey().location();
            if (!id.getNamespace().equals(modId))
            {
                continue;
            }
            items++;
            Item item = entry.getValue();
            if (item instanceof DiggerItem)
            {
                tools.add(id.toString());
            }
            else if (item instanceof SwordItem)
            {
                weapons.add(id.toString());
            }
            else if (item instanceof ArmorItem)
            {
                armor++;
            }
            if (item.isEdible())
            {
                food.add(id.toString());
            }
            if (item instanceof BlockItem blockItem && blockItem.getBlock().defaultBlockState().is(FORGE_ORES))
            {
                ores.add(id.toString());
            }
        }
        for (Map.Entry<net.minecraft.resources.ResourceKey<Block>, Block> entry : ForgeRegistries.BLOCKS.getEntries())
        {
            if (entry.getKey().location().getNamespace().equals(modId))
            {
                blocks++;
            }
        }
        for (Map.Entry<net.minecraft.resources.ResourceKey<EntityType<?>>, EntityType<?>> entry : ForgeRegistries.ENTITY_TYPES.getEntries())
        {
            if (entry.getKey().location().getNamespace().equals(modId))
            {
                entities++;
                if (entry.getValue().getCategory() == MobCategory.MONSTER)
                {
                    hostiles.add(entry.getKey().location().toString());
                }
            }
        }
        Map<String, Integer> recipeTypes = new TreeMap<>();
        RegistryAccess access = level.registryAccess();
        for (Recipe<?> recipe : level.getRecipeManager().getRecipes())
        {
            if (!recipe.getId().getNamespace().equals(modId))
            {
                continue;
            }
            ResourceLocation type = ForgeRegistries.RECIPE_TYPES.getKey(recipe.getType());
            if (type != null && !recipe.getResultItem(access).isEmpty())
            {
                recipeTypes.merge(type.toString(), 1, Integer::sum);
            }
        }
        List<String> unsupported = new ArrayList<>();
        for (String type : recipeTypes.keySet())
        {
            if (!NATIVE_RECIPE_TYPES.contains(type))
            {
                unsupported.add(type);
            }
        }
        String support = "auto";
        List<String> notes = List.of();
        return new Profile(modId, name, version, support, items, blocks, entities, List.copyOf(tools), List.copyOf(weapons), armor,
                List.copyOf(food), List.copyOf(ores), List.copyOf(hostiles), Map.copyOf(recipeTypes), List.copyOf(unsupported),
                List.copyOf(notes));
    }
}
