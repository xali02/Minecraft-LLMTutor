package com.mctutor.quest;

import com.mctutor.client.knowledge.IngredientRef;
import com.mctutor.client.knowledge.KnowledgeIndex;
import com.mctutor.client.knowledge.KnowledgeManifest;
import com.mctutor.client.knowledge.KnowledgePack;
import com.mctutor.client.knowledge.RecipeChain;
import com.mctutor.client.knowledge.RecipeRecord;
import com.mctutor.knowledge.guide.Tutorial;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Step A of graph generation: a complete quest graph from the recipes, registries and
 * advancements alone, with no network. Always available; the LLM pass only rewrites it.
 */
public final class SkeletonBuilder
{
    /** A mod needs this many items (or a dimension or boss) to count as content. */
    static final int MIN_CONTENT_ITEMS = 3;
    static final int CHAIN_DEPTH = 4;
    static final int CHAIN_RECIPES = 48;
    static final int CHAIN_PER_ITEM = 2;
    static final int NAMED_TAG_SIZE = 2;

    private final PackInputs inputs;
    private final RecipeStats stats;
    private final KnowledgeIndex index;
    private final Map<String, PackInputs.ModInfo> mods = new LinkedHashMap<>();

    private final GuideHowTo.Search guides;
    private final Stations stations;
    private final Tutorial.Source tutorials;

    public SkeletonBuilder(PackInputs inputs)
    {
        this(inputs, GuideHowTo.Search.NONE);
    }

    /** @param guides mod guide search; each quest gets a how-to sentence from the passage that names it */
    public SkeletonBuilder(PackInputs inputs, GuideHowTo.Search guides)
    {
        this(inputs, guides, Tutorial.Source.NONE);
    }

    /** @param tutorials progression tutorials; a mod with one gets its quests, sections and order from it */
    public SkeletonBuilder(PackInputs inputs, GuideHowTo.Search guides, Tutorial.Source tutorials)
    {
        this.inputs = inputs;
        this.guides = guides;
        this.tutorials = tutorials;
        this.stats = new RecipeStats(inputs.recipes(), inputs.tags());
        this.stations = new Stations(inputs);
        KnowledgeManifest manifest = new KnowledgeManifest(KnowledgeManifest.SCHEMA_VERSION, "quest-build", "", "1.20.1",
                inputs.recipes().size(), inputs.tags().size(), 0, List.of());
        this.index = KnowledgeIndex.fromPack(new KnowledgePack(manifest, inputs.recipes(), inputs.tags(), List.of()));
        inputs.mods().forEach(m -> mods.put(m.id(), m));
    }

    public GuideHowTo.Search guides()
    {
        return guides;
    }

    public PackInputs inputs()
    {
        return inputs;
    }

    public Stations stations()
    {
        return stations;
    }

    RecipeStats stats()
    {
        return stats;
    }

    /**
     * The stations an item needs: those of its first recipe, unless some recipe makes it on a
     * crafting table (then the station is optional and no quest waits for it).
     */
    public List<String> stationsFor(String itemId)
    {
        List<RecipeRecord> recipes = stats.producing(itemId);
        if (recipes.isEmpty() || recipes.stream().anyMatch(r -> r.type().equals("minecraft:crafting")))
        {
            return List.of();
        }
        return stations.of(recipes.get(0).type()).stream().filter(s -> !s.equals(itemId)).toList();
    }

    /** Mods that get a chapter: not the platform, not a skipped library, and with content of their own. */
    public Set<String> contentMods()
    {
        Map<String, Integer> items = new HashMap<>();
        inputs.items().forEach(i -> items.merge(i.modId(), 1, Integer::sum));
        Set<String> out = new TreeSet<>();
        for (PackInputs.ModInfo mod : inputs.mods())
        {
            String id = mod.id();
            if (PackInputs.PLATFORM.contains(id) || inputs.skipped().contains(id))
            {
                continue;
            }
            boolean world = inputs.dimensions().stream().anyMatch(d -> PackInputs.namespace(d).equals(id))
                    || inputs.bosses().stream().anyMatch(b -> PackInputs.namespace(b.id()).equals(id));
            if (items.getOrDefault(id, 0) >= MIN_CONTENT_ITEMS || world)
            {
                out.add(id);
            }
        }
        return out;
    }

