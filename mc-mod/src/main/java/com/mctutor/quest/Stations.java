package com.mctutor.quest;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The block or item that runs each recipe type: the mechanical press for {@code create:pressing},
 * the cutting board for {@code farmersdelight:cutting}. A quest for an item made that way needs the
 * station first, which is how a tutorial reads ("build a press, then press sheets").
 *
 * <p>Known types come from the bundled {@code quest/stations.txt}. Any other type of a mod uses a
 * name heuristic: an item of the same mod whose id contains the type's stem (milling: "mill" finds
 * the millstone), machines first, then the shortest id. Plain crafting has no station.
 */
public final class Stations
{
    static final String RESOURCE = "/quest/stations.txt";
    private static final int MIN_STEM = 4;
    private static Map<String, List<String>> bundled;

    private final Map<String, List<String>> byType = new HashMap<>();
    private final Map<String, PackInputs.ItemInfo> items = new LinkedHashMap<>();
    private final Map<String, List<String>> table;

    public Stations(PackInputs inputs)
    {
        this(inputs, bundled());
    }

    Stations(PackInputs inputs, Map<String, List<String>> table)
    {
        this.table = table;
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

    private List<String> find(String type)
    {
        List<String> listed = table.get(type);
        if (listed != null)
        {
            return listed.stream().filter(items::containsKey).toList();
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

    /** The bundled table, read once. */
    static synchronized Map<String, List<String>> bundled()
    {
        if (bundled == null)
        {
            bundled = parse(Stations.class.getResourceAsStream(RESOURCE));
        }
        return bundled;
    }

    static Map<String, List<String>> parse(InputStream in)
    {
        Map<String, List<String>> out = new HashMap<>();
        if (in == null)
        {
            return out;
        }
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)))
        {
            String line;
            while ((line = reader.readLine()) != null)
            {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#"))
                {
                    continue;
                }
                String[] parts = line.split("\\s+");
                List<String> stations = new ArrayList<>(List.of(parts).subList(1, parts.length));
                out.put(parts[0], List.copyOf(stations));
            }
        }
        catch (IOException e)
        {
            return out;
        }
        return out;
    }
}
