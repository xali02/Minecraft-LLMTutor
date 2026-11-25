package com.mctutor.quest;

import com.mctutor.client.knowledge.IngredientRef;
import com.mctutor.client.knowledge.KnowledgeIndex;
import com.mctutor.client.knowledge.KnowledgeManifest;
import com.mctutor.client.knowledge.KnowledgePack;
import com.mctutor.client.knowledge.RecipeChain;
import com.mctutor.client.knowledge.RecipeRecord;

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

    public SkeletonBuilder(PackInputs inputs)
    {
        this(inputs, GuideHowTo.Search.NONE);
    }

    /** @param guides mod guide search; each quest gets a how-to sentence from the passage that names it */
    public SkeletonBuilder(PackInputs inputs, GuideHowTo.Search guides)
    {
        this.inputs = inputs;
        this.guides = guides;
        this.stats = new RecipeStats(inputs.recipes(), inputs.tags());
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
        return MilestoneRanker.candidates(inputs, stats, modId);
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
        List<MilestoneRanker.Candidate> all = candidates(modId);
        List<MilestoneRanker.Candidate> picked = MilestoneRanker.select(all);
        List<Quest> quests = link(modId, picked);
        PackInputs.ModInfo mod = mods.get(modId);
        String name = mod == null ? modId : mod.name();
        String icon = all.stream().filter(c -> c.kind() == QuestKind.OBTAIN_ITEM).map(MilestoneRanker.Candidate::icon)
                .findFirst().orElse(quests.isEmpty() ? null : quests.get(0).icon());
        String summary = name + ": " + quests.size() + " milestones, in the order its recipes need them.";
        return new Chapter(modId, name, summary, icon, null, quests, Chapter.SKELETON, Sections.assign(quests, inputs, stats));
    }

    /**
     * Quests for the picked candidates with prerequisites: quest B depends on quest A when A's
     * item is in B's recipe chain, and an advancement depends on its nearest picked ancestor.
     */
    public List<Quest> link(String modId, List<MilestoneRanker.Candidate> picked)
    {
        Map<String, String> itemQuest = new LinkedHashMap<>();
        Map<String, String> advancementQuest = new LinkedHashMap<>();
        for (MilestoneRanker.Candidate c : picked)
        {
            if (c.kind().targetsItem())
            {
                itemQuest.putIfAbsent(c.target(), c.questId(modId));
            }
            else if (c.kind() == QuestKind.ADVANCEMENT)
            {
                advancementQuest.put(c.target(), c.questId(modId));
            }
        }
        Map<String, String> parents = new HashMap<>();
        inputs.advancements().forEach(a -> parents.put(a.id(), a.parent()));

        Map<String, Set<String>> prerequisites = new LinkedHashMap<>();
        for (MilestoneRanker.Candidate c : picked)
        {
            Set<String> deps = new LinkedHashSet<>();
            if (c.kind().targetsItem())
            {
                for (String item : chainItems(c.target()))
                {
                    String quest = itemQuest.get(item);
                    if (quest != null)
                    {
                        deps.add(quest);
                    }
                }
            }
            else if (c.kind() == QuestKind.ADVANCEMENT)
            {
                String at = parents.get(c.target());
                for (int guard = 0; at != null && guard < 32; guard++)
                {
                    if (advancementQuest.containsKey(at))
                    {
                        deps.add(advancementQuest.get(at));
                        break;
                    }
                    at = parents.get(at);
                }
            }
            prerequisites.put(c.questId(modId), deps);
        }
        Map<String, List<String>> reduced = PrerequisiteGraph.reduce(prerequisites);

        List<Quest> quests = new ArrayList<>();
        for (MilestoneRanker.Candidate c : picked)
        {
            String id = c.questId(modId);
            if (quests.stream().anyMatch(q -> q.id().equals(id)))
            {
                continue;
            }
            quests.add(GuideHowTo.apply(guides, modId, new Quest(id, c.title(), c.detail(), c.icon(), c.kind(),
                    QuestTarget.of(c.target()), reduced.getOrDefault(id, List.of()), c.sources())));
        }
        return quests;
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
