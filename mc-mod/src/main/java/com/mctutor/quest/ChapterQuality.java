package com.mctutor.quest;

import com.mctutor.client.knowledge.IngredientRef;
import com.mctutor.client.knowledge.RecipeRecord;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Generic quality numbers of one chapter, the same for every mod, logged to compare runs and
 * checked by the GameTests:
 * <ul>
 * <li>lessons with a goal;</li>
 * <li>item quests that come after the quests providing their stations and parts (the item's own
 * station, the stations of machine-made parts, and the parts of its main recipe), unless the two
 * need each other. A quest for the item, or one placing its block, gives an item; an advancement
 * showing a station of the mod gives that station;</li>
 * <li>non-item quests whose check can complete: the advancement, dimension, creature or block
 * exists, a placed or built block can be placed, a checklist has tasks that can complete;</li>
 * <li>quests that carry a guide passage, and quests linked to no other;</li>
 * <li>lessons of 6 or more quests, and how many of them are at least 3 columns deep (reported,
 * not part of the score: a tree of recipes can be wide by nature);</li>
 * <li>lessons with a step other than obtaining or crafting an item, when the mod has machines.</li>
 * </ul>
 */
public record ChapterQuality(String modId, String author, int lessons, int withGoal, int quests, int itemQuests,
                             int ordered, int nonItemQuests, int completable, int guided, int isolated,
                             boolean machines, int actionLessons, int bigLessons, int deepLessons, List<String> problems)
{
    /** The mean of the shares (1 is best): goals, order, checks, guide passages, linked quests and, with machines, action lessons. */
    public double score()
    {
        List<Double> parts = new ArrayList<>(List.of(share(withGoal, lessons), share(ordered, itemQuests),
                share(completable, nonItemQuests), share(guided, quests), 1 - share(isolated, quests, 0)));
        if (machines)
        {
            parts.add(share(actionLessons, lessons));
        }
        return parts.stream().mapToDouble(Double::doubleValue).average().orElse(0);
    }

    private static double share(int part, int whole)
    {
        return share(part, whole, 1);
    }

    private static double share(int part, int whole, double empty)
    {
        return whole == 0 ? empty : part / (double) whole;
    }

    /** One log line: {@code Quality <mod> [author]: score ... | lessons ... }. */
    public String line()
    {
        return String.format(java.util.Locale.ROOT, "Quality %s [%s]: score %.2f | goals %d/%d lessons | order %d/%d items "
                        + "| checks %d/%d | guide %d/%d | isolated %d | action lessons %s | deep lessons %d/%d",
                modId, author, score(), withGoal, lessons, ordered, itemQuests, completable, nonItemQuests, guided, quests,
                isolated, machines ? actionLessons + "/" + lessons : "n/a", deepLessons, bigLessons);
    }

    public static ChapterQuality of(Chapter chapter, SkeletonBuilder builder, QuestValidator.Registry registry)
    {
        List<String> problems = new ArrayList<>();
        List<Chapter.Section> views = chapter.views();
        int withGoal = (int) views.stream().filter(v -> !v.goal().isBlank()).count();
        views.stream().filter(v -> v.goal().isBlank())
                .forEach(v -> problems.add(chapter.modId() + " lesson '" + v.name() + "' has no goal"));

        Map<String, Quest> byId = new HashMap<>();
        chapter.quests().forEach(q -> byId.put(q.id(), q));
        Map<String, String> itemOfBlock = new HashMap<>();
        builder.inputs().items().stream().filter(i -> !i.block().isEmpty()).forEach(i -> itemOfBlock.putIfAbsent(i.block(), i.id()));
        // What gives an item: a quest for the item, else one that places its block.
        Map<String, String> provider = new HashMap<>();
        Map<String, String> itemOfQuest = new HashMap<>();
        chapter.quests().stream().filter(q -> q.kind().targetsItem()).forEach(q -> provider.putIfAbsent(q.target().id(), q.id()));
        chapter.quests().stream().filter(q -> q.kind() == QuestKind.PLACE_BLOCK || q.kind() == QuestKind.BUILD)
                .filter(q -> itemOfBlock.containsKey(q.target().id()))
                .forEach(q -> provider.putIfAbsent(itemOfBlock.get(q.target().id()), q.id()));
        provider.forEach((item, quest) -> itemOfQuest.putIfAbsent(quest, item));
        // A station may also come with an advancement that shows it, when it is the mod's own and not used everywhere.
        Map<String, String> stationProvider = new HashMap<>(provider);
        chapter.quests().stream().filter(q -> q.kind() == QuestKind.ADVANCEMENT && q.icon() != null)
                .filter(q -> PackInputs.namespace(q.icon()).equals(chapter.modId()) && !builder.ubiquitous(q.icon()))
                .forEach(q ->
                {
                    stationProvider.putIfAbsent(q.icon(), q.id());
                    itemOfQuest.putIfAbsent(q.id(), q.icon());
                });

        int itemQuests = 0;
        int ordered = 0;
        for (Quest q : chapter.quests())
        {
            if (!q.kind().targetsItem())
            {
                continue;
            }
            itemQuests++;
            String item = q.target().id();
            Set<String> ancestors = ancestors(chapter, q.id());
            Set<String> stations = builder.chainStations(item);
            boolean ok = true;
            for (String needed : needs(builder, item))
            {
                String p = (stations.contains(needed) ? stationProvider : provider).get(needed);
                if (p == null || p.equals(q.id()) || ancestors.contains(p))
                {
                    continue;
                }
                String otherItem = itemOfQuest.get(p);
                if (otherItem != null && needs(builder, otherItem).contains(item))
                {
                    continue; // they need each other: either order is right
                }
                ok = false;
                problems.add(q.id() + " needs " + needed + " but does not come after " + p);
            }
            if (ok)
            {
                ordered++;
            }
        }

        int nonItem = 0;
        int completable = 0;
        for (Quest q : chapter.quests())
        {
            if (q.kind().targetsItem())
            {
                continue;
            }
            nonItem++;
            String why = cannotComplete(q, registry);
            if (why == null)
            {
                completable++;
            }
            else
            {
                problems.add(q.id() + ": " + why);
            }
        }

        int guided = (int) chapter.quests().stream().filter(q -> q.sources().stream().anyMatch(s -> s.startsWith("guide:"))).count();
        Set<String> needed = new HashSet<>();
        chapter.quests().forEach(q -> needed.addAll(q.prerequisites()));
        int isolated = chapter.quests().size() < 2 ? 0 : (int) chapter.quests().stream()
                .filter(q -> q.prerequisites().isEmpty() && !needed.contains(q.id())).count();
        String modId = chapter.modId();
        boolean machines = builder.inputs().items().stream().anyMatch(i -> i.modId().equals(modId) && i.machine());
        int action = 0;
        int big = 0;
        int deep = 0;
        for (Chapter.Section view : views)
        {
            if (view.quests().stream().map(byId::get).anyMatch(q -> q != null && !q.kind().targetsItem() && q.kind() != QuestKind.READ))
            {
                action++;
            }
            List<Quest> inView = view.quests().stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
            if (inView.size() >= 6)
            {
                big++;
                int columns = PrerequisiteGraph.depths(inView).values().stream().max(Integer::compare).orElse(0) + 1;
                deep += columns >= 3 ? 1 : 0;
            }
        }
        return new ChapterQuality(modId, chapter.author(), views.size(), withGoal, chapter.quests().size(), itemQuests, ordered,
                nonItem, completable, guided, isolated, machines, action, big, deep, problems);
    }

    /**
     * What making {@code item} needs that a quest could provide: the stations of the item and of its
     * machine-made parts ({@link SkeletonBuilder#chainStations}) and the parts of its main recipe
     * (a crafting one when there is one): item ingredients, and the members of tags of at most two.
     */
    static Set<String> needs(SkeletonBuilder builder, String item)
    {
        Set<String> out = new LinkedHashSet<>(builder.chainStations(item));
        if (item == null)
        {
            return out;
        }
        List<RecipeRecord> recipes = builder.stats().producing(item);
        if (!recipes.isEmpty())
        {
            RecipeRecord main = recipes.stream().filter(r -> r.type().equals("minecraft:crafting")).findFirst().orElse(recipes.get(0));
            for (IngredientRef ingredient : main.ingredients())
            {
                if (ingredient.isItem())
                {
                    out.add(ingredient.id());
                }
                else if (builder.stats().tagMembers(ingredient.id()).size() <= SkeletonBuilder.NAMED_TAG_SIZE)
                {
                    out.addAll(builder.stats().tagMembers(ingredient.id()));
                }
            }
        }
        out.remove(item);
        return out;
    }

    /** Why the check of a non-item quest can never complete, or null when it can. */
    static String cannotComplete(Quest q, QuestValidator.Registry registry)
    {
        List<String> problems = new ArrayList<>();
        QuestValidator.targetProblems(q.id(), q.kind(), q.target(), registry, problems);
        if (q.kind() == QuestKind.CHECKLIST)
        {
            if (q.tasks().isEmpty())
            {
                return "a checklist without tasks";
            }
            for (SubTask task : q.tasks())
            {
                QuestValidator.targetProblems(q.id() + "#" + task.id(), task.kind(), task.target(), registry, problems);
            }
        }
        if (q.kind() == QuestKind.READ && q.role().locks())
        {
            return "a page to read that locks the quests after it";
        }
        return problems.isEmpty() ? null : String.join("; ", problems);
    }

    /** Every quest {@code id} needs, directly or through other prerequisites. */
    static Set<String> ancestors(Chapter chapter, String id)
    {
        Map<String, Quest> byId = new HashMap<>();
        chapter.quests().forEach(q -> byId.put(q.id(), q));
        Set<String> out = new HashSet<>();
        ArrayDeque<String> todo = new ArrayDeque<>(List.of(id));
        while (!todo.isEmpty())
        {
            Quest q = byId.get(todo.pop());
            if (q != null)
            {
                q.prerequisites().stream().filter(out::add).forEach(todo::push);
            }
        }
        return out;
    }
}
