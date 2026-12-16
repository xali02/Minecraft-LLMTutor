package com.mctutor.quest;

import com.mctutor.client.knowledge.RecipeRecord;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits a large chapter into views a player can read, each a line of progress. Advancements
 * group by their branch of the mod's advancement tree (the advancement just below the root);
 * dimensions and bosses form "Exploration". An item joins the section of the quest it follows
 * first (its station, else the first part of its recipe chain), so a machine's page also holds
 * what the machine makes and what is made from that; an item that follows nothing groups by the
 * recipe type that makes it ("Crafting"), or "Gathering" when nothing makes it. Groups below
 * {@link #SECTION_MIN} merge into {@link Chapter#MORE}; then {@link #flowForward} orders the
 * sections and cuts those above {@link #SECTION_MAX}.
 */
public final class Sections
{
    public static final int SECTION_MIN = 3;
    public static final int SECTION_MAX = 20;
    static final String STARTED = "Getting started";

    private Sections()
    {
    }

    /** Sections for {@code quests}; empty when the chapter fits one view. */
    public static List<Chapter.Section> assign(List<Quest> quests, PackInputs inputs, RecipeStats stats)
    {
        if (quests.size() <= SECTION_MAX)
        {
            return List.of();
        }
        Map<String, PackInputs.AdvancementInfo> advancements = new HashMap<>();
        inputs.advancements().forEach(a -> advancements.put(a.id(), a));
        Map<String, String> groupOf = new HashMap<>();
        List<Quest> advancementQuests = quests.stream().filter(q -> q.kind() == QuestKind.ADVANCEMENT).toList();
        advancementGroups(advancementQuests, advancements).forEach((name, ids) -> ids.forEach(id -> groupOf.put(id, name)));
        Map<String, Integer> depth = PrerequisiteGraph.depths(quests);
        List<Quest> byDepth = new ArrayList<>(quests);
        byDepth.sort(Comparator.comparing(q -> depth.getOrDefault(q.id(), 0)));
        for (Quest quest : byDepth)
        {
            if (groupOf.containsKey(quest.id()))
            {
                continue;
            }
            String group = quest.kind().targetsItem() ? quest.prerequisites().stream().map(groupOf::get)
                    .filter(java.util.Objects::nonNull).findFirst().orElse(null) : null;
            groupOf.put(quest.id(), group != null ? group : groupOf(quest, advancements, stats));
        }
        Map<String, List<String>> groups = new LinkedHashMap<>();
        for (Quest quest : quests)
        {
            groups.computeIfAbsent(groupOf.get(quest.id()), k -> new ArrayList<>()).add(quest.id());
        }
        List<String> more = new ArrayList<>();
        List<Chapter.Section> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> group : groups.entrySet())
        {
            if (group.getValue().size() < SECTION_MIN)
            {
                more.addAll(group.getValue());
            }
            else
            {
                out.add(new Chapter.Section(group.getKey(), group.getValue()));
            }
        }
        if (!more.isEmpty())
        {
            // The chapter's first quests (the advancement root) are too few for a section of their own.
            boolean start = more.stream().anyMatch(id -> STARTED.equals(groupOf.get(id)));
            out.add(new Chapter.Section(start ? STARTED : Chapter.MORE, more));
        }
        List<Chapter.Section> ordered = new ArrayList<>(flowForward(out, quests));
        for (int i = 1; i < ordered.size(); i++)
        {
            // Only the first page is the start; a later one holding the root's leftovers is "More".
            Chapter.Section section = ordered.get(i);
            if (section.name().startsWith(STARTED))
            {
                ordered.set(i, new Chapter.Section(Chapter.MORE + section.name().substring(STARTED.length()), section.quests(),
                        section.intro(), section.goal()));
            }
        }
        return ordered;
    }

    /**
     * Sections in the order a player meets them, with no quest needing one of a later section:
     * quests no section lists form a {@link Chapter#MORE} section, sections come after the sections
     * they need ({@link #topological}), a prerequisite found in a later section moves into the earliest section that
     * needs it, and a section above {@link #SECTION_MAX} is cut in depth order, so its first part
     * holds what its second part needs. Empty sections are dropped.
     */
    public static List<Chapter.Section> flowForward(List<Chapter.Section> sections, List<Quest> quests)
    {
        if (sections.isEmpty())
        {
            return sections;
        }
        Map<String, Integer> depth = PrerequisiteGraph.depths(quests);
        List<Chapter.Section> ordered = new ArrayList<>(sections);
        java.util.Set<String> listed = new java.util.HashSet<>();
        sections.forEach(sec -> listed.addAll(sec.quests()));
        List<String> unlisted = quests.stream().map(Quest::id).filter(id -> !listed.contains(id)).toList();
        if (!unlisted.isEmpty())
        {
            ordered.add(new Chapter.Section(Chapter.MORE, unlisted));
        }
        ordered = topological(ordered, quests, depth);
        Map<String, Integer> sectionOf = new HashMap<>();
        for (int i = 0; i < ordered.size(); i++)
        {
            for (String id : ordered.get(i).quests())
            {
                sectionOf.putIfAbsent(id, i);
            }
        }
        Map<String, Quest> byId = new HashMap<>();
        quests.forEach(q -> byId.put(q.id(), q));
        boolean moved = true;
        for (int round = 0; moved && round < quests.size() + 1; round++)
        {
            moved = false;
            for (Quest quest : quests)
            {
                Integer here = sectionOf.get(quest.id());
                if (here == null)
                {
                    continue;
                }
                for (String pre : quest.prerequisites())
                {
                    Integer there = sectionOf.get(pre);
                    if (there != null && there > here)
                    {
                        sectionOf.put(pre, here);
                        moved = true;
                    }
                }
            }
        }
        List<Chapter.Section> out = new ArrayList<>();
        for (int i = 0; i < ordered.size(); i++)
        {
            int index = i;
            List<String> ids = new ArrayList<>(ordered.get(i).quests().stream().filter(id -> sectionOf.get(id) == index).toList());
            // Quests pulled in from later sections, in chapter order.
            for (Quest quest : quests)
            {
                if (sectionOf.get(quest.id()) != null && sectionOf.get(quest.id()) == index && !ids.contains(quest.id()))
                {
                    ids.add(quest.id());
                }
            }
            if (ids.isEmpty())
            {
                continue;
            }
            ids.sort(Comparator.comparing(id -> depth.getOrDefault(id, 0)));
            String name = ordered.get(i).name();
            int parts = (ids.size() + SECTION_MAX - 1) / SECTION_MAX;
            int each = (ids.size() + parts - 1) / parts;
            for (int part = 0; part < parts; part++)
            {
                List<String> slice = ids.subList(part * each, Math.min(ids.size(), (part + 1) * each));
                out.add(new Chapter.Section(parts == 1 ? name : name + " " + (part + 1), slice, ordered.get(i).intro(),
                        parts == 1 ? ordered.get(i).goal() : ""));
            }
        }
        return uniqueNames(out);
    }

    /**
     * Sections ordered so that, where possible, every section comes after the sections whose
     * quests it needs; among the sections that are ready, the one with the shallowest mean depth
     * goes first. Sections that need each other (a cycle) are taken by mean depth.
     */
    static List<Chapter.Section> topological(List<Chapter.Section> sections, List<Quest> quests, Map<String, Integer> depth)
    {
        Map<String, Integer> origin = new HashMap<>();
        for (int i = 0; i < sections.size(); i++)
        {
            for (String id : sections.get(i).quests())
            {
                origin.putIfAbsent(id, i);
            }
        }
        List<java.util.Set<Integer>> needs = new ArrayList<>();
        double[] mean = new double[sections.size()];
        for (int i = 0; i < sections.size(); i++)
        {
            needs.add(new java.util.HashSet<>());
            mean[i] = sections.get(i).quests().stream().mapToInt(id -> depth.getOrDefault(id, 0)).average().orElse(Double.MAX_VALUE);
        }
        for (Quest q : quests)
        {
            Integer here = origin.get(q.id());
            for (String pre : q.prerequisites())
            {
                Integer there = origin.get(pre);
                if (here != null && there != null && !here.equals(there))
                {
                    needs.get(here).add(there);
                }
            }
        }
        List<Chapter.Section> out = new ArrayList<>();
        java.util.Set<Integer> placed = new java.util.HashSet<>();
        while (placed.size() < sections.size())
        {
            int best = -1;
            boolean bestReady = false;
            for (int i = 0; i < sections.size(); i++)
            {
                if (placed.contains(i))
                {
                    continue;
                }
                boolean ready = placed.containsAll(needs.get(i));
                if (best < 0 || ready && !bestReady || ready == bestReady && mean[i] < mean[best])
                {
                    best = i;
                    bestReady = ready;
                }
            }
            placed.add(best);
            out.add(sections.get(best));
        }
        return out;
    }

    private static List<Chapter.Section> uniqueNames(List<Chapter.Section> sections)
    {
        Map<String, Integer> count = new HashMap<>();
        sections.forEach(s -> count.merge(s.name(), 1, Integer::sum));
        Map<String, Integer> seen = new HashMap<>();
        List<Chapter.Section> out = new ArrayList<>();
        for (Chapter.Section section : sections)
        {
            String name = section.name();
            if (count.get(name) > 1)
            {
                name = name + " " + seen.merge(name, 1, Integer::sum);
            }
            out.add(new Chapter.Section(name, section.quests(), section.intro(), section.goal()));
        }
        return out;
    }


    /** Quests and sections after {@link #chain}. */
    public record Chained(List<Quest> quests, List<Chapter.Section> sections)
    {
    }

    /**
     * The chapter as one path, the way a tutorial reads: each section's quests are put in an order
     * that follows their prerequisites (among quests ready to go, the one whose prerequisite came
     * last, so what a station makes follows the station; otherwise the section's order), and each
     * quest then needs the quest before it, across sections too. Every prerequisite the quests had
     * comes earlier on the path, so the path keeps them all. Sections must already flow forward.
     */
    public static Chained chain(List<Chapter.Section> sections, List<Quest> quests)
    {
        Map<String, Quest> byId = new LinkedHashMap<>();
        quests.forEach(q -> byId.put(q.id(), q));
        Map<String, Integer> placedAt = new HashMap<>();
        List<String> path = new ArrayList<>();
        List<Chapter.Section> outSections = new ArrayList<>();
        for (Chapter.Section section : sections)
        {
            List<String> pending = new ArrayList<>(section.quests().stream().filter(byId::containsKey).toList());
            java.util.Set<String> inSection = new java.util.HashSet<>(pending);
            List<String> ordered = new ArrayList<>();
            while (!pending.isEmpty())
            {
                String pick = null;
                int pickScore = Integer.MIN_VALUE;
                for (String id : pending)
                {
                    List<String> pres = byId.get(id).prerequisites();
                    boolean ready = pres.stream().noneMatch(p -> inSection.contains(p) && !placedAt.containsKey(p));
                    if (!ready)
                    {
                        continue;
                    }
                    int score = pres.stream().mapToInt(p -> placedAt.getOrDefault(p, -1)).max().orElse(-1);
                    if (pick == null || score > pickScore)
                    {
                        pick = id;
                        pickScore = score;
                    }
                }
                if (pick == null)
                {
                    pick = pending.get(0); // a cycle: keep the section's order
                }
                pending.remove(pick);
                placedAt.put(pick, path.size());
                path.add(pick);
                ordered.add(pick);
            }
            if (!ordered.isEmpty())
            {
                outSections.add(new Chapter.Section(section.name(), ordered, section.intro(), section.goal()));
            }
        }
        // Quests no section lists keep their place after the path.
        byId.keySet().stream().filter(id -> !placedAt.containsKey(id)).forEach(path::add);
        List<Quest> out = new ArrayList<>();
        for (int i = 0; i < path.size(); i++)
        {
            Quest q = byId.get(path.get(i));
            List<String> pres = i == 0 ? List.of() : List.of(path.get(i - 1));
            out.add(new Quest(q.id(), q.title(), q.description(), q.icon(), q.kind(), q.target(), pres, q.sources(), q.role(),
                    q.tasks(), q.pattern()));
        }
        return new Chained(out, outSections);
    }

    /**
     * {@code sections} with a goal each: a section that has none gets one from its milestone, the
     * deepest core quest of the section (the last listed of equal depth), so every lesson says
     * what the player can do by its end.
     */
    public static List<Chapter.Section> withGoals(List<Chapter.Section> sections, List<Quest> quests)
    {
        Map<String, Quest> byId = new HashMap<>();
        quests.forEach(q -> byId.put(q.id(), q));
        Map<String, Integer> depth = PrerequisiteGraph.depths(quests);
        List<Chapter.Section> out = new ArrayList<>();
        for (Chapter.Section section : sections)
        {
            if (!section.goal().isBlank())
            {
                out.add(section);
                continue;
            }
            Quest milestone = null;
            for (String id : section.quests())
            {
                Quest q = byId.get(id);
                if (q != null && (milestone == null || q.role().locks() && (!milestone.role().locks()
                        || depth.getOrDefault(id, 0) >= depth.getOrDefault(milestone.id(), 0))))
                {
                    milestone = q;
                }
            }
            out.add(milestone == null ? section : new Chapter.Section(section.name(), section.quests(), section.intro(),
                    goal(milestone)));
        }
        return out;
    }

    /** What finishing {@code quest} means, as a lesson goal: "Get Mechanical Press", "Enter The Nether". */
    static String goal(Quest quest)
    {
        String title = quest.title();
        return switch (quest.kind())
        {
            case OBTAIN_ITEM -> "Get " + title;
            case CRAFT_ITEM -> "Craft " + title;
            case ADVANCEMENT -> "Earn the advancement \"" + title + "\"";
            case PLACE_BLOCK -> "Place " + title;
            case BUILD -> "Build " + title;
            case USE_BLOCK, INTERACT -> "Use " + title;
            case CHECKLIST -> "Finish " + title;
            case READ -> "Read " + title;
            case VISIT_DIMENSION, KILL_ENTITY -> title;
        };
    }

    /**
     * Advancement quests by branch: the ancestor just below the root names the group. A group
     * larger than {@link #SECTION_MAX} is split again one level deeper, so a mod whose whole tree
     * hangs off one advancement still gets one section per sub-branch.
     */
    static Map<String, List<String>> advancementGroups(List<Quest> quests, Map<String, PackInputs.AdvancementInfo> advancements)
    {
        Map<String, List<String>> paths = new HashMap<>();
        for (Quest quest : quests)
        {
            List<String> path = new ArrayList<>();
            PackInputs.AdvancementInfo at = advancements.get(quest.target().id());
            for (int guard = 0; at != null && guard < 64; guard++)
            {
                path.add(0, at.id());
                at = at.parent() == null ? null : advancements.get(at.parent());
            }
            paths.put(quest.id(), path);
        }
        Map<String, List<String>> out = new LinkedHashMap<>();
        split(quests.stream().map(Quest::id).toList(), 1, paths, advancements, out, "Getting started");
        return out;
    }

    private static void split(List<String> ids, int level, Map<String, List<String>> paths,
                              Map<String, PackInputs.AdvancementInfo> advancements, Map<String, List<String>> out, String here)
    {
        Map<String, List<String>> byNode = new LinkedHashMap<>();
        for (String id : ids)
        {
            List<String> path = paths.get(id);
            String key = path.size() > level ? path.get(level) : "";
            byNode.computeIfAbsent(key, k -> new ArrayList<>()).add(id);
        }
        for (Map.Entry<String, List<String>> entry : byNode.entrySet())
        {
            String name = entry.getKey().isEmpty() ? here : titleOf(entry.getKey(), advancements);
            if (!entry.getKey().isEmpty() && entry.getValue().size() > SECTION_MAX && level < 12)
            {
                split(entry.getValue(), level + 1, paths, advancements, out, name);
            }
            else
            {
                out.computeIfAbsent(name, k -> new ArrayList<>()).addAll(entry.getValue());
            }
        }
    }

    private static String titleOf(String id, Map<String, PackInputs.AdvancementInfo> advancements)
    {
        PackInputs.AdvancementInfo info = advancements.get(id);
        return info == null || info.title() == null ? MilestoneRanker.titleCase(PackInputs.path(id)) : info.title();
    }

    static String groupOf(Quest quest, Map<String, PackInputs.AdvancementInfo> advancements, RecipeStats stats)
    {
        return switch (quest.kind())
        {
            case VISIT_DIMENSION, KILL_ENTITY -> "Exploration";
            case ADVANCEMENT -> branch(quest.target().id(), advancements);
            case OBTAIN_ITEM, CRAFT_ITEM ->
            {
                List<RecipeRecord> recipes = stats.producing(quest.target().id());
                yield recipes.isEmpty() ? "Gathering" : recipeGroup(recipes.get(0).type());
            }
            default -> Chapter.MORE;
        };
    }

    static String recipeGroup(String type)
    {
        return switch (type)
        {
            case "minecraft:crafting" -> "Crafting";
            case "minecraft:smelting", "minecraft:blasting", "minecraft:smoking", "minecraft:campfire_cooking" -> "Smelting";
            default -> MilestoneRanker.titleCase(PackInputs.path(type).replace("_recipe", ""));
        };
    }

    /** The title of the advancement just below the root on the way to {@code id}; the root itself starts the mod. */
    static String branch(String id, Map<String, PackInputs.AdvancementInfo> advancements)
    {
        PackInputs.AdvancementInfo at = advancements.get(id);
        if (at == null || at.parent() == null)
        {
            return "Getting started";
        }
        for (int guard = 0; guard < 64; guard++)
        {
            PackInputs.AdvancementInfo parent = advancements.get(at.parent());
            if (parent == null || parent.parent() == null)
            {
                return at.title() == null ? "Advancements" : at.title();
            }
            at = parent;
        }
        return "Advancements";
    }
}
