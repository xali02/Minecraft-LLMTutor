package com.mctutor.quest;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * The optional main path chapter ({@link Chapter#MAIN_PATH_ID}): the installed mods' lesson
 * milestones in short acts, built offline from the mod chapters and the mod edges.
 * <ul>
 * <li>A lesson's milestone is its last core quest (its last quest when none is core).</li>
 * <li>Mods are ordered by their depth in the mod edges ({@link MapLayout#columns}: a mod comes
 * after the mods it builds on), then by title.</li>
 * <li>A mod's first lesson lands in the act its depth sets ({@link #start}: base mods in the
 * first act, the deepest mods {@link #MAX_START} acts in), and its lessons spread evenly from
 * there to the last act ({@link #act}).</li>
 * <li>Each act keeps one quest per mod, the milestone of the mod's last lesson in that act, in mod
 * order; each quest needs the quest before it, so the chapter is one path.</li>
 * </ul>
 * Every quest is a {@link QuestKind#COMPLETE_QUEST} quest pointing at its milestone, so it is
 * done when the milestone is. Mod chapters never need a main path quest.
 */
public final class MainPath
{
    /** The acts, in order. */
    public static final List<String> ACTS = List.of("Basics", "First machines", "Automation", "Mid-game", "Endgame");
    /** The act the deepest mods start in. */
    static final int MAX_START = 2;
    static final String TITLE = "Main path";

    /**
     * One lesson's milestone and the act it falls in.
     *
     * @param lesson  the lesson's index in its chapter, of {@code lessons}
     * @param depth   the mod's depth in the mod edges (0 for a mod that builds on none)
     */
    public record Milestone(String modId, String questId, int depth, int lesson, int lessons, int act)
    {
    }

    private MainPath()
    {
    }

    /** Every chapter but the main path. */
    public static List<Chapter> modChapters(List<Chapter> chapters)
    {
        return chapters.stream().filter(c -> !c.modId().equals(Chapter.MAIN_PATH_ID)).toList();
    }

    /**
     * {@code graph} with its main path chapter built again from its mod chapters and edges when
     * {@code enabled}, else without one. The mod chapters, edges and links stay as they are.
     */
    public static QuestGraph apply(QuestGraph graph, boolean enabled)
    {
        List<Chapter> mods = modChapters(graph.chapters());
        List<Chapter> out = new ArrayList<>();
        if (enabled)
        {
            build(mods, graph.modEdges()).ifPresent(out::add);
        }
        out.addAll(mods);
        return graph.withChapters(out);
    }

    /** {@code graph} with its main path built again if it has one (after a mod chapter changed). */
    public static QuestGraph refresh(QuestGraph graph)
    {
        return apply(graph, graph.chapter(Chapter.MAIN_PATH_ID).isPresent());
    }

    /** The act a mod at {@code depth} (of {@code maxDepth}) starts in. */
    static int start(int depth, int maxDepth)
    {
        return maxDepth <= 0 ? 0 : (int) Math.round(Math.max(0, depth) * (double) MAX_START / maxDepth);
    }

    /** The act of lesson {@code lesson} of {@code lessons} of a mod at {@code depth} (of {@code maxDepth}). */
    public static int act(int depth, int maxDepth, int lesson, int lessons)
    {
        int first = start(depth, maxDepth);
        int span = ACTS.size() - first;
        return Math.min(ACTS.size() - 1, first + lesson * span / Math.max(1, lessons));
    }

    /** The mod chapters in main path order: by depth in the mod edges, then title and id. */
    public static List<Chapter> order(List<Chapter> chapters, List<ModEdge> edges)
    {
        List<Chapter> mods = modChapters(chapters);
        Map<String, Integer> depth = MapLayout.columns(mods, edges);
        return mods.stream().sorted(Comparator.comparing((Chapter c) -> depth.getOrDefault(c.modId(), 0))
                .thenComparing(c -> c.title().toLowerCase(Locale.ROOT)).thenComparing(Chapter::modId)).toList();
    }

    /** Every lesson milestone of the mod chapters with its act, mods in {@link #order}, lessons in order. */
    public static List<Milestone> milestones(List<Chapter> chapters, List<ModEdge> edges)
    {
        List<Chapter> mods = modChapters(chapters);
        Map<String, Integer> depth = MapLayout.columns(mods, edges);
        int maxDepth = depth.values().stream().max(Integer::compare).orElse(0);
        List<Milestone> out = new ArrayList<>();
        for (Chapter chapter : order(mods, edges))
        {
            List<Chapter.Section> lessons = chapter.views();
            int d = Math.max(0, depth.getOrDefault(chapter.modId(), 0));
            for (int i = 0; i < lessons.size(); i++)
            {
                String quest = milestone(chapter, lessons.get(i));
                if (quest != null)
                {
                    out.add(new Milestone(chapter.modId(), quest, d, i, lessons.size(), act(d, maxDepth, i, lessons.size())));
                }
            }
        }
        return out;
    }

    /** The last core quest of {@code lesson}, else its last quest; {@code null} for an empty lesson. */
    static String milestone(Chapter chapter, Chapter.Section lesson)
    {
        String last = null;
        String lastCore = null;
        for (String id : lesson.quests())
        {
            Optional<Quest> quest = chapter.quest(id);
            if (quest.isEmpty() || quest.get().kind() == QuestKind.COMPLETE_QUEST)
            {
                continue;
            }
            last = id;
            if (quest.get().role() == QuestRole.CORE)
            {
                lastCore = id;
            }
        }
        return lastCore != null ? lastCore : last;
    }

    /** The main path chapter for {@code chapters}; empty when no mod chapter has a lesson milestone. */
    public static Optional<Chapter> build(List<Chapter> chapters, List<ModEdge> edges)
    {
        Map<String, Chapter> byMod = new HashMap<>();
        modChapters(chapters).forEach(c -> byMod.put(c.modId(), c));
        // One quest per mod and act: the milestone of the mod's last lesson in the act, in mod order.
        Map<Integer, Map<String, Milestone>> acts = new TreeMap<>();
        for (Milestone m : milestones(chapters, edges))
        {
            acts.computeIfAbsent(m.act(), k -> new LinkedHashMap<>()).put(m.modId(), m);
        }
        List<Quest> quests = new ArrayList<>();
        List<Chapter.Section> sections = new ArrayList<>();
        String previous = null;
        for (Map.Entry<Integer, Map<String, Milestone>> act : acts.entrySet())
        {
            List<String> ids = new ArrayList<>();
            List<String> mods = new ArrayList<>();
            for (Milestone m : act.getValue().values())
            {
                Chapter chapter = byMod.get(m.modId());
                Quest source = chapter.quest(m.questId()).orElseThrow();
                String lesson = chapter.views().get(m.lesson()).name();
                String id = Quest.idFor(Chapter.MAIN_PATH_ID, QuestKind.COMPLETE_QUEST, m.questId());
                quests.add(new Quest(id, source.title(), "Finish the lesson \"" + lesson + "\" of " + chapter.title() + ".",
                        source.icon(), QuestKind.COMPLETE_QUEST, QuestTarget.of(m.questId()),
                        previous == null ? List.of() : List.of(previous), List.of(m.questId()), QuestRole.CORE, null, null));
                ids.add(id);
                mods.add(chapter.title());
                previous = id;
            }
            sections.add(new Chapter.Section(ACTS.get(act.getKey()), ids, "", objective(mods)));
        }
        if (quests.isEmpty())
        {
            return Optional.empty();
        }
        String summary = "The lesson milestones of " + byMod.size() + " mods in " + sections.size()
                + " acts; each mod comes after the mods it builds on.";
        return Optional.of(new Chapter(Chapter.MAIN_PATH_ID, TITLE, summary, quests.get(0).icon(), null, quests,
                Chapter.MAIN_PATH_AUTHOR, sections));
    }

    /** "Finish a lesson of A, B, C and 2 more mods": an act's one-line goal. */
    static String objective(List<String> mods)
    {
        List<String> names = mods.stream().distinct().toList();
        String shown = String.join(", ", names.subList(0, Math.min(3, names.size())));
        String more = names.size() > 3 ? " and " + (names.size() - 3) + " more" : "";
        return "Finish a lesson of " + shown + more;
    }

    /**
     * Problems with the main path chapter of {@code graph}, empty when it is one path: the first
     * quest needs nothing, every prerequisite is a quest of the chapter that comes before it (so
     * there is no cycle), every quest can be reached from the first and leads to the last, and
     * every quest points at a quest of a mod chapter, each a different one. Empty when the graph
     * has no main path.
     */
    public static List<String> problems(QuestGraph graph)
    {
        List<String> out = new ArrayList<>();
        Optional<Chapter> found = graph.chapter(Chapter.MAIN_PATH_ID);
        if (found.isEmpty())
        {
            return out;
        }
        List<Quest> quests = found.get().quests();
        if (quests.isEmpty())
        {
            out.add("the main path has no quests");
            return out;
        }
        if (!quests.get(0).prerequisites().isEmpty())
        {
            out.add("the first quest " + quests.get(0).id() + " has prerequisites");
        }
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < quests.size(); i++)
        {
            index.put(quests.get(i).id(), i);
        }
        Map<String, List<String>> unlocks = new HashMap<>();
        Set<String> sources = new HashSet<>();
        for (int i = 0; i < quests.size(); i++)
        {
            Quest quest = quests.get(i);
            for (String pre : quest.prerequisites())
            {
                Integer at = index.get(pre);
                if (at == null)
                {
                    out.add(quest.id() + " needs " + pre + ", which is not in the main path");
                }
                else if (at >= i)
                {
                    out.add(quest.id() + " needs " + pre + ", which does not come before it");
                }
                else
                {
                    unlocks.computeIfAbsent(pre, k -> new ArrayList<>()).add(quest.id());
                }
            }
            String source = quest.target().id();
            Optional<Chapter> home = graph.chapterOf(source).filter(c -> !c.modId().equals(Chapter.MAIN_PATH_ID));
            if (quest.kind() != QuestKind.COMPLETE_QUEST || home.isEmpty())
            {
                out.add(quest.id() + " points at no quest of a mod chapter (" + source + ")");
            }
            if (!sources.add(source))
            {
                out.add(quest.id() + " points at " + source + " again");
            }
        }
        // From the first quest every quest, and so the last, is reachable.
        Set<String> reached = new HashSet<>();
        Deque<String> queue = new ArrayDeque<>(List.of(quests.get(0).id()));
        while (!queue.isEmpty())
        {
            String id = queue.poll();
            if (reached.add(id))
            {
                queue.addAll(unlocks.getOrDefault(id, List.of()));
            }
        }
        quests.stream().map(Quest::id).filter(id -> !reached.contains(id))
                .forEach(id -> out.add(id + " cannot be reached from the first quest"));
        // Every quest leads on to the last: only the last quest unlocks nothing.
        for (int i = 0; i < quests.size() - 1; i++)
        {
            if (!unlocks.containsKey(quests.get(i).id()))
            {
                out.add(quests.get(i).id() + " unlocks nothing, so it does not lead to the last quest");
            }
        }
        return out;
    }
}
