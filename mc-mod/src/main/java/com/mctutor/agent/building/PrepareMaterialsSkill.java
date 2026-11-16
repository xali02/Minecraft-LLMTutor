package com.mctutor.agent.building;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.crafting.CraftItemSkill;
import com.mctutor.agent.crafting.CraftingPlanner;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.skill.block.GatherBlocksSkill;
import com.mctutor.agent.skill.inventory.InventoryOps;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;

import java.util.Map;
import java.util.Optional;

/**
 * Gets every material a blueprint needs into the backpack: crafts what can be crafted from what
 * is carried, and gathers the raw blocks the crafting plan says are missing (for example oak
 * logs for planks and a door). Re-plans from the real inventory after every sub-step, and gives
 * up after {@link #MAX_ROUNDS} rounds instead of looping.
 */
public final class PrepareMaterialsSkill implements Skill
{
    private static final int MAX_ROUNDS = 8;

    private final Map<Item, Integer> needs;
    private Skill sub;
    private int rounds;

    public PrepareMaterialsSkill(Map<Item, Integer> needs)
    {
        this.needs = Map.copyOf(needs);
    }

    @Override public String name() { return "prepare_materials"; }
    @Override public String describe() { return "prepare_materials " + needs.size() + " kind(s)"; }
    @Override public int timeoutTicks() { return 20 * 60 * 10; }

    @Override
    public SkillResult start(AgentContext context)
    {
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (sub != null)
        {
            SkillResult result = sub.tick(context);
            if (!result.isTerminal())
            {
                return SkillResult.running();
            }
            sub.stop(context);
            sub = null;
            if (!result.succeeded())
            {
                return SkillResult.failure(result.reason(), "while preparing materials: " + result.message());
            }
            return SkillResult.running();
        }
        Optional<Map.Entry<Item, Integer>> shortfall = needs.entrySet().stream()
                .filter(e -> context.companion().countItem(e.getKey()) < e.getValue()).findFirst();
        if (shortfall.isEmpty())
        {
            return SkillResult.success("all materials ready: " + text(context));
        }
        if (++rounds > MAX_ROUNDS)
        {
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "still short after " + MAX_ROUNDS + " rounds: " + text(context));
        }
        Item item = shortfall.get().getKey();
        int missing = shortfall.get().getValue() - context.companion().countItem(item);
        CraftingPlanner planner = new CraftingPlanner(context.level().getRecipeManager(), context.level().registryAccess());
        CraftingPlanner.Plan plan = planner.plan(item, missing, InventoryOps.summary(context.companion()));
        if (plan.feasible() && !plan.ops().isEmpty())
        {
            // Also make room for a crafting table if the chain needs one (CraftItemSkill handles it).
            return begin(context, new CraftItemSkill(item, missing));
        }
        Map<Item, Integer> raw = plan.ops().isEmpty() && plan.missing().isEmpty() ? Map.of(item, missing) : plan.missing();
        for (Map.Entry<Item, Integer> need : raw.entrySet())
        {
            if (need.getKey() instanceof BlockItem blockItem)
            {
                // Gather a little extra so a crafting table fits in the same chain.
                return begin(context, new GatherBlocksSkill(BlockMatcher.of(blockItem.getBlock()), need.getValue() + 1, 24, 48));
            }
        }
        return SkillResult.failure(FailureReason.MISSING_MATERIALS, "cannot obtain " + InventoryOps.itemId(item)
                + ": missing " + raw.keySet().stream().map(InventoryOps::itemId).toList());
    }

    private SkillResult begin(AgentContext context, Skill skill)
    {
        sub = skill;
        SkillResult first = skill.start(context);
        if (first.isTerminal())
        {
            skill.stop(context);
            sub = null;
            return first.succeeded() ? SkillResult.running()
                    : SkillResult.failure(first.reason(), "while preparing materials: " + first.message());
        }
        return SkillResult.running();
    }

    private String text(AgentContext context)
    {
        StringBuilder out = new StringBuilder();
        needs.forEach((item, n) -> out.append(Math.min(n, context.companion().countItem(item))).append('/').append(n)
                .append(' ').append(InventoryOps.itemId(item)).append(", "));
        out.setLength(Math.max(0, out.length() - 2));
        return out.toString();
    }

    @Override
    public void stop(AgentContext context)
    {
        if (sub != null)
        {
            sub.stop(context);
        }
    }
}
