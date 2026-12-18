package com.mctutor.quest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Puts a tutorial plan in an order the game allows, keeping the model's order wherever the game
 * does not object:
 * <ol>
 * <li>a step comes after the step that provides each item it needs (its station and parts, from
 * the recipes): a provider in a later lesson moves into the needing step's lesson, and within a
 * lesson steps are sorted so providers come first, otherwise in the model's order;</li>
 * <li>a provider that a core step needs becomes core too, since only core steps lock;</li>
 * <li>a lesson's milestone goes last; steps of the lesson that need the milestone move
 * to the next lesson (in the last lesson the milestone flag is dropped instead). A lesson keeps
 * at most one milestone, a core step.</li>
 * </ol>
 * A page to read becomes a reference step. Lessons left without steps are dropped.
 */
public final class PlanOrder
{
    /** What a step gives the player and what it needs, as item ids. */
    public interface Needs
    {
        /** Items the step gives: an item step its target, a placed block its item. */
        Set<String> provides(TutorialPlan.Step step);

        /** Items the step needs first: stations and parts of its item, the block it uses, the item used on it. */
        Set<String> needs(TutorialPlan.Step step);
    }

    private PlanOrder()
    {
    }

    public static TutorialPlan arrange(TutorialPlan plan, Needs needs)
    {
        List<TutorialPlan.Step> steps = new ArrayList<>();
        List<Integer> lesson = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int l = 0; l < plan.lessons().size(); l++)
        {
            for (TutorialPlan.Step step : plan.lessons().get(l).steps())
            {
                if (seen.add(step.questId(plan.modId())))
                {
                    // A page to read has nothing to check, so it never locks what follows.
                    steps.add(step.kind() == QuestKind.READ && step.role().locks() ? step.withRole(QuestRole.REFERENCE) : step);
                    lesson.add(l);
                }
            }
        }
        int n = steps.size();
        // The provider of each item: an item step first, else any step that gives it; the earliest wins.
        Map<String, Integer> provider = new HashMap<>();
        for (int pass = 0; pass < 2; pass++)
        {
            for (int i = 0; i < n; i++)
            {
                if ((pass == 0) == steps.get(i).kind().targetsItem())
                {
                    for (String item : needs.provides(steps.get(i)))
                    {
                        provider.putIfAbsent(item, i);
                    }
                }
            }
        }
        List<Set<Integer>> before = new ArrayList<>();
        for (int i = 0; i < n; i++)
        {
            Set<Integer> pre = new HashSet<>();
            for (String item : needs.needs(steps.get(i)))
            {
                Integer j = provider.get(item);
                if (j != null && j != i)
                {
                    pre.add(j);
                }
            }
            before.add(pre);
        }
        // A provider is never in a later lesson than a step that needs it.
        boolean changed = true;
        for (int round = 0; changed && round <= n; round++)
        {
            changed = false;
            for (int i = 0; i < n; i++)
            {
                for (int j : before.get(i))
                {
                    if (lesson.get(j) > lesson.get(i))
                    {
                        lesson.set(j, lesson.get(i));
                        changed = true;
                    }
                }
            }
        }
        // A step a core step needs is core.
        changed = true;
        for (int round = 0; changed && round <= n; round++)
        {
            changed = false;
            for (int i = 0; i < n; i++)
            {
                if (!steps.get(i).role().locks())
                {
                    continue;
                }
                for (int j : before.get(i))
                {
                    if (!steps.get(j).role().locks() && steps.get(j).kind() != QuestKind.READ)
                    {
                        steps.set(j, steps.get(j).withRole(QuestRole.CORE));
                        changed = true;
                    }
                }
            }
        }
        // One milestone per lesson, last among its core steps.
        int lessons = plan.lessons().size();
        for (int l = 0; l < lessons; l++)
        {
            int milestone = -1;
            for (int i = 0; i < n; i++)
            {
                if (lesson.get(i) == l && steps.get(i).milestone())
                {
                    if (milestone < 0 && steps.get(i).role().locks())
                    {
                        milestone = i;
                    }
                    else
                    {
                        steps.set(i, steps.get(i).withMilestone(false));
                    }
                }
            }
            if (milestone < 0)
            {
                continue;
            }
            // Steps of the lesson that need the milestone (and are not needed by it, in a cycle) cannot come before it.
            Set<Integer> after = dependents(milestone, l, lesson, before);
            after.removeAll(ancestors(milestone, before));
            if (after.isEmpty())
            {
                continue;
            }
            if (l + 1 < lessons)
            {
                for (int i : after)
                {
                    lesson.set(i, l + 1);
                }
            }
            else
            {
                steps.set(milestone, steps.get(milestone).withMilestone(false));
            }
        }
        // Order within each lesson: providers first, then the model's order; the milestone last.
        List<List<TutorialPlan.Step>> ordered = new ArrayList<>();
        for (int l = 0; l < lessons; l++)
        {
            List<Integer> members = new ArrayList<>();
            for (int i = 0; i < n; i++)
            {
                if (lesson.get(i) == l)
                {
                    members.add(i);
                }
            }
            List<TutorialPlan.Step> sorted = new ArrayList<>(sort(members, steps, before));
            // A milestone a cycle kept from the end is no milestone.
            for (int k = 0; k < sorted.size() - 1; k++)
            {
                if (sorted.get(k).milestone())
                {
                    sorted.set(k, sorted.get(k).withMilestone(false));
                }
            }
            ordered.add(sorted);
        }
        List<TutorialPlan.Lesson> out = new ArrayList<>();
        for (int l = 0; l < lessons; l++)
        {
            if (!ordered.get(l).isEmpty())
            {
                TutorialPlan.Lesson original = plan.lessons().get(l);
                out.add(new TutorialPlan.Lesson(original.name(), original.goal(), original.concept(), ordered.get(l)));
            }
        }
        return plan.withLessons(out);
    }

    /**
     * Lessons of {@code min} to {@code max} steps, keeping the step order: a lesson shorter than
     * {@code min} joins the start of the next lesson (the last one joins the end of the lesson
     * before, which then ends with it), and a lesson longer than {@code max} is cut into even parts
     * in its own order. The first part keeps the name and concept, later parts are numbered
     * ("Power 2"); the last part keeps the goal and the milestone, an earlier part's goal comes from
     * {@code goalOf} its last step.
     */
    public static TutorialPlan fit(TutorialPlan plan, int min, int max, Function<TutorialPlan.Step, String> goalOf)
    {
        List<TutorialPlan.Lesson> lessons = new ArrayList<>(plan.lessons());
        for (int i = 0; i < lessons.size() && lessons.size() > 1; )
        {
            TutorialPlan.Lesson lesson = lessons.get(i);
            if (lesson.steps().size() >= min)
            {
                i++;
                continue;
            }
            if (i + 1 < lessons.size())
            {
                TutorialPlan.Lesson next = lessons.get(i + 1);
                List<TutorialPlan.Step> steps = new ArrayList<>(lesson.steps().stream().map(s -> s.withMilestone(false)).toList());
                steps.addAll(next.steps());
                lessons.set(i + 1, new TutorialPlan.Lesson(next.name(), next.goal(),
                        next.concept().isEmpty() ? lesson.concept() : next.concept(), steps));
                lessons.remove(i);
            }
            else
            {
                TutorialPlan.Lesson before = lessons.get(i - 1);
                List<TutorialPlan.Step> steps = new ArrayList<>(before.steps().stream().map(s -> s.withMilestone(false)).toList());
                steps.addAll(lesson.steps());
                lessons.set(i - 1, new TutorialPlan.Lesson(before.name(), lesson.goal(), before.concept(), steps));
                lessons.remove(i);
            }
        }
        List<TutorialPlan.Lesson> out = new ArrayList<>();
        for (TutorialPlan.Lesson lesson : lessons)
        {
            int n = lesson.steps().size();
            if (n <= max)
            {
                out.add(lesson);
                continue;
            }
            int parts = (n + max - 1) / max;
            int each = (n + parts - 1) / parts;
            for (int part = 0; part < parts; part++)
            {
                List<TutorialPlan.Step> steps = lesson.steps().subList(part * each, Math.min(n, (part + 1) * each));
                boolean last = part == parts - 1;
                out.add(new TutorialPlan.Lesson(part == 0 ? lesson.name() : lesson.name() + " " + (part + 1),
                        last ? lesson.goal() : goalOf.apply(steps.get(steps.size() - 1)), part == 0 ? lesson.concept() : "",
                        steps));
            }
        }
        return plan.withLessons(out);
    }

    /** Every step {@code root} needs, directly or through other steps. */
    private static Set<Integer> ancestors(int root, List<Set<Integer>> before)
    {
        Set<Integer> out = new HashSet<>();
        List<Integer> todo = new ArrayList<>(before.get(root));
        while (!todo.isEmpty())
        {
            int i = todo.remove(todo.size() - 1);
            if (out.add(i))
            {
                todo.addAll(before.get(i));
            }
        }
        return out;
    }

    /** Steps of lesson {@code l} that need {@code root}, directly or through other steps of the lesson. */
    private static Set<Integer> dependents(int root, int l, List<Integer> lesson, List<Set<Integer>> before)
    {
        Set<Integer> out = new HashSet<>();
        boolean grew = true;
        while (grew)
        {
            grew = false;
            for (int i = 0; i < before.size(); i++)
            {
                if (lesson.get(i) == l && i != root && !out.contains(i)
                        && before.get(i).stream().anyMatch(j -> j == root || out.contains(j)))
                {
                    out.add(i);
                    grew = true;
                }
            }
        }
        return out;
    }

    /**
     * {@code members} sorted so every step follows its providers among them; among ready steps the
     * one first in the model's order goes first, and the milestone waits until no other
     * step is left. A cycle is broken at the step waiting for the fewest others, then the model's order.
     */
    private static List<TutorialPlan.Step> sort(List<Integer> members, List<TutorialPlan.Step> steps, List<Set<Integer>> before)
    {
        Map<Integer, Set<Integer>> pending = new LinkedHashMap<>();
        for (int i : members)
        {
            Set<Integer> pre = new HashSet<>(before.get(i));
            pre.retainAll(members);
            pending.put(i, pre);
        }
        List<TutorialPlan.Step> out = new ArrayList<>();
        Set<Integer> placed = new HashSet<>();
        while (!pending.isEmpty())
        {
            Integer pick = null;
            Integer fallback = null;
            long fallbackWaits = Long.MAX_VALUE;
            for (Map.Entry<Integer, Set<Integer>> e : pending.entrySet())
            {
                int i = e.getKey();
                // In a cycle, the step waiting for the fewest others goes first, so steps outside it still wait.
                long waits = e.getValue().stream().filter(j -> !placed.contains(j)).count();
                if (fallback == null || waits < fallbackWaits
                        || waits == fallbackWaits && key(i, steps, pending) < key(fallback, steps, pending))
                {
                    fallback = i;
                    fallbackWaits = waits;
                }
                if (waits == 0 && (pick == null || key(i, steps, pending) < key(pick, steps, pending)))
                {
                    pick = i;
                }
            }
            int next = pick != null ? pick : fallback;
            pending.remove(next);
            placed.add(next);
            out.add(steps.get(next));
        }
        return out;
    }

    /** The sort key: the model's position, or after everything for a milestone while other steps wait. */
    private static long key(int i, List<TutorialPlan.Step> steps, Map<Integer, Set<Integer>> pending)
    {
        TutorialPlan.Step step = steps.get(i);
        boolean others = pending.keySet().stream().anyMatch(j -> j != i);
        return step.milestone() && others ? Integer.MAX_VALUE + (long) i : i;
    }
}
