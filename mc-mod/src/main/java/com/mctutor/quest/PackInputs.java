package com.mctutor.quest;

import com.mctutor.client.knowledge.RecipeRecord;
import com.mctutor.client.knowledge.TagRecord;

import java.util.List;
import java.util.Set;

/**
 * Everything the quest builder reads about a modpack, as plain data. Collected from the live
 * game by {@link LivePackInputs}; built by hand in tests.
 *
 * @param skipped library mods that never get a chapter ({@code mod_guides/skipped.txt})
 */
public record PackInputs(List<ModInfo> mods, List<ItemInfo> items, List<RecipeRecord> recipes, List<TagRecord> tags,
                         List<AdvancementInfo> advancements, List<String> dimensions, List<EntityInfo> bosses,
                         Set<String> skipped)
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

    /** A registered item; {@code machine} when it places a block with a block entity. */
    public record ItemInfo(String id, String modId, String name, boolean machine)
    {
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
