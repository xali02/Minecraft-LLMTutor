package com.mctutor.quest;

import com.mctutor.client.knowledge.IngredientRef;
import com.mctutor.client.knowledge.RecipeRecord;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the game itself says about one mod, as prompt text for the tutorial pass: its items (best
 * first, as {@link MilestoneRanker} ranks them, with the block each places, whether it is a
 * machine and how it is made), the recipe types that make them and the station of each, block
 * states of its machines, its advancements, dimensions and bosses, and the small tags its recipes
 * use. Every id the text names is in {@link #ids()}: the ids the model may use. Nothing here is
 * written by hand; it all comes from {@link PackInputs}.
 */
public final class TutorialFacts
{
    /** Ranked items listed, best first. */
    static final int ITEMS = 140;
    /** Machines of the mod listed besides the ranked items. */
    static final int MACHINES = 60;
    static final int ADVANCEMENTS = 80;
    static final int RECIPES_PER_ITEM = 2;
    static final int TAG_MEMBERS = 4;
    static final int STATE_VALUES = 8;
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_/.-]+");

    private final String modId;
    private final String text;
    private final Set<String> ids;
    private final Map<String, String> names;
    private final Map<String, String> itemOfBlock;
    private final Map<String, String> blockOfItem;

    private TutorialFacts(String modId, String text, Set<String> ids, Map<String, String> names,
                          Map<String, String> itemOfBlock, Map<String, String> blockOfItem)
    {
        this.modId = modId;
        this.text = text;
        this.ids = ids;
        this.names = names;
        this.itemOfBlock = itemOfBlock;
        this.blockOfItem = blockOfItem;
    }

    public String modId()
    {
        return modId;
    }

    /** The facts as prompt text. */
    public String text()
    {
        return text;
    }

    /** Every id the facts name (items, blocks, advancements, dimensions, creatures, tag members). */
    public Set<String> ids()
    {
        return ids;
    }

    /** {@code ids()} plus every id found in {@code more} (guide passages or knowledge documents shown too). */
    public Set<String> idsWith(String more)
    {
        Set<String> out = new LinkedHashSet<>(ids);
        Matcher m = ID.matcher(more == null ? "" : more);
        while (m.find())
        {
            out.add(m.group());
        }
        return out;
    }

    /** The display name of an item, or a readable form of the id. */
    public String name(String id)
    {
        return names.getOrDefault(id, MilestoneRanker.titleCase(PackInputs.path(id)));
    }

    /** The item that places {@code blockId}, or null. */
    public String itemOf(String blockId)
    {
        return itemOfBlock.get(blockId);
    }

    /** The block {@code itemId} places, or null. */
    public String blockOf(String itemId)
    {
        return blockOfItem.get(itemId);
    }

    /** The facts of {@code modId}; the ids of {@code draft} (its skeleton chapter, may be null) are listed too. */
    public static TutorialFacts of(SkeletonBuilder builder, String modId, Chapter draft)
    {
        PackInputs inputs = builder.inputs();
        RecipeStats stats = builder.stats();
        Map<String, PackInputs.ItemInfo> items = new HashMap<>();
        Map<String, String> names = new HashMap<>();
        Map<String, String> itemOfBlock = new HashMap<>();
        Map<String, String> blockOfItem = new HashMap<>();
        for (PackInputs.ItemInfo item : inputs.items())
        {
            items.put(item.id(), item);
            names.put(item.id(), item.name());
            if (!item.block().isEmpty())
            {
                blockOfItem.put(item.id(), item.block());
                itemOfBlock.putIfAbsent(item.block(), item.id());
            }
        }
        Set<String> ids = new LinkedHashSet<>();
        StringBuilder out = new StringBuilder();

        // The mod.
        PackInputs.ModInfo mod = inputs.mods().stream().filter(m -> m.id().equals(modId)).findFirst().orElse(null);
        List<PackInputs.ItemInfo> own = inputs.items().stream().filter(i -> i.modId().equals(modId)).toList();
        List<RecipeRecord> making = inputs.recipes().stream()
                .filter(r -> r.resultId() != null && PackInputs.namespace(r.resultId()).equals(modId)).toList();
        List<PackInputs.AdvancementInfo> advancements = inputs.advancements().stream()
                .filter(a -> PackInputs.namespace(a.id()).equals(modId) && a.title() != null && !a.title().isBlank()).toList();
        List<String> dimensions = inputs.dimensions().stream().filter(d -> PackInputs.namespace(d).equals(modId)).toList();
        List<PackInputs.EntityInfo> bosses = inputs.bosses().stream().filter(b -> PackInputs.namespace(b.id()).equals(modId)).toList();
        out.append("Mod: ").append(mod == null ? modId : mod.name()).append(" (").append(modId).append(")");
        if (mod != null && !mod.version().isEmpty())
        {
            out.append(", version ").append(mod.version());
        }
        if (mod != null && !mod.dependencies().isEmpty())
        {
            out.append(", needs ").append(String.join(", ", mod.dependencies()));
        }
        out.append(".\n").append(own.size()).append(" items (").append(own.stream().filter(PackInputs.ItemInfo::machine).count())
                .append(" machines with a block entity), ").append(making.size()).append(" recipes make them, ")
                .append(advancements.size()).append(" advancements, ").append(dimensions.size()).append(" dimensions, ")
                .append(bosses.size()).append(" bosses.\n");

        // Recipe types and their stations.
        Map<String, Integer> types = new TreeMap<>();
        making.forEach(r -> types.merge(r.type(), 1, Integer::sum));
        out.append("\nRecipe types that make its items (type: station; recipes):\n");
        for (Map.Entry<String, Integer> type : types.entrySet())
        {
            List<String> stations = builder.stations().of(type.getKey());
            String station = type.getKey().equals("minecraft:crafting") ? "crafting grid, no station"
                    : stations.isEmpty() ? "station not known" : "station " + String.join(" + ", stations)
                    + (builder.stations().fromGame(type.getKey()) ? "" : " (guessed from the name)");
            out.append("- ").append(type.getKey()).append(": ").append(station).append("; ").append(type.getValue()).append('\n');
            ids.addAll(stations);
        }

        // Items, best first, then machines (one per colour or wood family), stations and draft items not ranked high enough.
        List<String> listed = new ArrayList<>();
        builder.candidates(modId).stream().filter(c -> c.kind().targetsItem()).limit(ITEMS).forEach(c -> listed.add(c.target()));
        Set<String> families = new HashSet<>();
        listed.forEach(id -> families.add(MilestoneRanker.variantKey(id)));
        own.stream().filter(PackInputs.ItemInfo::machine).map(PackInputs.ItemInfo::id).filter(id -> !listed.contains(id))
                .filter(id -> !MilestoneRanker.decorative(id)).filter(id -> families.add(MilestoneRanker.variantKey(id)))
                .limit(MACHINES).forEach(listed::add);
        types.keySet().forEach(t -> builder.stations().of(t).stream()
                .filter(s -> PackInputs.namespace(s).equals(modId) && !listed.contains(s)).forEach(listed::add));
        if (draft != null)
        {
            for (Quest q : draft.quests())
            {
                if (q.kind().targetsItem() && !listed.contains(q.target().id()))
                {
                    listed.add(q.target().id());
                }
            }
        }
        Map<String, Integer> variants = new HashMap<>();
        own.forEach(i -> variants.merge(MilestoneRanker.variantKey(i.id()), 1, Integer::sum));
        Set<String> tags = new LinkedHashSet<>();
        out.append("\nItems, most important first: id \"name\" [machine: places a block with a block entity; block <id>: "
                + "the block it places]; how it is made; how many recipes use it:\n");
        for (String id : listed)
        {
            PackInputs.ItemInfo info = items.get(id);
            if (info == null)
            {
                continue;
            }
            ids.add(id);
            out.append("- ").append(id).append(" \"").append(info.name()).append('"');
            List<String> marks = new ArrayList<>();
            if (info.machine())
            {
                marks.add("machine");
            }
            if (!info.block().isEmpty())
            {
                marks.add(info.block().equals(id) ? "block" : "block " + info.block());
                ids.add(info.block());
            }
            int family = variants.getOrDefault(MilestoneRanker.variantKey(id), 1);
            if (family > 1)
            {
                marks.add((family - 1) + " colour or wood variants");
            }
            if (!marks.isEmpty())
            {
                out.append(" [").append(String.join(", ", marks)).append(']');
            }
            List<RecipeRecord> recipes = stats.producing(id);
            if (recipes.isEmpty())
            {
                out.append("; no recipe: found, mined, looted or traded");
            }
            else
            {
                List<String> how = new ArrayList<>();
                for (RecipeRecord recipe : recipes.stream().sorted(Comparator.comparing(
                        (RecipeRecord r) -> !r.type().equals("minecraft:crafting"))).limit(RECIPES_PER_ITEM).toList())
                {
                    List<String> parts = new ArrayList<>();
                    for (IngredientRef ingredient : recipe.ingredients())
                    {
                        String part = ingredient.isItem() ? ingredient.id() : "#" + ingredient.id();
                        if (!parts.contains(part))
                        {
                            parts.add(part);
                        }
                        if (ingredient.isItem())
                        {
                            ids.add(ingredient.id());
                        }
                        else
                        {
                            tags.add(ingredient.id());
                        }
                    }
                    how.add(parts.isEmpty() ? recipe.type() : recipe.type() + " from " + String.join(", ", parts));
                }
                out.append("; ").append(String.join(" | ", how));
            }
            int uses = stats.globalUses(id);
            if (uses > 0)
            {
                out.append("; used by ").append(uses).append(" recipes");
            }
            out.append('\n');
        }

        // Block states of listed machines, for build patterns.
        List<String> states = new ArrayList<>();
        for (String id : listed)
        {
            PackInputs.ItemInfo info = items.get(id);
            if (info == null || !info.machine() || info.block().isEmpty())
            {
                continue;
            }
            Map<String, List<String>> properties = inputs.blockStates().getOrDefault(info.block(), Map.of());
            if (!properties.isEmpty())
            {
                List<String> parts = new ArrayList<>();
                properties.forEach((name, values) -> parts.add(name + "=" + String.join("|",
                        values.subList(0, Math.min(values.size(), STATE_VALUES)))));
                states.add("- " + info.block() + ": " + String.join("; ", parts));
            }
        }
        if (!states.isEmpty())
        {
            out.append("\nBlock states of its machines (property=values), for build patterns:\n");
            states.forEach(s -> out.append(s).append('\n'));
        }

        if (!advancements.isEmpty())
        {
            out.append("\nAdvancements: id \"title\": description; after <parent>; shows <item>:\n");
            for (PackInputs.AdvancementInfo a : advancements.stream().limit(ADVANCEMENTS).toList())
            {
                ids.add(a.id());
                out.append("- ").append(a.id()).append(" \"").append(a.title()).append("\": ")
                        .append(a.description() == null ? "" : a.description().replace('\n', ' '));
                if (a.parent() != null)
                {
                    out.append("; after ").append(a.parent());
                }
                if (a.icon() != null)
                {
                    out.append("; shows ").append(a.icon());
                    ids.add(a.icon());
                }
                if ("challenge".equals(a.frame()))
                {
                    out.append("; challenge");
                }
                out.append('\n');
            }
        }
        if (!dimensions.isEmpty())
        {
            out.append("\nDimensions: ").append(String.join(", ", dimensions)).append('\n');
            ids.addAll(dimensions);
        }
        if (!bosses.isEmpty())
        {
            out.append("\nBosses:\n");
            bosses.forEach(b -> out.append("- ").append(b.id()).append(" \"").append(b.name()).append("\"\n"));
            bosses.forEach(b -> ids.add(b.id()));
        }

        // Tags its listed recipes use, with their members when there are few.
        List<String> tagLines = new ArrayList<>();
        for (String tag : tags)
        {
            List<String> members = stats.tagMembers(tag);
            if (!members.isEmpty() && members.size() <= TAG_MEMBERS)
            {
                tagLines.add("- #" + tag + ": " + String.join(", ", members));
                ids.addAll(members);
            }
        }
        if (!tagLines.isEmpty())
        {
            out.append("\nSmall tags its recipes use (tag: members):\n");
            tagLines.forEach(t -> out.append(t).append('\n'));
        }
        if (draft != null)
        {
            for (Quest q : draft.quests())
            {
                ids.add(q.target().id());
                ids.add(q.icon());
            }
        }
        return new TutorialFacts(modId, out.toString(), Set.copyOf(ids), names, itemOfBlock, blockOfItem);
    }

    /**
     * The draft chapter as prompt text: lessons with their goal, each quest as {@code kind target
     * "title" after <targets>}.
     */
    public static String draft(Chapter chapter)
    {
        StringBuilder out = new StringBuilder();
        Map<String, Quest> byId = new LinkedHashMap<>();
        chapter.quests().forEach(q -> byId.put(q.id(), q));
        for (Chapter.Section view : chapter.views())
        {
            out.append("Lesson \"").append(view.name()).append('"');
            if (!view.goal().isBlank())
            {
                out.append(" (goal: ").append(view.goal()).append(')');
            }
            out.append(":\n");
            for (String id : view.quests())
            {
                Quest q = byId.get(id);
                if (q == null)
                {
                    continue;
                }
                out.append("- ").append(TutorialPlan.shortKind(q.kind())).append(' ').append(q.target().id())
                        .append(" \"").append(q.title()).append('"');
                if (!q.prerequisites().isEmpty())
                {
                    out.append(" after ").append(String.join(", ", q.prerequisites().stream()
                            .map(p -> byId.containsKey(p) ? byId.get(p).target().id() : p).toList()));
                }
                out.append('\n');
            }
        }
        return out.toString();
    }
}
