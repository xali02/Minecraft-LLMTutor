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
 * Step B of graph generation: the model rewrites a skeleton chapter one section at a time. For
 * each section it gets the section's quests, a few more candidates of the mod, the guide
 * passages that best match the section (notes written from the mod's wiki, CurseForge page and
 * mcmod.cn) and the game's own facts about each target (from the registries and recipes). It may
 * reorder the quests, drop weak ones (keeping at least {@link #KEEP_SHARE} of them) and add up to
 * {@link #MAX_ADDED}, and writes their titles and descriptions. Every id in an answer is checked
 * against the registries; unknown ids are dropped and listed back for up to
 * {@link #CORRECTION_ROUNDS} corrections. A section whose answer is still unusable keeps its
 * skeleton quests, so one bad answer never costs the whole chapter.
 */
public final class ChapterWriter
{
    public static final int CORRECTION_ROUNDS = 2;
    public static final double KEEP_SHARE = 0.6;
    public static final int MAX_ADDED = 3;
    static final int EXTRA_CANDIDATES = 10;

    /** One chat completion: the system prompt and the conversation so far, alternating user and assistant. */
    public interface Llm
    {
        String complete(String system, List<String> turns) throws Exception;
    }

    /** What the writer reads about the mod besides the skeleton. */
    public interface Knowledge
    {
        /** Guide passages for a section, already rendered for a prompt. */
        List<String> guides(String sectionName, List<Quest> quests);

        /** The game's facts about a quest's target id, or an empty string. */
        String facts(String targetId);

        /** The machine that makes a quest's item ("Mechanical Press (create:mechanical_press)"), or an empty string. */
        default String station(String targetId)
        {
            return "";
        }

        Knowledge NONE = new Knowledge()
        {
            @Override
            public List<String> guides(String sectionName, List<Quest> quests)
            {
                return List.of();
            }

            @Override
            public String facts(String targetId)
            {
                return "";
            }
        };
    }

    /** The chapter to use, whether any section was written by the model, and the problems seen. */
    public record Result(Chapter chapter, boolean accepted, int rounds, List<String> problems)
    {
    }

    private ChapterWriter()
    {
    }

    public static String systemPrompt()
    {
        return """
                You write one section of a Minecraft modpack quest book for one mod. You get the
                section's quests in recipe order, a few other candidates, guide passages and the
                game's facts. Keep the quests a new player should do, in the order they get them;
                you may drop weak ones and add a few candidates. Every id must be one given or a
                real id of this mod. Write each title in at most 5 words and each description in
                3 to 5 short lines, like a tutorial quest book: why the player wants it (what
                it is for, what it unlocks next), how to get it (the machine and ingredients),
                and one practical tip from the guide passages and facts. Each quest lists the
                quests it unlocks and the machine that makes it; name them in the text so the
                player knows why they came here and where to go next. Answer with JSON only:
                {"title": "chapter title", "summary": "one or two sentences about the mod",
                 "quests": [{"kind": "OBTAIN_ITEM|CRAFT_ITEM|VISIT_DIMENSION|ADVANCEMENT|KILL_ENTITY|USE_BLOCK",
                             "target": "<id>", "count": 1, "title": "...", "description": "...",
                             "prerequisites": ["<target id of an earlier quest of this mod>"],
                             "sources": ["guide:<mod>", "recipe:<id>", "advancement:<id>"]}]}""";
    }

    public static String userPrompt(Chapter skeleton, Chapter.Section section, List<Quest> quests,
                                    List<MilestoneRanker.Candidate> extra, Knowledge knowledge)
    {
        Map<String, List<String>> unlocks = new LinkedHashMap<>();
        for (Quest q : skeleton.quests())
        {
            q.prerequisites().forEach(p -> unlocks.computeIfAbsent(p, k -> new ArrayList<>()).add(q.title()));
        }
        StringBuilder out = new StringBuilder();
        out.append("Mod: ").append(skeleton.title()).append(" (").append(skeleton.modId()).append(")\n");
        out.append("Section: ").append(section.name()).append(" (").append(quests.size()).append(" quests; keep at least ")
                .append(minQuests(quests.size())).append(", add at most ").append(MAX_ADDED).append(")\n\nQuests:\n");
        for (Quest q : quests)
        {
            out.append("- ").append(q.kind()).append(' ').append(q.target().id()).append(" \"").append(q.title()).append('"');
            if (!q.prerequisites().isEmpty())
            {
                out.append(" after ").append(q.prerequisites().stream().map(p -> p.substring(p.indexOf('/') + 1)).toList());
            }
            out.append(": ").append(q.description().replace('\n', ' ')).append('\n');
            List<String> next = unlocks.getOrDefault(q.id(), List.of());
            if (!next.isEmpty())
            {
                out.append("  unlocks: ").append(String.join(", ", next)).append('\n');
            }
            String station = knowledge.station(q.target().id());
            if (!station.isBlank())
            {
                out.append("  station: ").append(station).append('\n');
            }
            String facts = knowledge.facts(q.target().id());
            if (!facts.isBlank())
            {
                out.append("  facts: ").append(facts).append('\n');
            }
        }
        if (!extra.isEmpty())
        {
            out.append("\nOther candidates:\n");
            extra.forEach(c -> out.append("- ").append(c.kind()).append(' ').append(c.target()).append(" \"")
                    .append(c.title()).append("\": ").append(c.detail()).append('\n'));
        }
        List<String> guides = knowledge.guides(section.name(), quests);
        if (!guides.isEmpty())
        {
            out.append("\nGuide passages:\n");
            guides.forEach(g -> out.append(g).append('\n'));
        }
        return out.toString();
    }

    static int minQuests(int sectionSize)
    {
        return Math.max(1, (int) Math.ceil(KEEP_SHARE * sectionSize));
    }

    public static Result write(Chapter skeleton, List<MilestoneRanker.Candidate> candidates, Knowledge knowledge,
                               QuestValidator.Registry registry, Llm llm)
    {
        Map<String, Quest> chapterByTarget = new LinkedHashMap<>();
        skeleton.quests().forEach(q -> chapterByTarget.put(q.target().id(), q));
        Set<String> used = new HashSet<>(chapterByTarget.keySet());
        List<MilestoneRanker.Candidate> spare = new ArrayList<>(candidates.stream()
                .filter(c -> !used.contains(c.target())).toList());

        List<Quest> out = new ArrayList<>();
        Map<String, List<String>> prereqTargets = new HashMap<>();
        List<Chapter.Section> sections = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        String title = null;
        String summary = null;
        int maxRounds = 0;
        int accepted = 0;
        for (Chapter.Section section : skeleton.views())
        {
            List<Quest> quests = section.quests().stream().map(id -> skeleton.quest(id).orElse(null))
                    .filter(java.util.Objects::nonNull).toList();
            List<MilestoneRanker.Candidate> extra = spare.stream().limit(EXTRA_CANDIDATES).toList();
            SectionAnswer answer = writeSection(skeleton, section, quests, extra, knowledge, registry, llm, problems);
            maxRounds = Math.max(maxRounds, answer.rounds);
            List<Quest> written;
            if (answer.quests != null)
            {
                accepted++;
                written = answer.quests;
                prereqTargets.putAll(answer.prerequisites);
                if (title == null && !answer.title.isBlank())
                {
                    title = answer.title;
                }
                if (summary == null && !answer.summary.isBlank())
                {
                    summary = answer.summary;
                }
                written.forEach(q -> spare.removeIf(c -> c.target().equals(q.target().id())));
            }
            else
            {
                written = quests;
                quests.forEach(q -> prereqTargets.put(q.target().id(), q.prerequisites().stream()
                        .map(p -> p.substring(p.indexOf('/') + 1)).toList()));
            }
            List<String> ids = new ArrayList<>();
            for (Quest q : written)
            {
                if (out.stream().noneMatch(o -> o.id().equals(q.id())))
                {
                    out.add(q);
                    ids.add(q.id());
                    chapterByTarget.putIfAbsent(q.target().id(), q);
                }
            }
            sections.add(new Chapter.Section(section.name(), ids, section.intro()));
        }
        if (accepted == 0)
        {
            return new Result(skeleton, false, maxRounds, problems);
        }

        // Prerequisites may name quests of any section; resolve them against the whole chapter.
        Map<String, String> idByTarget = new HashMap<>();
        out.forEach(q -> idByTarget.put(q.target().id(), q.id()));
        Map<String, Set<String>> deps = new LinkedHashMap<>();
        for (Quest q : out)
        {
            Set<String> ids = new LinkedHashSet<>();
            for (String target : prereqTargets.getOrDefault(q.target().id(), List.of()))
            {
                String id = idByTarget.get(target.contains("/") ? target.substring(target.indexOf('/') + 1) : target);
                if (id != null)
                {
                    ids.add(id);
                }
            }
            deps.put(q.id(), ids);
        }
        Map<String, List<String>> reduced = PrerequisiteGraph.reduce(deps);
        List<Quest> linked = out.stream().map(q -> q.withPrerequisites(reduced.getOrDefault(q.id(), List.of()))).toList();
        Chapter chapter = new Chapter(skeleton.modId(), title == null ? skeleton.title() : title,
                summary == null ? skeleton.summary() : summary, skeleton.icon(), skeleton.position(), linked, Chapter.LLM,
                skeleton.sections().isEmpty() ? List.of() : Sections.flowForward(sections, linked));
        return new Result(chapter, true, maxRounds, problems);
    }

    private static final class SectionAnswer
    {
        List<Quest> quests;
        Map<String, List<String>> prerequisites = Map.of();
        String title = "";
        String summary = "";
        int rounds;
    }

    private static SectionAnswer writeSection(Chapter skeleton, Chapter.Section section, List<Quest> quests,
                                              List<MilestoneRanker.Candidate> extra, Knowledge knowledge,
                                              QuestValidator.Registry registry, Llm llm, List<String> seen)
    {
        SectionAnswer result = new SectionAnswer();
        List<String> turns = new ArrayList<>();
        turns.add(userPrompt(skeleton, section, quests, extra, knowledge));
        Map<String, String> icons = new HashMap<>();
        quests.forEach(q -> icons.put(q.target().id(), q.icon()));
        extra.forEach(c -> icons.putIfAbsent(c.target(), c.icon()));
        int min = minQuests(quests.size());
        int max = quests.size() + MAX_ADDED;
        Parsed best = null;
        for (int round = 0; round <= CORRECTION_ROUNDS; round++)
        {
            result.rounds = round;
            String answer;
            try
            {
                answer = llm.complete(systemPrompt(), turns);
            }
            catch (Exception error)
            {
                seen.add(section.name() + ": model call failed: " + error.getMessage());
                break;
            }
            List<String> problems = new ArrayList<>();
            Parsed parsed = parse(skeleton.modId(), answer, icons, max, registry, problems);
            problems.forEach(p -> seen.add(section.name() + ": " + p));
            if (parsed != null && parsed.quests.size() >= min)
            {
                best = parsed;
                if (problems.isEmpty())
                {
                    break;
                }
            }
            else if (parsed != null)
            {
                problems.add("only " + parsed.quests.size() + " valid quests; keep at least " + min);
            }
            turns.add(answer);
            turns.add("Fix these problems and answer with the whole JSON again:\n- " + String.join("\n- ", problems));
        }
        if (best != null)
        {
            result.quests = best.quests;
            result.prerequisites = best.prerequisites;
            result.title = best.title;
            result.summary = best.summary;
        }
        return result;
    }

    /** A parsed answer with unknown ids dropped. */
    static final class Parsed
    {
        final List<Quest> quests = new ArrayList<>();
        final Map<String, List<String>> prerequisites = new HashMap<>();
        String title = "";
        String summary = "";
    }

    /** The quests in {@code answer}, or {@code null} if it is not usable JSON. */
    static Parsed parse(String modId, String answer, Map<String, String> icons, int max,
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
        Parsed out = new Parsed();
        out.title = string(root, "title");
        out.summary = string(root, "summary");
        Set<String> targets = new HashSet<>();
        JsonArray quests = root.getAsJsonArray("quests");
        for (JsonElement element : quests)
        {
            if (out.quests.size() >= max)
            {
                problems.add("more than " + max + " quests; the rest were dropped");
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
            if (targets.add(target))
            {
                out.quests.add(quest);
                out.prerequisites.put(target, strings(q, "prerequisites"));
            }
        }
        return out;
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
