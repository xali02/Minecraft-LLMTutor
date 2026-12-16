package com.mctutor.quest;

import com.mctutor.client.knowledge.RecipeRecord;
import com.mctutor.client.knowledge.TagRecord;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Everything the quest builder reads about a modpack, as plain data. Collected from the live
 * game by {@link LivePackInputs}; built by hand in tests.
 *
 * @param skipped     library mods that never get a chapter ({@code mod_guides/skipped.txt})
 * @param stations    recipe type to the items whose blocks run it, as the game reports them (JEI
 *                    recipe catalysts, or the recipes' own toast symbol); a type missing here
 *                    falls back to the name heuristic in {@link Stations}
 * @param blockStates block id to its block-state properties and their values, for blocks that have any
 */
public record PackInputs(List<ModInfo> mods, List<ItemInfo> items, List<RecipeRecord> recipes, List<TagRecord> tags,
                         List<AdvancementInfo> advancements, List<String> dimensions, List<EntityInfo> bosses,
                         Set<String> skipped, Map<String, List<String>> stations,
                         Map<String, Map<String, List<String>>> blockStates)
{
    /** Mods that are part of the game itself and never get a chapter. */
    public static final Set<String> PLATFORM = Set.of("minecraft", "forge", "mctutor");

    public PackInputs
    {
        mods = mods == null ? List.of() : List.copyOf(mods);
        items = items == null ? List.of() : List.copyOf(items);
        recipes = recipes == null ? List.of() : List.copyOf(recipes);
        tags = tags == null ? List.of() : List.copyOf(tags);
        advancements = advancements == null ? List.of() : List.copyOf(advancements);
        dimensions = dimensions == null ? List.of() : List.copyOf(dimensions);
        bosses = bosses == null ? List.of() : List.copyOf(bosses);
        skipped = skipped == null ? Set.of() : Set.copyOf(skipped);
        stations = stations == null ? Map.of() : Map.copyOf(stations);
        blockStates = blockStates == null ? Map.of() : Map.copyOf(blockStates);
    }

    /** A pack without station or block-state facts: the name heuristic finds every station. */
    public PackInputs(List<ModInfo> mods, List<ItemInfo> items, List<RecipeRecord> recipes, List<TagRecord> tags,
                      List<AdvancementInfo> advancements, List<String> dimensions, List<EntityInfo> bosses,
                      Set<String> skipped)
    {
        this(mods, items, recipes, tags, advancements, dimensions, bosses, skipped, null, null);
    }

    /** A loaded mod; {@code dependencies} are the mandatory mod ids from its mods.toml. */
    public record ModInfo(String id, String name, String version, List<String> dependencies)
    {
        public ModInfo
        {
            name = name == null || name.isBlank() ? id : name;
            version = version == null ? "" : version;
            dependencies = dependencies == null ? List.of() : List.copyOf(dependencies);
        }
    }

    /**
     * A registered item; {@code machine} when it places a block with a block entity, {@code block}
     * the id of the block it places (empty when it places none).
     */
    public record ItemInfo(String id, String modId, String name, boolean machine, String block)
    {
        public ItemInfo
        {
            block = block == null ? "" : block;
        }

        /** An item that places no block. */
        public ItemInfo(String id, String modId, String name, boolean machine)
        {
            this(id, modId, name, machine, "");
        }
    }

    /**
     * An advancement; {@code title} is null when it has no display. {@code icon} is the item id it
     * shows and {@code frame} is {@code task}, {@code goal} or {@code challenge}.
     */
    public record AdvancementInfo(String id, String parent, String title, String description, String icon, String frame)
    {
    }

    /** A creature; for bosses only. */
    public record EntityInfo(String id, String name)
    {
    }

    /** This pack with other station facts. */
    public PackInputs withStations(Map<String, List<String>> newStations)
    {
        return new PackInputs(mods, items, recipes, tags, advancements, dimensions, bosses, skipped, newStations, blockStates);
    }

    public static String namespace(String id)
    {
        int colon = id.indexOf(':');
        return colon < 0 ? "minecraft" : id.substring(0, colon);
    }

    public static String path(String id)
    {
        int colon = id.indexOf(':');
        return colon < 0 ? id : id.substring(colon + 1);
    }
}