    /** Every candidate milestone of {@code modId}, for the LLM pass to choose from. */
    public List<MilestoneRanker.Candidate> candidates(String modId)
    {
        return MilestoneRanker.candidates(inputs, stats, modId, mentioned(modId));
    }

    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("`([a-z0-9_.-]+:[a-z0-9_/.-]+)`");
    private final Map<String, Set<String>> mentioned = new HashMap<>();

    /** Item ids the mod's guide passages name in backticks, as the guides write ids. */
    Set<String> mentioned(String modId)
    {
        return mentioned.computeIfAbsent(modId, id ->
        {
            Set<String> out = new HashSet<>();
            for (com.mctutor.knowledge.guide.GuideSection section : guides.all(id))
            {
                java.util.regex.Matcher m = ID.matcher(section.text());
                while (m.find())
                {
                    out.add(m.group(1));
                }
            }
            return out;
        });
    }

    /** The whole graph; chapters keep the map positions they had in {@code previous}, if given. */
    public QuestGraph build(String fingerprint, String generatedAt, QuestGraph previous)
    {
        Set<String> content = contentMods();
        List<Chapter> chapters = new ArrayList<>();
        for (String modId : content)
        {
            Chapter chapter = chapter(modId);
            if (!chapter.quests().isEmpty())
            {
                chapters.add(chapter);
            }
        }
        Set<String> withChapter = new HashSet<>();
        chapters.forEach(c -> withChapter.add(c.modId()));
        List<QuestLink> links = CrossLinks.compute(chapters, this);
        List<ModEdge> edges = ModEdges.withQuestLinks(ModEdges.compute(inputs, withChapter), links, chapters);
        return new QuestGraph(fingerprint, generatedAt, modVersions(), MapLayout.place(chapters, edges,
                savedPositions(previous)), edges, links);
    }

    public Map<String, String> modVersions()
    {
        Map<String, String> out = new LinkedHashMap<>();
        inputs.mods().forEach(m -> out.put(m.id(), m.version()));
        return out;
    }

    static Map<String, GridPos> savedPositions(QuestGraph previous)
    {
        Map<String, GridPos> out = new HashMap<>();
        if (previous != null)
        {
            previous.chapters().forEach(c -> out.put(c.modId(), c.position()));
        }
        return out;
    }

    /** {@code modId}'s skeleton chapter: the selected milestones linked by recipe chains. */
    public Chapter chapter(String modId)
    {
        Tutorial tutorial = tutorials.of(modId);
        if (tutorial != null && !tutorial.steps().isEmpty())
        {
            return tutorialChapter(modId, tutorial);
        }
        List<MilestoneRanker.Candidate> all = candidates(modId);
        List<MilestoneRanker.Candidate> picked = withStations(MilestoneRanker.select(all), all);
        List<Quest> quests = link(modId, picked);
        PackInputs.ModInfo mod = mods.get(modId);
        String name = mod == null ? modId : mod.name();
        String icon = all.stream().filter(c -> c.kind() == QuestKind.OBTAIN_ITEM).map(MilestoneRanker.Candidate::icon)
                .findFirst().orElse(quests.isEmpty() ? null : quests.get(0).icon());
        TutorialText text = new TutorialText(this);
        List<Chapter.Section> sections = text.intros(modId, Sections.assign(quests, inputs, stats), quests);
        String summary = text.summary(modId, name, quests, sections.size());
        return new Chapter(modId, name, summary, icon, null, quests, Chapter.SKELETON, sections);
    }

    /** The mod's tutorial, or null. */
    public Tutorial tutorial(String modId)
    {
        return tutorials.of(modId);
    }

