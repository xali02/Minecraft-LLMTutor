package com.mctutor.quest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mctutor.knowledge.guide.GuideSection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The tutorial pass: one mod at a time, the model reads what the game and the guides say about the
 * mod and returns its tutorial as a {@link TutorialPlan}, which replaces the skeleton chapter. The
 * same steps run for every mod:
 * <ol>
 * <li>facts from the game ({@link TutorialFacts}: items, recipes by type and their stations, block
 * states, advancements, dimensions, bosses, tags) and the skeleton chapter as a draft;</li>
 * <li>an outline call: the model names the lessons, each with a goal, a topic and the ids it is
 * about, from the facts, the draft and the guide's table of contents;</li>
 * <li>retrieval per lesson: the mod's guide passages that best match the lesson's topic, and the
 * game knowledge base's documents about its ids;</li>
 * <li>a plan call: the whole typed tutorial as JSON; every id must be one the facts or the
 * retrieved passages named, and the plan must pass {@link TutorialPlan#problems}. Problems are
 * listed back for up to {@link #CORRECTION_ROUNDS} corrections;</li>
 * <li>a plan that still has problems is repaired by dropping the steps at fault when at least
 * {@link #KEEP_SHARE} of its steps survive, else the skeleton chapter stays;</li>
 * <li>{@link PlanOrder} puts the steps after the stations and parts they need, and each lesson's
 * milestone last; the chapter's quests and lessons come from the plan, with How, Guide and Next
 * lines from {@link TutorialText}.</li>
 * </ol>
 */
public final class TutorialWriter
{
    public static final int CORRECTION_ROUNDS = 2;
    public static final double KEEP_SHARE = 0.6;
    static final int MIN_LESSONS = 3;
    static final int MAX_LESSONS = 12;
    static final int MIN_STEPS = 2;
    static final int MAX_STEPS = 8;
    static final int TOC_LINES = 60;
    static final int OVERVIEW_PASSAGES = 4;
    static final int LESSON_PASSAGES = 3;
    static final int LESSON_DOCUMENTS = 6;
    static final int PASSAGE_CHARS = 700;
    static final int DOCUMENT_CHARS = 360;
    static final int PROBLEMS_LISTED = 40;

    /** One chat completion: the system prompt and the conversation so far, user and assistant turns alternating. */
    public interface Llm
    {
        String complete(String system, List<String> turns) throws Exception;
    }

    /** The game knowledge base: its document about an id ({@code <item>}, {@code block:<id>}, {@code entity:<id>}). */
    public interface Documents
    {
        String document(String id);

        Documents NONE = id -> "";
    }

    /**
     * The chapter to use and how it came about.
     *
     * @param plan          the plan the chapter was built from (after ordering), null when the skeleton stays
     * @param accepted      whether the chapter comes from the model's plan
     * @param repaired      whether steps at fault were dropped to accept it
     * @param calls         model calls made
     * @param problems      every problem seen, in order
     * @param finalProblems the problems of the last answer, before any repair
     */
    public record Result(Chapter chapter, TutorialPlan plan, boolean accepted, boolean repaired, int calls,
                         List<String> problems, List<String> finalProblems)
    {
    }

    /** A lesson of the outline: what it is about, and the ids it centres on. */
    record OutlineLesson(String name, String goal, String topic, List<String> ids)
    {
    }

    private TutorialWriter()
    {
    }

    // ------------------------------------------------------------------ prompts

    static String outlineSystem()
    {
        return """
                You plan the tutorial chapter of one Minecraft mod in a quest book. You get the facts the
                game reports about the mod, a draft chapter built from its recipes and advancements, and
                the table of contents and overview of the mod's guide. Work out how a new player
                progresses through this mod: what they build first, which machine or idea opens the next
                step, and where the mod ends. Then split that progression into %d to %d lessons, each
                one idea or machine the player learns, in the order they meet them. Use the draft only
                as a starting point. Answer with JSON only:
                {"lessons": [{"name": "at most 4 words", "goal": "what the player can do at the end, one sentence",
                  "topic": "a few search words for the guide", "ids": ["up to 8 ids from the facts this lesson is about"]}]}"""
                .formatted(MIN_LESSONS, MAX_LESSONS);
    }

    static String planSystem()
    {
        return """
                You write the tutorial chapter of one Minecraft mod for a quest book, as typed lessons in
                JSON. You get the game's facts about the mod, a draft chapter, and the lessons planned
                for it, each with guide passages and game documents. Write each lesson as steps the
                player does in order. Rules:
                - Lessons: keep the planned lessons unless the passages show a better order; each has a
                  "name", a "goal" (what the player can do at its end) and a "concept" (one or two
                  sentences: the idea it teaches, from the passages).
                - Steps: 2 to %d per lesson. "kind" is one of: obtain (have the item), craft (craft the
                  item), place (place the block), build (a small structure, see pattern), interact (use
                  the item "with" on the block; without "with": open the block's screen), use
                  (right-click the block), advancement, visit (a dimension), kill (a creature),
                  checklist (several "tasks" of other kinds, done in any order), read (an idea with
                  nothing to check; role reference).
                - Choose the kind that checks what the lesson teaches: place or build a machine the
                  lesson is about, interact to use it, obtain or craft for materials and products.
                - "target": an item id for obtain and craft; a block id (an item's "block") for place,
                  build, interact and use; an advancement, dimension or creature id for the others; a
                  short name for checklist and read. "count" for more than one.
                - build: "pattern": {"state": {"<property>": "<value>"}, "neighbours": [{"block": "<block id>",
                  "side": "any|above|below|horizontal"}]}: only blocks touching the target block, and
                  only states listed in the facts.
                - checklist: "tasks": [{"kind": "...", "target": "...", "count": 1}], 2 to 5 tasks.
                - "role": core (the main path; it locks what follows), side (optional), reference (read).
                - "milestone": true on the one step that reaches the lesson's goal, last in the lesson.
                - Order: a step comes after the steps that give what it needs: an item after the machine
                  (station) that makes it and after its parts; a block is obtained before it is placed.
                - "title": at most 5 words. "note": one or two sentences for the player: why and how,
                  from the passages and facts.
                - Use only ids that appear in the facts, the draft, the passages or the documents,
                  written exactly as there. Never invent an id.
                Answer with JSON only:
                {"mod": "<modid>", "summary": "one or two sentences about the mod", "lessons": [
                  {"name": "...", "goal": "...", "concept": "...", "steps": [
                    {"kind": "...", "target": "...", "title": "...", "note": "...", "role": "core", "milestone": false}]}]}"""
                .formatted(MAX_STEPS);
    }

    static String outlinePrompt(TutorialFacts facts, Chapter skeleton, List<GuideSection> guide, List<GuideSection> overview)
    {
        StringBuilder out = new StringBuilder();
        out.append("Facts from the game:\n").append(facts.text());
        out.append("\nDraft chapter (from recipes and advancements; a starting point, not the answer):\n")
                .append(TutorialFacts.draft(skeleton));
        if (!guide.isEmpty())
        {
            out.append("\nGuide table of contents:\n");
            Set<String> lines = new LinkedHashSet<>();
            guide.forEach(s -> lines.add("- " + s.guide() + (s.heading().isEmpty() ? "" : " > " + s.heading())));
            lines.stream().limit(TOC_LINES).forEach(l -> out.append(l).append('\n'));
        }
        if (!overview.isEmpty())
        {
            out.append("\nGuide overview:\n");
            overview.forEach(s -> out.append(s.render(PASSAGE_CHARS)).append('\n'));
        }
        return out.toString();
    }

    static String planPrompt(TutorialFacts facts, Chapter skeleton, List<OutlineLesson> outline, String context)
    {
        StringBuilder out = new StringBuilder();
        out.append("Mod id: ").append(facts.modId()).append("\n\nFacts from the game:\n").append(facts.text());
        out.append("\nDraft chapter (a starting point, not the answer):\n").append(TutorialFacts.draft(skeleton));
        out.append("\nPlanned lessons:\n");
        for (int i = 0; i < outline.size(); i++)
        {
            OutlineLesson l = outline.get(i);
            out.append(i + 1).append(". ").append(l.name()).append(" (goal: ").append(l.goal()).append(")");
            if (!l.ids().isEmpty())
            {
                out.append(" about ").append(String.join(", ", l.ids()));
            }
            out.append('\n');
        }
        out.append('\n').append(context);
        return out.toString();
    }

    // ------------------------------------------------------------------ the pass

    /**
     * Writes {@code modId}'s tutorial. {@code skeleton} is its skeleton chapter: the draft, and the
     * chapter kept when no plan validates.
     */
    public static Result write(SkeletonBuilder builder, String modId, Chapter skeleton, Documents documents,
                               QuestValidator.Registry registry, Llm llm)
    {
        TutorialFacts facts = TutorialFacts.of(builder, modId, skeleton);
        List<String> seen = new ArrayList<>();
        int calls = 0;

        // 1. Outline.
        List<GuideSection> guide = builder.guides().all(modId);
        List<GuideSection> overview = builder.guides().search(modId, builder.modName(modId)
                + " getting started basics first progression overview", OVERVIEW_PASSAGES);
        List<OutlineLesson> outline = null;
        try
        {
            calls++;
            String answer = llm.complete(outlineSystem(), List.of(outlinePrompt(facts, skeleton, guide, overview)));
            outline = parseOutline(answer, seen);
        }
        catch (Exception error)
        {
            seen.add("outline call failed: " + error.getMessage());
        }
        if (outline == null || outline.isEmpty())
        {
            outline = outlineOf(skeleton);
        }

        // 2. Retrieval per lesson.
        String context = lessonContext(builder, modId, outline, documents);
        Set<String> allowed = facts.idsWith(context);

        // 3. Plan, with corrections.
        List<String> turns = new ArrayList<>();
        turns.add(planPrompt(facts, skeleton, outline, context));
        TutorialPlan best = null;
        TutorialPlan last = null;
        List<String> finalProblems = List.of();
        for (int round = 0; round <= CORRECTION_ROUNDS; round++)
        {
            String answer;
            try
            {
                calls++;
                answer = llm.complete(planSystem(), turns);
            }
            catch (Exception error)
            {
                seen.add("plan call failed: " + error.getMessage());
                break;
            }
            List<String> problems = new ArrayList<>();
            TutorialPlan plan = parsePlan(modId, answer, problems);
            if (plan != null)
            {
                problems.addAll(check(plan, allowed, registry));
                last = plan;
            }
            finalProblems = List.copyOf(problems);
            seen.addAll(problems);
            if (plan != null && problems.isEmpty())
            {
                best = plan;
                break;
            }
            turns.add(answer);
            turns.add("Fix these problems and answer with the whole JSON again:\n- "
                    + String.join("\n- ", problems.stream().limit(PROBLEMS_LISTED).toList())
                    + (problems.size() > PROBLEMS_LISTED ? "\n- and " + (problems.size() - PROBLEMS_LISTED) + " more" : ""));
        }
        boolean repaired = false;
        if (best == null && last != null)
        {
            TutorialPlan kept = repair(last, allowed, registry);
            if (kept != null)
            {
                best = kept;
                repaired = true;
            }
        }
        if (best == null)
        {
            return new Result(skeleton, null, false, false, calls, seen, finalProblems);
        }
        TutorialPlan arranged = arrange(builder, facts, best);
        Chapter chapter = toChapter(builder, facts, arranged, skeleton);
        List<String> left = QuestValidator.problems(new QuestGraph("check", "", Map.of(), List.of(chapter), List.of()), registry);
        if (!left.isEmpty())
        {
            seen.addAll(left);
            return new Result(skeleton, null, false, repaired, calls, seen, finalProblems);
        }
        return new Result(chapter, arranged, true, repaired, calls, seen, finalProblems);
    }

    /** The chapter of an already accepted plan (a cached one), or null when it no longer fits the game. */
    public static Chapter fromPlan(SkeletonBuilder builder, String modId, Chapter skeleton, TutorialPlan plan,
                                   QuestValidator.Registry registry)
    {
        if (!plan.modId().equals(modId) || !plan.problems(registry).isEmpty())
        {
            return null;
        }
        TutorialFacts facts = TutorialFacts.of(builder, modId, skeleton);
        Chapter chapter = toChapter(builder, facts, arrange(builder, facts, plan), skeleton);
        return QuestValidator.problems(new QuestGraph("check", "", Map.of(), List.of(chapter), List.of()), registry).isEmpty()
                ? chapter : null;
    }

    // ------------------------------------------------------------------ parsing and checks

    static List<OutlineLesson> parseOutline(String answer, List<String> problems)
    {
        try
        {
            JsonObject root = JsonParser.parseString(stripFences(answer)).getAsJsonObject();
            List<OutlineLesson> out = new ArrayList<>();
            for (JsonElement e : root.getAsJsonArray("lessons"))
            {
                JsonObject l = e.getAsJsonObject();
                List<String> ids = new ArrayList<>();
                if (l.has("ids") && l.get("ids").isJsonArray())
                {
                    l.getAsJsonArray("ids").forEach(id -> ids.add(id.getAsString()));
                }
                out.add(new OutlineLesson(string(l, "name"), string(l, "goal"), string(l, "topic"), ids));
            }
            return out.stream().filter(l -> !l.name().isBlank()).limit(MAX_LESSONS).toList();
        }
        catch (RuntimeException error)
        {
            problems.add("the outline is not usable JSON: " + error.getMessage());
            return null;
        }
    }

    /** The skeleton's sections as an outline, when the outline call gives nothing usable. */
    static List<OutlineLesson> outlineOf(Chapter skeleton)
    {
        List<OutlineLesson> out = new ArrayList<>();
        for (Chapter.Section view : skeleton.views())
        {
            List<String> ids = view.quests().stream().map(id -> skeleton.quest(id).map(q -> q.target().id()).orElse(""))
                    .filter(s -> !s.isEmpty()).limit(8).toList();
            out.add(new OutlineLesson(view.name(), view.goal(), view.name(), ids));
        }
        return out;
    }

    /**
     * For each planned lesson, the guide passages that best match its name, topic and the names of
     * its ids (each passage shown once), and the game's documents about its ids.
     */
    static String lessonContext(SkeletonBuilder builder, String modId, List<OutlineLesson> outline, Documents documents)
    {
        Map<String, String> itemNames = new HashMap<>();
        builder.inputs().items().forEach(i -> itemNames.put(i.id(), i.name()));
        Set<String> used = new HashSet<>();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < outline.size(); i++)
        {
            OutlineLesson lesson = outline.get(i);
            StringBuilder query = new StringBuilder(lesson.name()).append(' ').append(lesson.topic());
            lesson.ids().forEach(id -> query.append(' ').append(itemNames.getOrDefault(id, PackInputs.path(id).replace('_', ' '))));
            out.append("Lesson ").append(i + 1).append(" \"").append(lesson.name()).append("\":\n");
            int shown = 0;
            for (GuideSection section : builder.guides().search(modId, query.toString(), LESSON_PASSAGES * 3))
            {
                String key = section.guide() + ">" + section.heading() + ">" + section.text().hashCode();
                if (shown < LESSON_PASSAGES && used.add(key))
                {
                    out.append("  ").append(section.render(PASSAGE_CHARS)).append('\n');
                    shown++;
                }
            }
            for (String id : lesson.ids().stream().limit(LESSON_DOCUMENTS).toList())
            {
                for (String key : List.of(id, "block:" + id, "entity:" + id))
                {
                    String doc = documents.document(key);
                    if (doc != null && !doc.isBlank())
                    {
                        out.append("  [game] ").append(doc.length() > DOCUMENT_CHARS ? doc.substring(0, DOCUMENT_CHARS) + "..." : doc)
                                .append('\n');
                    }
                }
            }
        }
        return out.toString();
    }

    /** The plan in {@code answer}, or null with a problem when it is not one. */
    static TutorialPlan parsePlan(String modId, String answer, List<String> problems)
    {
        TutorialPlan plan;
        try
        {
            plan = TutorialPlan.fromJson(stripFences(answer));
        }
        catch (RuntimeException error)
        {
            problems.add("the answer is not a usable tutorial JSON: " + error.getMessage());
            return null;
        }
        if (plan.modId().isEmpty())
        {
            plan = new TutorialPlan(modId, plan.lessons(), plan.summary());
        }
        if (!plan.modId().equals(modId))
        {
            problems.add("\"mod\" must be " + modId + ", not " + plan.modId());
            return null;
        }
        return plan;
    }

    /** Everything wrong with {@code plan}: {@link TutorialPlan#problems}, ids nobody gave, and the size of its lessons. */
    static List<String> check(TutorialPlan plan, Set<String> allowed, QuestValidator.Registry registry)
    {
        List<String> out = new ArrayList<>(plan.problems(registry));
        for (TutorialPlan.Lesson lesson : plan.lessons())
        {
            for (TutorialPlan.Step step : lesson.steps())
            {
                for (String id : stepIds(step))
                {
                    if (!allowed.contains(id))
                    {
                        out.add(step.questId(plan.modId()) + ": " + id + " is not in the facts, passages or documents");
                    }
                }
            }
            if (lesson.steps().size() > Sections.SECTION_MAX)
            {
                out.add("lesson '" + lesson.name() + "' has " + lesson.steps().size() + " steps; split it (a lesson fits one page: "
                        + "at most " + Sections.SECTION_MAX + " steps)");
            }
        }
        if (plan.lessons().size() > 2 * MAX_LESSONS)
        {
            out.add(plan.lessons().size() + " lessons; at most " + MAX_LESSONS + " are enough");
        }
        return out;
    }

    /** The game ids a step names: its target (unless a checklist or read name), the item used, pattern blocks, task targets, icon. */
    static List<String> stepIds(TutorialPlan.Step step)
    {
        List<String> out = new ArrayList<>();
        if (step.kind() != QuestKind.CHECKLIST && step.kind() != QuestKind.READ)
        {
            out.add(step.target().id());
        }
        if (!step.target().with().isEmpty())
        {
            out.add(step.target().with());
        }
        if (step.pattern() != null)
        {
            step.pattern().blocks().stream().filter(b -> !out.contains(b)).forEach(out::add);
        }
        for (SubTask task : step.tasks())
        {
            out.add(task.target().id());
            if (!task.target().with().isEmpty())
            {
                out.add(task.target().with());
            }
        }
        if (!step.icon().isEmpty())
        {
            out.add(step.icon());
        }
        return out;
    }

    /**
     * {@code plan} without the steps at fault (unknown or ungiven ids, repeats), extra milestones
     * and empty lessons; a lesson without a name or goal gets one from its steps. Null when fewer
     * than {@link #KEEP_SHARE} of the steps survive or problems remain.
     */
    static TutorialPlan repair(TutorialPlan plan, Set<String> allowed, QuestValidator.Registry registry)
    {
        int total = plan.steps().size();
        Set<String> ids = new HashSet<>();
        List<TutorialPlan.Lesson> lessons = new ArrayList<>();
        int kept = 0;
        for (TutorialPlan.Lesson lesson : plan.lessons())
        {
            List<TutorialPlan.Step> steps = new ArrayList<>();
            boolean milestone = false;
            for (TutorialPlan.Step step : lesson.steps())
            {
                String id = step.questId(plan.modId());
                boolean given = stepIds(step).stream().allMatch(allowed::contains);
                Quest quest = new TutorialPlan(plan.modId(), List.of(new TutorialPlan.Lesson("x", "x", "", List.of(step))))
                        .toQuests().get(0);
                if (!given || ids.contains(id) || !QuestValidator.problems(quest, Set.of(), registry).isEmpty()
                        || step.kind() != QuestKind.READ && step.kind() != QuestKind.CHECKLIST && step.target().id().isEmpty())
                {
                    continue;
                }
                ids.add(id);
                if (step.milestone() && milestone)
                {
                    step = step.withMilestone(false);
                }
                milestone |= step.milestone();
                steps.add(step);
            }
            if (steps.isEmpty())
            {
                continue;
            }
            kept += steps.size();
            String name = lesson.name().isEmpty() ? "Lesson " + (lessons.size() + 1) : lesson.name();
            String goal = lesson.goal();
            if (goal.isEmpty())
            {
                TutorialPlan.Step lastStep = steps.get(steps.size() - 1);
                goal = Sections.goal(new Quest("x", lastStep.title().isEmpty() ? lastStep.target().id() : lastStep.title(), "",
                        null, lastStep.kind(), lastStep.target(), List.of(), List.of()));
            }
            lessons.add(new TutorialPlan.Lesson(name, goal, lesson.concept(), steps));
        }
        if (total == 0 || kept < KEEP_SHARE * total)
        {
            return null;
        }
        TutorialPlan out = plan.withLessons(lessons);
        return check(out, allowed, registry).isEmpty() ? out : null;
    }

    // ------------------------------------------------------------------ order and chapter

    /**
     * {@link #order}, then lessons of 2 to {@link #MAX_STEPS} steps ({@link PlanOrder#fit}); a cut
     * lesson's earlier parts get a goal from their last step.
     */
    static TutorialPlan arrange(SkeletonBuilder builder, TutorialFacts facts, TutorialPlan plan)
    {
        return PlanOrder.fit(order(builder, facts, plan), MIN_STEPS, MAX_STEPS, step -> Sections.goal(new Quest("goal",
                step.title().isEmpty() ? defaultTitle(step, facts) : step.title(), "", null, step.kind(), step.target(),
                List.of(), List.of())));
    }

    /** {@link PlanOrder} with the needs the skeleton reads from recipes and stations. */
    static TutorialPlan order(SkeletonBuilder builder, TutorialFacts facts, TutorialPlan plan)
    {
        String modId = plan.modId();
        Map<String, String> parent = new HashMap<>();
        builder.inputs().advancements().forEach(a -> parent.put(a.id(), a.parent()));
        Map<String, String> shows = new HashMap<>();
        builder.inputs().advancements().forEach(a -> shows.put(a.id(), a.icon()));
        return PlanOrder.arrange(plan, new PlanOrder.Needs()
        {
            /** The item a check of {@code kind} on {@code target} is about. */
            private String subject(QuestKind kind, QuestTarget target)
            {
                if (kind.targetsItem())
                {
                    return target.id();
                }
                if (kind.targetsBlock())
                {
                    return facts.itemOf(target.id());
                }
                if (kind == QuestKind.ADVANCEMENT)
                {
                    // An advancement other than the root gives the mod's own item it shows (as in the skeleton).
                    String icon = shows.get(target.id());
                    return icon != null && parent.get(target.id()) != null && PackInputs.namespace(icon).equals(modId)
                            && !builder.ubiquitous(icon) ? icon : null;
                }
                return null;
            }

            private Set<String> gives(QuestKind kind, QuestTarget target)
            {
                Set<String> out = new LinkedHashSet<>();
                String item = subject(kind, target);
                if (item != null && (kind.targetsItem() || kind == QuestKind.PLACE_BLOCK || kind == QuestKind.BUILD
                        || kind == QuestKind.ADVANCEMENT))
                {
                    out.add(item);
                }
                return out;
            }

            private Set<String> wants(QuestKind kind, QuestTarget target)
            {
                Set<String> out = new LinkedHashSet<>();
                String item = subject(kind, target);
                if (item != null)
                {
                    out.addAll(ChapterQuality.needs(builder, item));
                    if (kind.targetsBlock())
                    {
                        out.add(item);
                    }
                }
                if (!target.with().isEmpty())
                {
                    out.add(target.with());
                }
                return out;
            }

            @Override
            public Set<String> provides(TutorialPlan.Step step)
            {
                Set<String> out = gives(step.kind(), step.target());
                step.tasks().forEach(t -> out.addAll(gives(t.kind(), t.target())));
                return out;
            }

            @Override
            public Set<String> needs(TutorialPlan.Step step)
            {
                Set<String> out = wants(step.kind(), step.target());
                step.tasks().forEach(t -> out.addAll(wants(t.kind(), t.target())));
                if (step.pattern() != null)
                {
                    step.pattern().neighbours().stream().map(n -> facts.itemOf(n.block())).filter(i -> i != null).forEach(out::add);
                }
                out.removeAll(provides(step));
                return out;
            }
        });
    }

    /**
     * The chapter of an ordered plan: its quests and lessons, a title for every step that has none,
     * an icon for a block step whose block is no item, and the How, Guide and Next lines.
     */
    static Chapter toChapter(SkeletonBuilder builder, TutorialFacts facts, TutorialPlan plan, Chapter skeleton)
    {
        List<TutorialPlan.Lesson> lessons = new ArrayList<>();
        for (TutorialPlan.Lesson lesson : plan.lessons())
        {
            List<TutorialPlan.Step> steps = new ArrayList<>();
            for (TutorialPlan.Step step : lesson.steps())
            {
                String title = step.title().isEmpty() ? defaultTitle(step, facts) : step.title();
                String icon = step.icon();
                if (icon.isEmpty() && step.kind().targetsBlock() && facts.itemOf(step.target().id()) != null
                        && !facts.itemOf(step.target().id()).equals(step.target().id()))
                {
                    icon = facts.itemOf(step.target().id());
                }
                if (icon.isEmpty() && step.kind() == QuestKind.ADVANCEMENT)
                {
                    icon = builder.inputs().advancements().stream().filter(a -> a.id().equals(step.target().id()))
                            .map(PackInputs.AdvancementInfo::icon).filter(i -> i != null).findFirst().orElse("");
                }
                if (icon.isEmpty() && step.kind() == QuestKind.CHECKLIST && !step.tasks().isEmpty())
                {
                    SubTask first = step.tasks().get(0);
                    String item = first.kind().targetsItem() ? first.target().id() : facts.itemOf(first.target().id());
                    icon = item == null ? "" : item;
                }
                steps.add(step.withText(title, icon));
            }
            lessons.add(new TutorialPlan.Lesson(lesson.name(), lesson.goal(), lesson.concept(), steps));
        }
        TutorialPlan titled = plan.withLessons(lessons);
        List<Quest> quests = titled.toQuests();
        Map<String, String> leads = new HashMap<>();
        quests.forEach(q -> leads.put(q.id(), q.description()));
        List<Quest> written = new TutorialText(builder).write(plan.modId(), quests, leads);
        List<Chapter.Section> sections = titled.toSections();
        String summary = plan.summary().isEmpty()
                ? new TutorialText(builder).summary(plan.modId(), skeleton.title(), written, sections.size()) : plan.summary();
        return new Chapter(plan.modId(), skeleton.title(), summary, skeleton.icon(), skeleton.position(), written, Chapter.LLM,
                sections);
    }

    /** "Mechanical Press", "Place Mechanical Press", "Use Depot": a title from the step's target. */
    static String defaultTitle(TutorialPlan.Step step, TutorialFacts facts)
    {
        String id = step.target().id();
        String item = step.kind().targetsBlock() && facts.itemOf(id) != null ? facts.itemOf(id) : id;
        String name = step.kind() == QuestKind.CHECKLIST || step.kind() == QuestKind.READ
                ? step.target().id() : facts.name(item);
        return switch (step.kind())
        {
            case PLACE_BLOCK -> "Place " + name;
            case BUILD -> "Build " + name;
            case USE_BLOCK, INTERACT -> "Use " + name;
            case VISIT_DIMENSION -> "Enter " + name;
            case KILL_ENTITY -> "Defeat " + name;
            default -> name;
        };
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
}
