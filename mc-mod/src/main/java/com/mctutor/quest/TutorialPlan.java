package com.mctutor.quest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A mod's tutorial as typed lessons: the form the tutorial pass returns and the chapter is built
 * from. The plan holds no game content of its own; every id in it comes from the game facts and
 * guide passages the pass was given, and {@link #problems} checks them against the game.
 *
 * <p>JSON:
 * <pre>{@code
 * {"mod": "<modid>", "summary": "...", "lessons": [
 *   {"name": "...", "goal": "...", "concept": "...", "steps": [
 *     {"kind": "craft", "target": "<item id>", "note": "...", "role": "core", "milestone": false},
 *     {"kind": "interact", "target": "<block id>", "with": "<item id>"},
 *     {"kind": "build", "target": "<block id>", "pattern": {"state": {"<property>": "<value>"},
 *        "neighbours": [{"block": "<block id>", "side": "above"}]}},
 *     {"kind": "checklist", "target": "<name>", "tasks": [{"kind": "place", "target": "<block id>"}]},
 *     {"kind": "read", "target": "<topic>"}]}]}
 * }</pre>
 * Kinds are the {@link QuestKind} names, case-insensitive, or the short forms in {@link #KIND_ALIASES}.
 * {@code summary} (optional) is a sentence or two about the mod for the chapter page.
 */
public record TutorialPlan(String modId, List<Lesson> lessons, String summary)
{
    /** Short kind names a tutorial may use. */
    public static final Map<String, QuestKind> KIND_ALIASES = Map.ofEntries(
            Map.entry("obtain", QuestKind.OBTAIN_ITEM), Map.entry("craft", QuestKind.CRAFT_ITEM),
            Map.entry("visit", QuestKind.VISIT_DIMENSION), Map.entry("advancement", QuestKind.ADVANCEMENT),
            Map.entry("use", QuestKind.USE_BLOCK), Map.entry("kill", QuestKind.KILL_ENTITY),
            Map.entry("read", QuestKind.READ), Map.entry("place", QuestKind.PLACE_BLOCK),
            Map.entry("build", QuestKind.BUILD), Map.entry("interact", QuestKind.INTERACT),
            Map.entry("checklist", QuestKind.CHECKLIST));

    /** One lesson: a goal, the concept it teaches, and its steps in the order the player does them. */
    public record Lesson(String name, String goal, String concept, List<Step> steps)
    {
        public Lesson
        {
            name = name == null ? "" : name.strip();
            goal = goal == null ? "" : goal.strip();
            concept = concept == null ? "" : concept.strip();
            steps = steps == null ? List.of() : List.copyOf(steps);
        }
    }

    /**
     * One step: a quest of {@code kind} on {@code target}. {@code icon} is optional (the target when
     * it is an item, else a pattern or task item); {@code milestone} marks the step that closes the
     * lesson.
     */
    public record Step(QuestKind kind, QuestTarget target, String title, String note, QuestRole role, String icon,
                       boolean milestone, List<SubTask> tasks, BuildPattern pattern)
    {
        public Step
        {
            kind = kind == null ? QuestKind.READ : kind;
            target = target == null ? QuestTarget.of("") : target;
            title = title == null ? "" : title.strip();
            note = note == null ? "" : note.strip();
            role = role == null ? QuestRole.defaultFor(kind) : role;
            icon = icon == null ? "" : icon.strip();
            tasks = tasks == null ? List.of() : List.copyOf(tasks);
        }

        /** The quest id this step becomes in {@code modId}'s chapter. */
        public String questId(String modId)
        {
            String key = kind == QuestKind.CHECKLIST || kind == QuestKind.READ ? slug(target.id()) : target.key();
            return Quest.idFor(modId, kind, key);
        }

        public Step withRole(QuestRole newRole)
        {
            return new Step(kind, target, title, note, newRole, icon, milestone, tasks, pattern);
        }

        public Step withMilestone(boolean newMilestone)
        {
            return new Step(kind, target, title, note, role, icon, newMilestone, tasks, pattern);
        }

        public Step withText(String newTitle, String newIcon)
        {
            return new Step(kind, target, newTitle, note, role, newIcon, milestone, tasks, pattern);
        }
    }

    public TutorialPlan
    {
        modId = modId == null ? "" : modId.strip();
        lessons = lessons == null ? List.of() : List.copyOf(lessons);
        summary = summary == null ? "" : summary.strip();
    }

    public TutorialPlan(String modId, List<Lesson> lessons)
    {
        this(modId, lessons, "");
    }

    public TutorialPlan withLessons(List<Lesson> newLessons)
    {
        return new TutorialPlan(modId, newLessons, summary);
    }

    /**
     * A chapter read back as a plan, one lesson per view (section) with its goal and intro: how the
     * skeleton is shown to the tutorial pass as a draft, and how a draft is checked like a plan.
     */
    public static TutorialPlan fromChapter(Chapter chapter)
    {
        List<Lesson> lessons = new ArrayList<>();
        for (Chapter.Section view : chapter.views())
        {
            List<Step> steps = new ArrayList<>();
            for (String id : view.quests())
            {
                chapter.quest(id).ifPresent(q ->
                {
                    String icon = q.icon().equals(q.target().id()) ? "" : q.icon();
                    steps.add(new Step(q.kind(), q.target(), q.title().equals(q.id()) ? "" : q.title(), "", q.role(), icon,
                            false, q.tasks(), q.pattern()));
                });
            }
            lessons.add(new Lesson(view.name(), view.goal(), view.intro(), steps));
        }
        return new TutorialPlan(chapter.modId(), lessons, chapter.summary());
    }

    /** Every step of every lesson, in order. */
    public List<Step> steps()
    {
        return lessons.stream().flatMap(l -> l.steps().stream()).toList();
    }

    // ------------------------------------------------------------------ JSON

    /** Reads a plan; unknown kinds or roles fail, so the caller can ask for a correction. */
    public static TutorialPlan fromJson(String json)
    {
        JsonElement root = JsonParser.parseString(json);
        if (!root.isJsonObject())
        {
            throw new JsonParseException("tutorial must be a JSON object");
        }
        JsonObject o = root.getAsJsonObject();
        List<Lesson> lessons = new ArrayList<>();
        for (JsonElement l : array(o, "lessons"))
        {
            JsonObject lesson = l.getAsJsonObject();
            List<Step> steps = new ArrayList<>();
            for (JsonElement s : array(lesson, "steps"))
            {
                steps.add(step(s.getAsJsonObject()));
            }
            lessons.add(new Lesson(string(lesson, "name"), string(lesson, "goal"), string(lesson, "concept"), steps));
        }
        return new TutorialPlan(string(o, "mod"), lessons, string(o, "summary"));
    }

    private static Step step(JsonObject s)
    {
        QuestKind kind = kind(string(s, "kind"));
        QuestTarget target = new QuestTarget(string(s, "target"), s.has("count") ? s.get("count").getAsInt() : 1,
                string(s, "with"));
        List<SubTask> tasks = new ArrayList<>();
        for (JsonElement t : array(s, "tasks"))
        {
            JsonObject task = t.getAsJsonObject();
            QuestKind taskKind = kind(string(task, "kind"));
            if (taskKind == QuestKind.CHECKLIST)
            {
                throw new JsonParseException("a checklist task cannot be a checklist");
            }
            tasks.add(new SubTask(taskKind, new QuestTarget(string(task, "target"),
                    task.has("count") ? task.get("count").getAsInt() : 1, string(task, "with"))));
        }
        BuildPattern pattern = null;
        if (s.has("pattern") && s.get("pattern").isJsonObject())
        {
            JsonObject p = s.getAsJsonObject("pattern");
            Map<String, String> state = new LinkedHashMap<>();
            if (p.has("state") && p.get("state").isJsonObject())
            {
                p.getAsJsonObject("state").entrySet().forEach(e -> state.put(e.getKey(), e.getValue().getAsString()));
            }
            List<BuildPattern.Neighbour> neighbours = new ArrayList<>();
            for (JsonElement n : array(p, "neighbours"))
            {
                JsonObject neighbour = n.getAsJsonObject();
                String side = string(neighbour, "side");
                neighbours.add(new BuildPattern.Neighbour(string(neighbour, "block"),
                        side.isEmpty() ? BuildPattern.Side.ANY : enumValue(BuildPattern.Side.class, side, "side")));
            }
            String centre = string(p, "centre");
            pattern = new BuildPattern(centre.isEmpty() ? target.id() : centre, state, neighbours);
        }
        String role = string(s, "role");
        return new Step(kind, target, string(s, "title"), string(s, "note"),
                role.isEmpty() ? null : enumValue(QuestRole.class, role, "role"), string(s, "icon"),
                s.has("milestone") && s.get("milestone").getAsBoolean(), tasks, pattern);
    }

    static QuestKind kind(String name)
    {
        QuestKind alias = KIND_ALIASES.get(name.toLowerCase(Locale.ROOT));
        QuestKind kind = alias != null ? alias : enumValue(QuestKind.class, name, "kind");
        // A step checks the game; pointing at another quest is the main path's own kind.
        if (kind == QuestKind.COMPLETE_QUEST)
        {
            throw new JsonParseException("unknown kind '" + name + "'");
        }
        return kind;
    }

    private static <E extends Enum<E>> E enumValue(Class<E> type, String name, String field)
    {
        try
        {
            return Enum.valueOf(type, name.strip().toUpperCase(Locale.ROOT));
        }
        catch (IllegalArgumentException e)
        {
            throw new JsonParseException("unknown " + field + " '" + name + "'");
        }
    }

    private static String string(JsonObject o, String key)
    {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private static JsonArray array(JsonObject o, String key)
    {
        return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }

    /** The plan as JSON in the form {@link #fromJson} reads; kinds in their short form. */
    public String toJson()
    {
        JsonObject root = new JsonObject();
        root.addProperty("mod", modId);
        if (!summary.isEmpty())
        {
            root.addProperty("summary", summary);
        }
        JsonArray lessonArray = new JsonArray();
        for (Lesson lesson : lessons)
        {
            JsonObject l = new JsonObject();
            l.addProperty("name", lesson.name());
            l.addProperty("goal", lesson.goal());
            l.addProperty("concept", lesson.concept());
            JsonArray steps = new JsonArray();
            for (Step step : lesson.steps())
            {
                JsonObject s = new JsonObject();
                s.addProperty("kind", shortKind(step.kind()));
                s.addProperty("target", step.target().id());
                if (step.target().count() != 1)
                {
                    s.addProperty("count", step.target().count());
                }
                if (!step.target().with().isEmpty())
                {
                    s.addProperty("with", step.target().with());
                }
                if (!step.title().isEmpty())
                {
                    s.addProperty("title", step.title());
                }
                if (!step.note().isEmpty())
                {
                    s.addProperty("note", step.note());
                }
                s.addProperty("role", step.role().name().toLowerCase(Locale.ROOT));
                if (!step.icon().isEmpty())
                {
                    s.addProperty("icon", step.icon());
                }
                if (step.milestone())
                {
                    s.addProperty("milestone", true);
                }
                if (!step.tasks().isEmpty())
                {
                    JsonArray tasks = new JsonArray();
                    for (SubTask task : step.tasks())
                    {
                        JsonObject t = new JsonObject();
                        t.addProperty("kind", shortKind(task.kind()));
                        t.addProperty("target", task.target().id());
                        if (task.target().count() != 1)
                        {
                            t.addProperty("count", task.target().count());
                        }
                        if (!task.target().with().isEmpty())
                        {
                            t.addProperty("with", task.target().with());
                        }
                        tasks.add(t);
                    }
                    s.add("tasks", tasks);
                }
                if (step.pattern() != null)
                {
                    JsonObject p = new JsonObject();
                    if (!step.pattern().centre().equals(step.target().id()))
                    {
                        p.addProperty("centre", step.pattern().centre());
                    }
                    JsonObject state = new JsonObject();
                    step.pattern().state().forEach(state::addProperty);
                    p.add("state", state);
                    JsonArray neighbours = new JsonArray();
                    for (BuildPattern.Neighbour n : step.pattern().neighbours())
                    {
                        JsonObject neighbour = new JsonObject();
                        neighbour.addProperty("block", n.block());
                        neighbour.addProperty("side", n.side().name().toLowerCase(Locale.ROOT));
                        neighbours.add(neighbour);
                    }
                    p.add("neighbours", neighbours);
                    s.add("pattern", p);
                }
                steps.add(s);
            }
            l.add("steps", steps);
            lessonArray.add(l);
        }
        root.add("lessons", lessonArray);
        return new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root);
    }

    /** "obtain" for {@link QuestKind#OBTAIN_ITEM}: the short form a plan uses. */
    public static String shortKind(QuestKind kind)
    {
        return KIND_ALIASES.entrySet().stream().filter(e -> e.getValue() == kind).map(Map.Entry::getKey).findFirst()
                .orElse(kind.name().toLowerCase(Locale.ROOT));
    }

    // ------------------------------------------------------------------ chapter

    /**
     * The quests of the plan, in order. Within a lesson each step needs the core step before it;
     * the first step of a lesson needs the last core step of the lesson before. Side and reference
     * steps need the core step before them but are never needed. A later step with the id of an
     * earlier one is left out.
     */
    public List<Quest> toQuests()
    {
        List<Quest> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        String lastCore = null;
        for (Step step : steps())
        {
            String id = step.questId(modId);
            if (!seen.add(id))
            {
                continue;
            }
            List<String> prerequisites = lastCore == null ? List.of() : List.of(lastCore);
            String icon = !step.icon().isEmpty() ? step.icon() : step.kind() == QuestKind.CHECKLIST || step.kind() == QuestKind.READ
                    ? "" : step.target().id();
            out.add(new Quest(id, step.title().isEmpty() ? null : step.title(), step.note(), icon.isEmpty() ? null : icon,
                    step.kind(), step.target(), prerequisites, List.of(), step.role(), step.tasks(), step.pattern()));
            if (step.role().locks())
            {
                lastCore = id;
            }
        }
        return out;
    }

    /** One section per lesson, with the lesson's concept as intro and its goal. */
    public List<Chapter.Section> toSections()
    {
        List<Chapter.Section> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Lesson lesson : lessons)
        {
            List<String> ids = new ArrayList<>();
            for (Step step : lesson.steps())
            {
                String id = step.questId(modId);
                if (seen.add(id))
                {
                    ids.add(id);
                }
            }
            out.add(new Chapter.Section(lesson.name(), ids, lesson.concept(), lesson.goal()));
        }
        return out;
    }

    // ------------------------------------------------------------------ checks

    /**
     * Problems with the plan, empty when it is usable: lessons without a name, goal or steps, more
     * than one milestone in a lesson, a step repeated, and every id the game does not know
     * ({@link QuestValidator}).
     */
    public List<String> problems(QuestValidator.Registry registry)
    {
        List<String> out = new ArrayList<>();
        if (modId.isEmpty())
        {
            out.add("tutorial without a mod id");
        }
        if (lessons.isEmpty())
        {
            out.add(modId + ": tutorial without lessons");
        }
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < lessons.size(); i++)
        {
            Lesson lesson = lessons.get(i);
            String where = modId + " lesson " + (i + 1) + (lesson.name().isEmpty() ? "" : " '" + lesson.name() + "'");
            if (lesson.name().isEmpty())
            {
                out.add(where + ": no name");
            }
            if (lesson.goal().isEmpty())
            {
                out.add(where + ": no goal");
            }
            if (lesson.steps().isEmpty())
            {
                out.add(where + ": no steps");
            }
            if (lesson.steps().stream().filter(Step::milestone).count() > 1)
            {
                out.add(where + ": more than one milestone");
            }
            for (Step step : lesson.steps())
            {
                if (!ids.add(step.questId(modId)))
                {
                    out.add(where + ": step " + step.questId(modId) + " repeats an earlier step");
                }
                if (step.kind() != QuestKind.READ && step.kind() != QuestKind.CHECKLIST && step.target().id().isEmpty())
                {
                    out.add(where + ": " + step.kind().name().toLowerCase(Locale.ROOT) + " step without a target");
                }
            }
        }
        List<Quest> quests = toQuests();
        Set<String> questIds = new HashSet<>(quests.stream().map(Quest::id).toList());
        for (Quest quest : quests)
        {
            out.addAll(QuestValidator.problems(quest, questIds, registry));
        }
        return out;
    }

    private static String slug(String text)
    {
        String s = text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9:_./-]+", "_").replaceAll("^_+|_+$", "");
        return s.isEmpty() ? "step" : s;
    }
}
