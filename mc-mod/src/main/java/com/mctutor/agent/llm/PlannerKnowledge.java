package com.mctutor.agent.llm;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.block.MiningRules;
import com.mctutor.agent.skill.inventory.InventoryOps;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Static and operational knowledge for the planning prompt, looked up for the ids the goal
 * mentions: whether the companion's tools can harvest a named block, and crafting recipes for a
 * named item. Recipes come from the server's live RecipeManager, so modded recipes are included.
 * Dynamic state is not taken from here; it comes from the WorldObserver.
 */
public final class PlannerKnowledge
{
    private static final int MAX_FACTS = 12;
    private static final int RETRIEVED = 6;
    private static final int GUIDES = 2;
    private static final int GUIDE_CHARS = 500;

    private PlannerKnowledge()
    {
    }

    public static String forGoal(String goal, AgentContext context)
    {
        Set<String> facts = new LinkedHashSet<>();
        for (ResourceLocation id : mentionedIds(goal))
        {
            Block block = ForgeRegistries.BLOCKS.getValue(id);
            if (block != null && ForgeRegistries.BLOCKS.containsKey(id))
            {
                BlockState state = block.defaultBlockState();
                ItemStack tool = MiningRules.bestTool(context.companion(), state).orElse(ItemStack.EMPTY);
                facts.add(id + ": " + (state.requiresCorrectToolForDrops() ? "needs the correct tool to drop items" : "drops by hand")
                        + "; companion " + (MiningRules.canHarvest(state, tool) ? "CAN" : "CANNOT") + " harvest it with what it carries");
            }
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item != null && ForgeRegistries.ITEMS.containsKey(id))
            {
                recipeFact(context, item).ifPresent(facts::add);
            }
            if (facts.size() >= MAX_FACTS)
            {
                break;
            }
        }
        // Index documents for the ids the goal names come first, so a large modpack's near matches
        // cannot crowd out how to make the very item asked for.
        int named = 0;
        for (ResourceLocation id : mentionedIds(goal))
        {
            for (var doc : com.mctutor.agent.knowledge.ModKnowledgeBase.byId(context.level(), id.toString()))
            {
                if (named++ < RETRIEVED)
                {
                    facts.add("[kb] " + doc.text());
                }
            }
        }
        // Retrieved knowledge covers modded content and names the exact-id lookup cannot resolve.
        for (var hit : com.mctutor.agent.knowledge.ModKnowledgeBase.search(context.level(), goal, RETRIEVED))
        {
            facts.add("[kb] " + hit.doc().text());
        }
        // How installed mods work (machines, progression), from the mod guides.
        for (var section : com.mctutor.agent.knowledge.guide.ModGuides.search(goal, GUIDES))
        {
            facts.add(section.render(GUIDE_CHARS));
        }
        // Places the companion remembers (home, built structures) so goals like "go home" resolve.
        com.mctutor.agent.memory.MemoryStore.of(context.companion()).places().forEach((name, place) ->
                facts.add("known place " + name + ": " + place.x() + " " + place.y() + " " + place.z()
                        + (place.note() == null || place.note().isBlank() ? "" : " (" + place.note() + ")")));
        return String.join("\n", facts);
    }

    static java.util.Optional<String> recipeFact(AgentContext context, Item item)
    {
        RegistryAccess access = context.level().registryAccess();
        for (Recipe<?> recipe : context.level().getRecipeManager().getRecipes())
        {
            if (recipe.getType() != RecipeType.CRAFTING || !recipe.getResultItem(access).is(item))
            {
                continue;
            }
            StringBuilder out = new StringBuilder("recipe for ").append(InventoryOps.itemId(item)).append(" (makes ")
                    .append(recipe.getResultItem(access).getCount()).append("): ");
            java.util.Map<String, Integer> counts = new java.util.LinkedHashMap<>();
            for (Ingredient ingredient : recipe.getIngredients())
            {
                ItemStack[] options = ingredient.getItems();
                if (options.length > 0)
                {
                    counts.merge(InventoryOps.itemId(options[0].getItem()) + (options.length > 1 ? " (or similar)" : ""), 1, Integer::sum);
                }
            }
            counts.forEach((name, n) -> out.append(n).append("x ").append(name).append(", "));
            out.setLength(out.length() - 2);
            return java.util.Optional.of(out.toString());
        }
        return java.util.Optional.empty();
    }

    /** Turns "collect 10 oak logs" into candidate ids such as minecraft:oak_log. */
    static Set<ResourceLocation> mentionedIds(String goal)
    {
        Set<ResourceLocation> ids = new LinkedHashSet<>();
        String[] words = goal.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_: ]", " ").trim().split("\\s+");
        for (int i = 0; i < words.length; i++)
        {
            for (int len = 3; len >= 1; len--)
            {
                if (i + len > words.length)
                {
                    continue;
                }
                String joined = String.join("_", java.util.Arrays.copyOfRange(words, i, i + len));
                for (String candidate : new String[]{joined, singular(joined)})
                {
                    ResourceLocation id = ResourceLocation.tryParse(candidate.contains(":") ? candidate : "minecraft:" + candidate);
                    if (id != null && (ForgeRegistries.ITEMS.containsKey(id) || ForgeRegistries.BLOCKS.containsKey(id)))
                    {
                        ids.add(id);
                    }
                }
            }
        }
        return ids;
    }

    private static String singular(String word)
    {
        return word.endsWith("s") && word.length() > 3 ? word.substring(0, word.length() - 1) : word;
    }
}
