package com.mctutor.client.knowledge;

import com.google.gson.reflect.TypeToken;

import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;

/**
 * In-memory knowledge index built from an exported pack.
 *
 * <p>This is the SQLite-equivalent store: maps by result, ingredient item, and
 * ingredient tag, plus a reverse item→tag index so a material query hits both
 * concrete items and {@code #forge:ingots/iron}-style slots.
 *
 * <p>The interface is the query surface M4's retriever will call. Construction
 * hides the maps; callers never see them.
 */
public final class KnowledgeIndex
{
    public static final int DEFAULT_MAX_DEPTH = 4;
    public static final int DEFAULT_MAX_RECIPES = 32;
    public static final int DEFAULT_MAX_PER_ITEM = 3;

    private static final Type RECIPE_LIST = new TypeToken<List<RecipeRecord>>()
    {
    }.getType();
    private static final Type TAG_LIST = new TypeToken<List<TagRecord>>()
    {
    }.getType();
    private static final Type ADVANCEMENT_LIST = new TypeToken<List<AdvancementNode>>()
    {
    }.getType();

    private final KnowledgeManifest manifest;
    private final Map<String, RecipeRecord> recipesById;
    private final Map<String, List<RecipeRecord>> byResult;
    private final Map<String, List<RecipeRecord>> byIngredientItem;
    private final Map<String, List<RecipeRecord>> byIngredientTag;
    private final Map<String, TagRecord> itemTagsById;
    private final Map<String, TagRecord> blockTagsById;
    private final Map<String, List<String>> itemTagsByMember;
    private final Map<String, AdvancementNode> advancementsById;

    private KnowledgeIndex(
            KnowledgeManifest manifest,
            List<RecipeRecord> recipes,
            List<TagRecord> tags,
            List<AdvancementNode> advancements)
    {
        this.manifest = manifest;

        Map<String, RecipeRecord> byId = new HashMap<>();
        Map<String, List<RecipeRecord>> resultIndex = new HashMap<>();
        Map<String, List<RecipeRecord>> itemSlotIndex = new HashMap<>();
        Map<String, List<RecipeRecord>> tagSlotIndex = new HashMap<>();
        for (RecipeRecord recipe : recipes)
        {
            byId.put(recipe.id(), recipe);
            if (recipe.resultId() != null && !recipe.resultId().isBlank())
            {
                resultIndex.computeIfAbsent(recipe.resultId(), key -> new ArrayList<>()).add(recipe);
            }
            for (IngredientRef ingredient : recipe.ingredients())
            {
                if (ingredient.isItem())
                {
                    itemSlotIndex.computeIfAbsent(ingredient.id(), key -> new ArrayList<>()).add(recipe);
                }
                else if (ingredient.isTag())
                {
                    tagSlotIndex.computeIfAbsent(ingredient.id(), key -> new ArrayList<>()).add(recipe);
                }
            }
        }

        Map<String, TagRecord> itemTags = new HashMap<>();
        Map<String, TagRecord> blockTags = new HashMap<>();
        Map<String, List<String>> tagsByMember = new HashMap<>();
        for (TagRecord tag : tags)
        {
            if (TagRecord.REGISTRY_BLOCK.equals(tag.registry()))
            {
                blockTags.put(tag.id(), tag);
                continue;
            }
            itemTags.put(tag.id(), tag);
            for (String member : tag.members())
            {
                tagsByMember.computeIfAbsent(member, key -> new ArrayList<>()).add(tag.id());
            }
        }

        Map<String, AdvancementNode> nodesById = new HashMap<>();
        for (AdvancementNode node : advancements)
        {
            nodesById.put(node.id(), node);
        }

        this.recipesById = Map.copyOf(byId);
        this.byResult = freeze(resultIndex);
        this.byIngredientItem = freeze(itemSlotIndex);
        this.byIngredientTag = freeze(tagSlotIndex);
        this.itemTagsById = Map.copyOf(itemTags);
        this.blockTagsById = Map.copyOf(blockTags);
        this.itemTagsByMember = freeze(tagsByMember);
        this.advancementsById = Map.copyOf(nodesById);
    }

    /** Builds indexes from an already-loaded pack (no I/O). */
    public static KnowledgeIndex fromPack(KnowledgePack pack)
    {
        Objects.requireNonNull(pack, "pack");
        return new KnowledgeIndex(pack.manifest(), pack.recipes(), pack.tags(), pack.advancements());
    }

    /** Reads the four JSON files under {@code dir} and indexes them. */
    public static KnowledgeIndex load(Path dir) throws IOException
    {
        Objects.requireNonNull(dir, "dir");
        return new KnowledgeIndex(
                read(dir, KnowledgeJson.MANIFEST_FILE, KnowledgeManifest.class),
                read(dir, KnowledgeJson.RECIPES_FILE, RECIPE_LIST),
                read(dir, KnowledgeJson.TAGS_FILE, TAG_LIST),
                read(dir, KnowledgeJson.ADVANCEMENTS_FILE, ADVANCEMENT_LIST));
    }

    public KnowledgeManifest manifest()
    {
        return manifest;
    }

    public boolean matchesFingerprint(String fingerprint)
    {
        return fingerprint != null && fingerprint.equals(manifest.modpackFingerprint());
    }

    public Optional<RecipeRecord> recipe(String recipeId)
    {
        return Optional.ofNullable(recipesById.get(recipeId));
    }