    /**
     * A chapter that follows the mod's tutorial: its steps are the item quests (opening with the
     * tutorial's note), joined by the mod's dimensions, bosses and advancements as the skeleton
     * picks them. Prerequisites come from recipes and stations as for any chapter; a step that
     * still has none follows the step before it in its stage. Each stage is a section, with the stage's prose
     * as its intro; other quests join the section of their latest prerequisite.
     */
    Chapter tutorialChapter(String modId, Tutorial tutorial)
    {
        List<MilestoneRanker.Candidate> all = candidates(modId);
        List<MilestoneRanker.Candidate> picked = new ArrayList<>(MilestoneRanker.select(all).stream()
                .filter(c -> !c.kind().targetsItem()).toList());
        Map<String, PackInputs.ItemInfo> items = new HashMap<>();
        inputs.items().forEach(i -> items.put(i.id(), i));
        Set<String> shown = new HashSet<>();
        picked.forEach(c -> shown.add(String.valueOf(c.icon())));
        Map<String, String> stepNotes = new LinkedHashMap<>();
        Map<String, Integer> itemStage = new HashMap<>();
        for (int s = 0; s < tutorial.stages().size(); s++)
        {
            for (Tutorial.Step step : tutorial.stages().get(s).steps())
            {
                PackInputs.ItemInfo info = items.get(step.item());
                if (info == null || stepNotes.containsKey(step.item()))
                {
                    continue;
                }
                stepNotes.put(step.item(), step.note());
                itemStage.put(step.item(), s);
                if (shown.contains(step.item()))
                {
                    continue; // an advancement already asks for it and takes the note
                }
                MilestoneRanker.Candidate known = all.stream()
                        .filter(c -> c.kind() == QuestKind.OBTAIN_ITEM && c.target().equals(step.item())).findFirst().orElse(null);
                picked.add(known != null ? known : new MilestoneRanker.Candidate(QuestKind.OBTAIN_ITEM, step.item(), info.name(),
                        step.item(), 0, "", stats.producing(step.item()).stream().limit(2).map(r -> "recipe:" + r.id()).toList()));
            }
        }
        List<MilestoneRanker.Candidate> withMachines = withStations(picked, all);
        // A quest for a step's item (or an advancement showing it) takes the step's note and stage.
        Map<String, String> notes = new HashMap<>();
        Map<String, Integer> stageOf = new HashMap<>();
        Map<String, String> stepQuest = new LinkedHashMap<>();
        for (MilestoneRanker.Candidate c : withMachines)
        {
            String item = c.kind().targetsItem() ? c.target() : c.icon();
            if (item == null || !stepNotes.containsKey(item) || stepQuest.containsKey(item) && c.kind() == QuestKind.ADVANCEMENT)
            {
                continue;
            }
            stepQuest.putIfAbsent(item, c.questId(modId));
            stageOf.put(c.questId(modId), itemStage.get(item));
            if (!stepNotes.get(item).isBlank())
            {
                notes.put(c.questId(modId), stepNotes.get(item));
            }
        }
        List<Quest> linked = link(modId, withMachines, notes, new HashSet<>(stepQuest.values()));
        // A step with no prerequisite follows the step before it, so the tutorial reads as one line.
        Map<String, List<String>> deps = new LinkedHashMap<>();
        linked.forEach(q -> deps.put(q.id(), new ArrayList<>(q.prerequisites())));
        // Within a stage, a step whose needs all lie in earlier stages (or that needs nothing) follows
        // the stage's step before it: the tutorial's own order, so a stage reads as a path rather than
        // a list. The first step of a stage that needs nothing starts its page.
        String previous = null;
        int previousStage = -1;
        for (String item : stepNotes.keySet())
        {
            String quest = stepQuest.get(item);
            if (quest == null || !deps.containsKey(quest))
            {
                continue;
            }
            int stage = itemStage.get(item);
            boolean needsThisStage = deps.get(quest).stream().anyMatch(d -> stageOf.getOrDefault(d, -1) == stage);
            if (previous != null && stage == previousStage && !needsThisStage)
            {
                deps.get(quest).add(previous);
            }
            previous = quest;
            previousStage = stage;
        }
        Map<String, List<String>> reduced = PrerequisiteGraph.reduce(deps);
        List<Quest> relinked = linked.stream().map(q -> q.withPrerequisites(reduced.getOrDefault(q.id(), List.of()))).toList();
        // Next lines follow the final links.
        List<Quest> quests = new TutorialText(this).write(modId, relinked, leads(modId, withMachines, notes));
        List<Chapter.Section> sections = Sections.stages(tutorial, quests, stageOf);
        PackInputs.ModInfo mod = mods.get(modId);
        String name = mod == null ? modId : mod.name();
        String icon = stepNotes.isEmpty() ? null : stepNotes.keySet().iterator().next();
        String summary = new TutorialText(this).summary(modId, name, quests, sections.size());
        return new Chapter(modId, name, summary, icon, null, quests, Chapter.SKELETON, sections);
    }

