package com.mctutor.quest;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The block or item that runs each recipe type. A quest for an item made that way needs the
 * station first, which is how a tutorial reads ("build the machine, then make what it makes").
 *
 * <p>Stations come from the game ({@link PackInputs#stations()}: JEI's recipe catalysts when JEI
 * runs, else the item a recipe type shows as its toast symbol). A type the game says nothing about
 * uses a name heuristic: an item of the same mod whose id contains the type's stem (milling: "mill"
 * finds a millstone), machines first, then the shortest id. Plain crafting has no station.
 */
public final class Stations
{
    private static final int MIN_STEM = 4;

    private final Map<String, List<String>> byType = new HashMap<>();
    private final Map<String, PackInputs.ItemInfo> items = new LinkedHashMap<>();
    private final Map<String, List<String>> fromGame;

    public Stations(PackInputs inputs)
    {
        this.fromGame = inputs.stations();
        inputs.items().forEach(i -> items.put(i.id(), i));
    }

    /** Station items of {@code recipeType} that exist in the pack; empty for crafting or when none is found. */
    public List<String> of(String recipeType)
    {
        if (recipeType == null || recipeType.equals("minecraft:crafting"))
        {
            return List.of();
        }
        return byType.computeIfAbsent(recipeType, this::find);
    }

    /** Whether the game itself names the station of {@code recipeType} (rather than the heuristic). */
    public boolean fromGame(String recipeType)
    {
        List<String> listed = fromGame.get(recipeType);
        return listed != null && listed.stream().anyMatch(items::containsKey);
    }

    private List<String> find(String type)
    {
        if (fromGame(type))
        {
            return fromGame.get(type).stream().filter(items::containsKey).distinct().toList();
        }
        String stem = stem(type);
        if (stem.length() < MIN_STEM)
        {
            return List.of();
        }
        String mod = PackInputs.namespace(type);
        return items.values().stream()
                .filter(i -> i.modId().equals(mod) && PackInputs.path(i.id()).contains(stem))
                .filter(i -> !MilestoneRanker.decorative(i.id()))
                .sorted(Comparator.comparing((PackInputs.ItemInfo i) -> !i.machine())
                        .thenComparing(i -> i.id().length()).thenComparing(PackInputs.ItemInfo::id))
                .limit(1).map(PackInputs.ItemInfo::id).toList();
    }

    /** "pressing" gives "press", "milling" gives "mill", "mana_infusion" gives "mana_infusion". */
    static String stem(String type)
    {
        String path = PackInputs.path(type).toLowerCase(Locale.ROOT).replace("_recipe", "");
        path = path.substring(path.lastIndexOf('/') + 1);
        if (path.endsWith("ing") && path.length() > 5)
        {
            path = path.substring(0, path.length() - 3);
            // cutting -> cutt -> cut; milling -> mill keeps its double l
            if (path.length() > 3 && path.charAt(path.length() - 1) == path.charAt(path.length() - 2)
                    && "tpnmgdb".indexOf(path.charAt(path.length() - 1)) >= 0)
            {
                path = path.substring(0, path.length() - 1);
            }
        }
        return path;
    }
}
