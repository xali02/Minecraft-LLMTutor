package com.mctutor.quest;

import com.mctutor.client.knowledge.RecipeExporter;
import com.mctutor.client.knowledge.TagExporter;
import com.mctutor.knowledge.guide.ModGuides;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraftforge.common.Tags;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Reads {@link PackInputs} from the running game. Works on either side: the client passes its
 * synced level, dimension list and advancement tree; GameTests pass the server's. Must run on
 * the thread that owns the level, since it reads the recipe manager and registries.
 */
public final class LivePackInputs
{
    /** A monster this tough counts as a boss even without the {@code forge:bosses} tag. */
    static final double BOSS_HEALTH = 150;

    private LivePackInputs()
    {
    }

    public static PackInputs collect(Level level, Collection<ResourceKey<Level>> dimensions,
                                     Collection<Advancement> advancements)
    {
        return collect(level, dimensions, advancements, Map.of());
    }

    /**
     * @param catalysts recipe type to the items JEI shows as its catalysts (client only, when JEI
     *                  runs); they come before what the recipes themselves report
     */
    public static PackInputs collect(Level level, Collection<ResourceKey<Level>> dimensions,
                                     Collection<Advancement> advancements, Map<String, List<String>> catalysts)
    {
        List<String> dims = dimensions.stream().map(k -> k.location().toString()).sorted().toList();
        return new PackInputs(mods(), items(), RecipeExporter.export(level), TagExporter.export(),
                advancements(advancements), dims, bosses(), skipped(), stations(level, catalysts), blockStates());
    }

    /**
     * The station of each recipe type as the game reports it: JEI's catalysts when given, else the
     * item the type's recipes show as their toast symbol. Every recipe has a toast symbol; the one
     * plain crafting recipes show is the default, so a type whose recipes show only that says
     * nothing and is left to the name heuristic in {@link Stations}.
     */
    static Map<String, List<String>> stations(Level level, Map<String, List<String>> catalysts)
    {
        Map<String, Map<String, Integer>> votes = new HashMap<>();
        for (Recipe<?> recipe : level.getRecipeManager().getRecipes())
        {
            ResourceLocation type = ForgeRegistries.RECIPE_TYPES.getKey(recipe.getType());
            if (type == null)
            {
                continue;
            }
            try
            {
                ResourceLocation symbol = ForgeRegistries.ITEMS.getKey(recipe.getToastSymbol().getItem());
                if (symbol != null && !recipe.getToastSymbol().isEmpty())
                {
                    votes.computeIfAbsent(type.toString(), k -> new HashMap<>()).merge(symbol.toString(), 1, Integer::sum);
                }
            }
            catch (RuntimeException | LinkageError error)
            {
                // a recipe whose toast symbol needs a client or a level it does not have
            }
        }
        ResourceLocation craftingType = ForgeRegistries.RECIPE_TYPES.getKey(RecipeType.CRAFTING);
        String handSymbol = craftingType == null ? null : top(votes.getOrDefault(craftingType.toString(), Map.of()));
        Map<String, List<String>> out = new TreeMap<>();
        votes.forEach((type, symbols) ->
        {
            String symbol = top(symbols);
            if (symbol != null && !symbol.equals(handSymbol))
            {
                out.put(type, List.of(symbol));
            }
        });
        catalysts.forEach((type, items) ->
        {
            List<String> merged = new ArrayList<>(items);
            out.getOrDefault(type, List.of()).stream().filter(s -> !merged.contains(s)).forEach(merged::add);
            if (!merged.isEmpty())
            {
                out.put(type, List.copyOf(merged));
            }
        });
        return out;
    }

    /** The most counted key; on a tie the first in id order. */
    private static String top(Map<String, Integer> counts)
    {
        String best = null;
        for (Map.Entry<String, Integer> e : new TreeMap<>(counts).entrySet())
        {
            if (best == null || e.getValue() > counts.get(best))
            {
                best = e.getKey();
            }
        }
        return best;
    }

    /** Block-state properties and their values of every block an item places. */
    static Map<String, Map<String, List<String>>> blockStates()
    {
        Map<String, Map<String, List<String>>> out = new HashMap<>();
        for (Item item : ForgeRegistries.ITEMS.getValues())
        {
            if (!(item instanceof BlockItem blockItem))
            {
                continue;
            }
            Block block = blockItem.getBlock();
            ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
            if (id == null || block.getStateDefinition().getProperties().isEmpty())
            {
                continue;
            }
            Map<String, List<String>> properties = new LinkedHashMap<>();
            for (Property<?> property : block.getStateDefinition().getProperties())
            {
                properties.put(property.getName(), values(property));
            }
            out.put(id.toString(), properties);
        }
        return out;
    }