    /** The lead line of each quest: an advancement's or a dimension's own text, then the tutorial note. */
    private Map<String, String> leads(String modId, List<MilestoneRanker.Candidate> picked, Map<String, String> notes)
    {
        Map<String, String> out = new HashMap<>();
        for (MilestoneRanker.Candidate c : picked)
        {
            String own = c.kind().targetsItem() ? "" : c.detail();
            String note = notes.getOrDefault(c.questId(modId), "");
            out.put(c.questId(modId), note.isBlank() ? own : own.isBlank() ? note : own + "\n" + note);
        }
        return out;
    }

    /**
     * {@code picked} plus the candidates for stations its items need that no picked quest provides
     * yet (an advancement provides the item it shows), so "press a sheet" has a press quest before it.
     */
    List<MilestoneRanker.Candidate> withStations(List<MilestoneRanker.Candidate> picked, List<MilestoneRanker.Candidate> all)
    {
        List<MilestoneRanker.Candidate> out = new ArrayList<>(picked);
        Set<String> provided = new HashSet<>();
        picked.forEach(c -> provided.add(c.kind().targetsItem() ? c.target() : String.valueOf(c.icon())));
        for (int i = 0; i < out.size(); i++)
        {
            MilestoneRanker.Candidate c = out.get(i);
            if (!c.kind().targetsItem())
            {
                continue;
            }
            for (String station : chainStations(c.target()))
            {
                if (provided.add(station))
                {
                    all.stream().filter(x -> x.kind() == QuestKind.OBTAIN_ITEM && x.target().equals(station))
                            .findFirst().ifPresent(out::add);
                }
            }
        }
        return out;
    }

    /**
     * Quests for the picked candidates with prerequisites. Every quest "provides" an item: an item
     * quest its target, an advancement the item it shows (unless every mod uses that item). Quest
     * B then needs:
     * <ul>
     * <li>for an advancement, its nearest picked ancestor in the advancement tree;</li>
     * <li>the providers of items in B's recipe chain (for an advancement, the chain of the item it
     * shows, except for the root), so a shaft needs the "Andesite Alloy" advancement;</li>
     * <li>the providers of the station that makes B's item (a sheet made by pressing needs the
     * mechanical press), unless the item can also be crafted by hand.</li>
     * </ul>
     * Cycles are broken (ancestors win, being listed first) and implied links removed.
     */
    public List<Quest> link(String modId, List<MilestoneRanker.Candidate> picked)
    {
        return link(modId, picked, Map.of(), null);
    }