    public List<RecipeRecord> recipesByResult(String itemId)
    {
        return lookup(byResult, itemId);
    }

    /**
     * Recipes that take {@code itemId} as a material: either a concrete item slot
     * or an item-tag slot whose members include this item.
     */
    public List<RecipeRecord> recipesByIngredient(String itemId)
    {
        if (itemId == null || itemId.isBlank())
        {
            return List.of();
        }
        LinkedHashSet<RecipeRecord> matched = new LinkedHashSet<>();
        matched.addAll(lookup(byIngredientItem, itemId));
        for (String tagId : lookup(itemTagsByMember, itemId))
        {
            matched.addAll(lookup(byIngredientTag, tagId));
        }
        return List.copyOf(matched);
    }

    public List<RecipeRecord> recipesByIngredientTag(String tagId)
    {
        return lookup(byIngredientTag, tagId);
    }

    /**
     * Item tag first, then block tag, for a bare id such as {@code minecraft:planks}.
     */
    public Optional<TagRecord> tag(String tagId)
    {
        TagRecord item = itemTagsById.get(tagId);
        if (item != null)
        {
            return Optional.of(item);
        }
        return Optional.ofNullable(blockTagsById.get(tagId));
    }

    public List<String> tagsContaining(String itemId)
    {
        return lookup(itemTagsByMember, itemId);
    }

    public Optional<AdvancementNode> advancement(String id)
    {
        return Optional.ofNullable(advancementsById.get(id));
    }

    public RecipeChain recipeChain(String resultItemId)
    {
        return recipeChain(resultItemId, DEFAULT_MAX_DEPTH, DEFAULT_MAX_RECIPES, DEFAULT_MAX_PER_ITEM);
    }

    /**
     * Breadth-first walk from {@code resultItemId} through producing recipes.
     * Tag ingredients are leaves (not expanded). Caps apply to depth, recipes per
     * item, and total recipes collected.
     */
    public RecipeChain recipeChain(String resultItemId, int maxDepth, int maxRecipes, int maxPerItem)
    {
        if (resultItemId == null || resultItemId.isBlank())
        {
            throw new IllegalArgumentException("resultItemId must not be blank");
        }
        if (maxDepth < 0)
        {
            throw new IllegalArgumentException("maxDepth must be >= 0");
        }
        if (maxRecipes < 1)
        {
            throw new IllegalArgumentException("maxRecipes must be >= 1");
        }
        if (maxPerItem < 1)
        {
            throw new IllegalArgumentException("maxPerItem must be >= 1");
        }

        LinkedHashSet<String> collectedIds = new LinkedHashSet<>();
        List<RecipeRecord> collected = new ArrayList<>();
        Set<String> visitedItems = new HashSet<>();
        Queue<ChainNode> queue = new ArrayDeque<>();
        queue.add(new ChainNode(resultItemId, 0));
        visitedItems.add(resultItemId);

        int depthReached = 0;
        boolean truncated = false;

        while (!queue.isEmpty())
        {
            ChainNode node = queue.poll();
            depthReached = Math.max(depthReached, node.depth);
            List<RecipeRecord> producers = recipesByResult(node.itemId);
            int taken = 0;
            for (RecipeRecord recipe : producers)
            {
                if (taken >= maxPerItem)
                {
                    truncated = true;
                    break;
                }
                taken++;
                if (!collectedIds.add(recipe.id()))
                {
                    continue;
                }
                collected.add(recipe);
                if (collected.size() >= maxRecipes)
                {
                    truncated = true;
                    return new RecipeChain(resultItemId, depthReached, true, collected);
                }
                if (node.depth >= maxDepth)
                {
                    continue;
                }
                for (IngredientRef ingredient : recipe.ingredients())
                {
                    if (!ingredient.isItem())
                    {
                        continue;
                    }
                    if (visitedItems.add(ingredient.id()))
                    {
                        queue.add(new ChainNode(ingredient.id(), node.depth + 1));
                    }
                }
            }
        }

        return new RecipeChain(resultItemId, depthReached, truncated, collected);
    }

    /** Deep-immutable copy: the outer map and every value list. */
    private static <T> Map<String, List<T>> freeze(Map<String, List<T>> map)
    {
        Map<String, List<T>> frozen = new HashMap<>(map.size());
        map.forEach((key, values) -> frozen.put(key, List.copyOf(values)));
        return Map.copyOf(frozen);
    }

    private static <T> List<T> lookup(Map<String, List<T>> map, String key)
    {
        if (key == null || key.isBlank())
        {
            return List.of();
        }
        List<T> values = map.get(key);
        return values == null ? List.of() : values;
    }

    /** {@code type} accepts both {@code Class} and {@link TypeToken} element types. */
    private static <T> T read(Path dir, String fileName, Type type) throws IOException
    {
        Path file = dir.resolve(fileName);
        if (!Files.isRegularFile(file))
        {
            throw new IOException("Knowledge pack missing " + fileName + " in " + dir.toAbsolutePath());
        }
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8))
        {
            T value = KnowledgeJson.COMPACT.fromJson(reader, type);
            if (value == null)
            {
                throw new IOException("Knowledge pack file is empty: " + file.toAbsolutePath());
            }
            return value;
        }
    }

    private record ChainNode(String itemId, int depth)
    {
    }
}