    private static <T extends Comparable<T>> List<String> values(Property<T> property)
    {
        return property.getPossibleValues().stream().map(property::getName).toList();
    }

    public static List<PackInputs.ModInfo> mods()
    {
        List<PackInputs.ModInfo> out = new ArrayList<>();
        for (IModInfo mod : ModList.get().getMods())
        {
            List<String> deps = mod.getDependencies().stream().filter(IModInfo.ModVersion::isMandatory)
                    .map(IModInfo.ModVersion::getModId).filter(id -> !id.equals(mod.getModId())).distinct().toList();
            out.add(new PackInputs.ModInfo(mod.getModId(), mod.getDisplayName(), mod.getVersion().toString(), deps));
        }
        out.sort(Comparator.comparing(PackInputs.ModInfo::id));
        return out;
    }

    /** The bundled and user mod guides, searched within one mod. */
    public static GuideHowTo.Search guides()
    {
        return new GuideHowTo.Search()
        {
            @Override
            public List<com.mctutor.knowledge.guide.GuideSection> search(String modId, String query, int limit)
            {
                return ModGuides.library().search(query, limit, mod -> mod.equals(modId));
            }

            @Override
            public List<com.mctutor.knowledge.guide.GuideSection> all(String modId)
            {
                return ModGuides.library().sections(modId);
            }
        };
    }

    public static Set<String> skipped()
    {
        return ModGuides.library().skipped().keySet();
    }

    static List<PackInputs.ItemInfo> items()
    {
        List<PackInputs.ItemInfo> out = new ArrayList<>();
        for (var entry : ForgeRegistries.ITEMS.getEntries())
        {
            ResourceLocation id = entry.getKey().location();
            Item item = entry.getValue();
            boolean machine = item instanceof BlockItem block && block.getBlock() instanceof EntityBlock;
            ResourceLocation placed = item instanceof BlockItem block ? ForgeRegistries.BLOCKS.getKey(block.getBlock()) : null;
            String name;
            try
            {
                name = new ItemStack(item).getHoverName().getString();
            }
            catch (RuntimeException error)
            {
                name = id.getPath();
            }
            out.add(new PackInputs.ItemInfo(id.toString(), id.getNamespace(), name, machine,
                    placed == null ? "" : placed.toString()));
        }
        out.sort(Comparator.comparing(PackInputs.ItemInfo::id));
        return out;
    }

    static List<PackInputs.EntityInfo> bosses()
    {
        List<PackInputs.EntityInfo> out = new ArrayList<>();
        for (var entry : ForgeRegistries.ENTITY_TYPES.getEntries())
        {
            EntityType<?> type = entry.getValue();
            if (type.is(Tags.EntityTypes.BOSSES) || (type.getCategory() == MobCategory.MONSTER && health(type) >= BOSS_HEALTH))
            {
                out.add(new PackInputs.EntityInfo(entry.getKey().location().toString(), type.getDescription().getString()));
            }
        }
        out.sort(Comparator.comparing(PackInputs.EntityInfo::id));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static double health(EntityType<?> type)
    {
        try
        {
            EntityType<? extends LivingEntity> living = (EntityType<? extends LivingEntity>) type;
            return DefaultAttributes.hasSupplier(living)
                    ? DefaultAttributes.getSupplier(living).getBaseValue(Attributes.MAX_HEALTH) : 0;
        }
        catch (RuntimeException error)
        {
            return 0;
        }
    }

    public static List<PackInputs.AdvancementInfo> advancements(Collection<Advancement> all)
    {
        List<PackInputs.AdvancementInfo> out = new ArrayList<>();
        for (Advancement advancement : all)
        {
            ResourceLocation id = advancement.getId();
            if (id == null || id.getPath().startsWith("recipes/"))
            {
                continue;
            }
            DisplayInfo display = advancement.getDisplay();
            String parent = advancement.getParent() == null ? null : advancement.getParent().getId().toString();
            if (display == null || display.isHidden())
            {
                out.add(new PackInputs.AdvancementInfo(id.toString(), parent, null, null, null, null));
                continue;
            }
            ResourceLocation icon = ForgeRegistries.ITEMS.getKey(display.getIcon().getItem());
            out.add(new PackInputs.AdvancementInfo(id.toString(), parent, display.getTitle().getString(),
                    display.getDescription().getString(), icon == null ? null : icon.toString(),
                    display.getFrame().getName()));
        }
        out.sort(Comparator.comparing(PackInputs.AdvancementInfo::id));
        return out;
    }
}