    /**
     * As {@link #link(String, List)}, with lead lines (tutorial notes) for some quests. With
     * {@code steps} (the quests of a tutorial's steps; null outside a tutorial), an advancement that
     * is a step does not follow its ancestor in the advancement tree but the tutorial's order,
     * because a mod's advancement tree is often one long display chain rather than an order of
     * needs; other advancements still follow their branch.
     */
    List<Quest> link(String modId, List<MilestoneRanker.Candidate> picked, Map<String, String> notes, Set<String> steps)
    {
        boolean tutorial = steps != null;
        Map<String, String> providers = new LinkedHashMap<>();
        Map<String, String> advancementQuest = new LinkedHashMap<>();
        for (MilestoneRanker.Candidate c : picked)
        {
            if (c.kind().targetsItem())
            {
                providers.putIfAbsent(c.target(), c.questId(modId));
            }
            else if (c.kind() == QuestKind.ADVANCEMENT)
            {
                advancementQuest.put(c.target(), c.questId(modId));
            }
        }
        for (MilestoneRanker.Candidate c : picked)
        {
            // An advancement provides the item it shows only when that is the mod's own item: a
            // compacting advancement that shows an iron block does not make iron blocks.
            if (c.kind() == QuestKind.ADVANCEMENT && c.icon() != null && PackInputs.namespace(c.icon()).equals(modId)
                    && !ubiquitous(c.icon()))
            {
                providers.putIfAbsent(c.icon(), c.questId(modId));
            }
        }
        Map<String, String> parents = new HashMap<>();
        inputs.advancements().forEach(a -> parents.put(a.id(), a.parent()));
        Map<String, String> advancementOf = new HashMap<>();
        advancementQuest.forEach((adv, quest) -> advancementOf.put(quest, adv));

        Map<String, Set<String>> prerequisites = new LinkedHashMap<>();
        for (MilestoneRanker.Candidate c : picked)
        {
            String self = c.questId(modId);
            Set<String> deps = new LinkedHashSet<>();
            String item = null;
            if (c.kind().targetsItem())
            {
                item = c.target();
            }
            String treeParent = null;
            if (c.kind() == QuestKind.ADVANCEMENT)
            {
                String at = parents.get(c.target());
                for (int guard = 0; at != null && guard < 32; guard++)
                {
                    if (advancementQuest.containsKey(at))
                    {
                        treeParent = advancementQuest.get(at);
                        break;
                    }
                    at = parents.get(at);
                }
                // In a tutorial chapter a step follows the tutorial, not the advancement tree.
                if (treeParent != null && !(tutorial && steps.contains(self)))
                {
                    deps.add(treeParent);
                }
                // An advancement that shows another quest's item comes after that quest.
                String shown = c.icon() == null ? null : providers.get(c.icon());
                if (shown != null && !shown.equals(self) && !(advancementOf.containsKey(shown)
                        && descends(advancementOf.get(shown), c.target(), parents)))
                {
                    deps.add(shown);
                }
                // The root starts the chapter: its icon is a logo, not something it asks for.
                if (parents.get(c.target()) != null && c.icon() != null && self.equals(providers.get(c.icon())))
                {
                    item = c.icon();
                }
            }
            if (item != null)
            {
                for (String station : chainStations(item))
                {
                    String quest = providers.get(station);
                    if (quest != null && !(c.kind() == QuestKind.ADVANCEMENT && advancementOf.containsKey(quest)
                            && descends(advancementOf.get(quest), c.target(), parents)))
                    {
                        deps.add(quest);
                    }
                }
                for (String part : chainItems(item))
                {
                    String quest = providers.get(part);
                    // An advancement never waits for one further down its own branch.
                    if (quest != null && !(c.kind() == QuestKind.ADVANCEMENT && advancementOf.containsKey(quest)
                            && descends(advancementOf.get(quest), c.target(), parents)))
                    {
                        deps.add(quest);
                    }
                }
            }
            deps.remove(self);
            prerequisites.put(self, deps);
        }
        Map<String, List<String>> reduced = PrerequisiteGraph.reduce(prerequisites);

        List<Quest> quests = new ArrayList<>();
        Map<String, String> leads = new HashMap<>();
        for (MilestoneRanker.Candidate c : picked)
        {
            String id = c.questId(modId);
            if (quests.stream().anyMatch(q -> q.id().equals(id)))
            {
                continue;
            }
            // An item's recipe line is rewritten as the How line; other kinds keep their own text as the lead.
            leads.put(id, c.kind().targetsItem() ? "" : c.detail());
            quests.add(new Quest(id, c.title(), "", c.icon(), c.kind(), QuestTarget.of(c.target()),
                    reduced.getOrDefault(id, List.of()), c.sources()));
        }
        if (!notes.isEmpty())
        {
            leads.putAll(leads(modId, picked, notes));
        }
        return new TutorialText(this).write(modId, quests, leads);
    }

    /**
     * The stations needed to make {@code itemId}: its own, and those of every part it cannot do
     * without that only a machine makes (a copper valve handle needs a copper sheet, which only
     * the mechanical press makes). Parts are followed through the item's main recipe (a crafting
     * one when there is one): item ingredients, and tags whose every member needs a machine. An
     * optional alternative (a nugget that a fan could also wash out of ore) never counts, and only the
     * mod's own parts are followed. Cached.
     */
    public Set<String> chainStations(String itemId)
    {
        Set<String> cached = chainStations.get(itemId);
        if (cached != null)
        {
            return cached;
        }
        Set<String> out = new LinkedHashSet<>(stationsFor(itemId));
        requiredStations(itemId, out, new HashSet<>(Set.of(itemId)), 0);
        out.remove(itemId);
        chainStations.put(itemId, out);
        return out;
    }

