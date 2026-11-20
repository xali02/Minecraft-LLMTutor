package com.mctutor.quest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Step B of graph generation: one model call per mod that picks 8 to 20 milestones from the
 * skeleton's candidates, orders them and writes their text. Every id in the answer is checked
 * against the registries; unknown ids are dropped and reported back for up to
 * {@link #CORRECTION_ROUNDS} corrections. If the answer is still unusable the skeleton chapter
 * stays as it is.
 */
public final class ChapterWriter
{
    public static final int MIN_QUESTS = 8;
    public static final int MAX_QUESTS = 20;
    public static final int CORRECTION_ROUNDS = 2;
    static final int MAX_CANDIDATES = 40;

    /** One chat completion: the system prompt and the conversation so far, alternating user and assistant. */
    public interface Llm
    {
        String complete(String system, List<String> turns) throws Exception;
    }

    /** The outcome: the chapter to use, whether the model's version was accepted, and the problems seen. */
    public record Result(Chapter chapter, boolean accepted, int rounds, List<String> problems)
    {
    }

    private ChapterWriter()
    {
    }

    public static String systemPrompt()
    {
        return """
                You write the quest book chapter for one Minecraft mod in a modpack tutorial.
                Choose 8 to 20 milestones a new player should reach, in the order they get them:
                key machines, core items, dimensions, bosses. Prefer the given candidates; any
                other id must be a real id of this mod. Write each title in at most 5 words and
                each description in 2 or 3 short lines saying what it is for and how to get it,
                based on the guide passages. Answer with JSON only:
                {"title": "...", "summary": "one or two sentences",
                 "quests": [{"kind": "OBTAIN_ITEM|CRAFT_ITEM|VISIT_DIMENSION|ADVANCEMENT|KILL_ENTITY|USE_BLOCK",
                             "target": "<id>", "count": 1, "title": "...", "description": "...",
                             "prerequisites": ["<target id of an earlier quest>"],
                             "sources": ["guide:<mod>", "recipe:<id>", "advancement:<id>"]}]}""";
    }

    public static String userPrompt(Chapter skeleton, List<MilestoneRanker.Candidate> candidates, List<String> guides)
    {
        StringBuilder out = new StringBuilder();
        out.append("Mod: ").append(skeleton.title()).append(" (").append(skeleton.modId()).append(")\n\nCandidates:\n");
        candidates.stream().limit(MAX_CANDIDATES).forEach(c -> out.append("- ").append(c.kind()).append(' ')
                .append(c.target()).append(" \"").append(c.title()).append("\": ").append(c.detail()).append('\n'));
        out.append("\nSkeleton order (recipe chains):\n");
        for (Quest q : skeleton.quests())
        {
            out.append("- ").append(q.target().id()).append(q.prerequisites().isEmpty() ? "" : " after "
                    + q.prerequisites().stream().map(p -> p.substring(p.indexOf('/') + 1)).toList()).append('\n');
        }
        if (!guides.isEmpty())
        {
            out.append("\nGuide passages:\n");
            guides.forEach(g -> out.append(g).append('\n'));
        }
        return out.toString();
    }

    public static Result write(Chapter skeleton, List<MilestoneRanker.Candidate> candidates, List<String> guides,
                               QuestValidator.Registry registry, Llm llm)
    {
        List<String> turns = new ArrayList<>();
        turns.add(userPrompt(skeleton, candidates, guides));
        List<String> seen = new ArrayList<>();
        Chapter best = null;
        for (int round = 0; round <= CORRECTION_ROUNDS; round++)
        {
            String answer;
            try
            {
                answer = llm.complete(systemPrompt(), turns);
            }
            catch (Exception error)
            {
                seen.add("model call failed: " + error.getMessage());
                break;
            }
            List<String> problems = new ArrayList<>();
            Chapter chapter = parse(skeleton, candidates, answer, registry, problems);
            seen.addAll(problems);
            if (chapter != null && chapter.quests().size() >= MIN_QUESTS)
            {
                best = chapter;
                if (problems.isEmpty())
                {
                    return new Result(chapter, true, round, seen);
                }
            }
            if (chapter != null && chapter.quests().size() < MIN_QUESTS)
            {
                problems.add("only " + chapter.quests().size() + " valid quests; give at least " + MIN_QUESTS);
            }
            turns.add(answer);
            turns.add("Fix these problems and answer with the whole JSON again:\n- " + String.join("\n- ", problems));
        }
        if (best != null)
        {
            // Enough valid quests: keep them, with the unknown ids dropped.
            return new Result(best, true, CORRECTION_ROUNDS, seen);
        }
        return new Result(skeleton, false, CORRECTION_ROUNDS, seen);
    }

    /** The chapter in {@code answer} with unknown ids dropped, or {@code null} if it is not usable JSON. */
    static Chapter parse(Chapter skeleton, List<MilestoneRanker.Candidate> candidates, String answer,
                         QuestValidator.Registry registry, List<String> problems)
    {
        JsonObject root;
        try
        {
            root = JsonParser.parseString(stripFences(answer)).getAsJsonObject();
        }
        catch (RuntimeException error)
        {
            problems.add("the answer is not a JSON object: " + error.getMessage());
            return null;
        }
        if (!root.has("quests") || !root.get("quests").isJsonArray())
        {
            problems.add("missing \"quests\" array");
            return null;
        }
        String modId = skeleton.modId();
        Map<String, String> icons = new HashMap<>();
        candidates.forEach(c -> icons.put(c.target(), c.icon()));
        skeleton.quests().forEach(q -> icons.putIfAbsent(q.target().id(), q.icon()));

        Map<String, Quest> byTarget = new LinkedHashMap<>();
        Map<String, List<String>> prereqTargets = new HashMap<>();
        JsonArray quests = root.getAsJsonArray("quests");
        for (JsonElement element : quests)
        {
            if (byTarget.size() >= MAX_QUESTS)
            {
                problems.add("more than " + MAX_QUESTS + " quests; the rest were dropped");
                break;
            }
            if (!element.isJsonObject())
            {
                continue;
            }
            JsonObject q = element.getAsJsonObject();
            QuestKind kind;
            try
            {
                kind = QuestKind.valueOf(string(q, "kind").toUpperCase(Locale.ROOT));
            }
            catch (IllegalArgumentException error)
            {
                problems.add("unknown kind \"" + string(q, "kind") + "\"");
                continue;
            }
            if (kind == QuestKind.READ)
            {
                problems.add("READ quests are not allowed here");
                continue;
            }
            String target = string(q, "target");
            int count = q.has("count") && q.get("count").isJsonPrimitive() ? Math.max(1, q.get("count").getAsInt()) : 1;
            Quest quest = new Quest(Quest.idFor(modId, kind, target), string(q, "title"), string(q, "description"),
                    kind.targetsItem() ? target : icons.getOrDefault(target, "minecraft:book"), kind,
                    new QuestTarget(target, count), List.of(), strings(q, "sources"));
            List<String> issues = QuestValidator.problems(quest, Set.of(), registry);
            if (!issues.isEmpty())
            {
                problems.addAll(issues);
                if (issues.stream().anyMatch(i -> i.contains("target")))
                {
                    continue;
                }
                quest = new Quest(quest.id(), quest.title(), quest.description(), "minecraft:book", kind, quest.target(),
                        List.of(), quest.sources());
            }
            if (quest.title().equals(quest.id()) || quest.description().isBlank())
            {
                problems.add(target + ": title and description are required");
            }
            byTarget.putIfAbsent(target, quest);
            prereqTargets.put(target, strings(q, "prerequisites"));
        }

        Map<String, Set<String>> deps = new LinkedHashMap<>();
        for (Map.Entry<String, Quest> entry : byTarget.entrySet())
        {
            Set<String> ids = new LinkedHashSet<>();
            for (String prereq : prereqTargets.getOrDefault(entry.getKey(), List.of()))
            {
                String t = prereq.contains("/") ? prereq.substring(prereq.indexOf('/') + 1) : prereq;
                Quest dep = byTarget.get(t);
                if (dep == null)
                {
                    problems.add(entry.getKey() + ": prerequisite " + prereq + " is not one of the quests");
                }
                else
                {
                    ids.add(dep.id());
                }
            }
            deps.put(entry.getValue().id(), ids);
        }
        Map<String, List<String>> reduced = PrerequisiteGraph.reduce(deps);
        List<Quest> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Quest quest : byTarget.values())
        {
            if (seen.add(quest.id()))
            {
                out.add(quest.withPrerequisites(reduced.getOrDefault(quest.id(), List.of())));
            }
        }
        String title = string(root, "title");
        return skeleton.withContent(title.isBlank() ? skeleton.title() : title,
                string(root, "summary").isBlank() ? skeleton.summary() : string(root, "summary"), out, Chapter.LLM);
    }

    static String stripFences(String answer)
    {
        String text = answer == null ? "" : answer.trim();
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        return start >= 0 && end > start ? text.substring(start, end + 1) : text;
    }

    private static String string(JsonObject o, String key)
    {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString().trim() : "";
    }

    private static List<String> strings(JsonObject o, String key)
    {
        List<String> out = new ArrayList<>();
        JsonElement e = o.get(key);
        if (e != null && e.isJsonArray())
        {
            e.getAsJsonArray().forEach(x ->
            {
                if (x.isJsonPrimitive())
                {
                    out.add(x.getAsString());
                }
            });
        }
        return out;
    }
}