    private void requiredStations(String itemId, Set<String> out, Set<String> seen, int depth)
    {
        List<RecipeRecord> recipes = stats.producing(itemId);
        if (recipes.isEmpty() || depth >= CHAIN_DEPTH)
        {
            return;
        }
        RecipeRecord main = recipes.stream().filter(r -> r.type().equals("minecraft:crafting")).findFirst().orElse(recipes.get(0));
        String mod = PackInputs.namespace(itemId);
        for (IngredientRef ingredient : main.ingredients())
        {
            List<String> members = ingredient.isItem() ? List.of(ingredient.id()) : stats.tagMembers(ingredient.id());
            // Only the mod's own parts: vanilla and other mods' items are found or mined in the
            // world (nether quartz) even when a recipe could also make them.
            if (members.isEmpty() || members.stream().anyMatch(m -> !PackInputs.namespace(m).equals(mod)))
            {
                continue;
            }
            if (members.stream().allMatch(m -> !stationsFor(m).isEmpty()))
            {
                out.addAll(stationsFor(members.get(0)));
            }
            else if (ingredient.isItem() && seen.add(ingredient.id()))
            {
                requiredStations(ingredient.id(), out, seen, depth + 1);
            }
        }
    }

    private final Map<String, Set<String>> chainStations = new HashMap<>();

    /** Whether advancement {@code id} is below {@code ancestor} in the advancement tree. */
    static boolean descends(String id, String ancestor, Map<String, String> parents)
    {
        String at = parents.get(id);
        for (int guard = 0; at != null && guard < 64; guard++)
        {
            if (at.equals(ancestor))
            {
                return true;
            }
            at = parents.get(at);
        }
        return false;
    }

    private final Map<String, Set<String>> chains = new HashMap<>();

    /** Recipes that take {@code itemId}, directly or through a tag. */
    int uses(String itemId)
    {
        return stats.globalUses(itemId);
    }

    /** Items so many recipes take (ingots, sticks) that they say nothing about one quest. */
    boolean ubiquitous(String itemId)
    {
        int uses = stats.globalUses(itemId);
        return uses >= CrossLinks.UBIQUITOUS_MIN_USES && uses > CrossLinks.UBIQUITOUS_SHARE * stats.totalRecipes;
    }

    /** Items and tag members used anywhere in the recipe chain that makes {@code itemId}, itself excluded; cached. */
    Set<String> chainItems(String itemId)
    {
        return chains.computeIfAbsent(itemId, this::walkChain);
    }

    private final Map<String, Set<String>> namedChains = new HashMap<>();

    /**
     * Items a recipe chain asks for by name: direct item ingredients, and the members of a tag
     * with at most {@link #NAMED_TAG_SIZE} members (a tag of one specific material). A wide tag
     * like logs or planks is satisfied by any member, so it says nothing about a particular mod.
     */
    Set<String> namedChainItems(String itemId)
    {
        return namedChains.computeIfAbsent(itemId, id ->
        {
            RecipeChain chain = index.recipeChain(id, CHAIN_DEPTH, CHAIN_RECIPES, CHAIN_PER_ITEM);
            Set<String> out = new LinkedHashSet<>();
            for (RecipeRecord recipe : chain.recipes())
            {
                for (IngredientRef ingredient : recipe.ingredients())
                {
                    if (ingredient.isItem())
                    {
                        out.add(ingredient.id());
                    }
                    else if (stats.tagMembers(ingredient.id()).size() <= NAMED_TAG_SIZE)
                    {
                        out.addAll(stats.tagMembers(ingredient.id()));
                    }
                }
            }
            out.remove(id);
            return out;
        });
    }

    private Set<String> walkChain(String itemId)
    {
        RecipeChain chain = index.recipeChain(itemId, CHAIN_DEPTH, CHAIN_RECIPES, CHAIN_PER_ITEM);
        Set<String> out = new LinkedHashSet<>();
        for (RecipeRecord recipe : chain.recipes())
        {
            for (IngredientRef ingredient : recipe.ingredients())
            {
                if (ingredient.isItem())
                {
                    out.add(ingredient.id());
                }
                else
                {
                    out.addAll(stats.tagMembers(ingredient.id()));
                }
            }
        }
        out.remove(itemId);
        return out;
    }
}
