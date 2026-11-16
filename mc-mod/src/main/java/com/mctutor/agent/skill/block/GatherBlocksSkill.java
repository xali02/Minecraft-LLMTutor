package com.mctutor.agent.skill.block;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.inventory.InventoryOps;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Repeats FindBlock + MineBlock until {@code count} blocks have been mined with their drops
 * verified in the inventory. Positions that fail are skipped; after {@link #MAX_FAILURES} failures
 * in a row it stops instead of looping, reporting how many were actually collected.
 */
public final class GatherBlocksSkill implements Skill
{
    public static final int MAX_FAILURES = 3;

    private final BlockMatcher matcher;
    private final int count;
    private final int radius;
    private final Set<BlockPos> skip = new HashSet<>();
    private final Map<Item, Integer> collected = new HashMap<>();
    private MineBlockSkill current;
    private int mined;
    private int failuresInRow;
    private final CollectItemsSkill sweep = new CollectItemsSkill(8, item -> true);
    private boolean swept;

    public GatherBlocksSkill(BlockMatcher matcher, int count, int radius)
    {
        this.matcher = matcher;
        this.count = Math.max(1, count);
        this.radius = Math.max(1, radius);
    }

    @Override public String name() { return "gather_blocks"; }

    @Override
    public String describe()
    {
        return "gather_blocks " + count + "x " + matcher.label() + " within " + radius;
    }

    @Override public int timeoutTicks() { return 20 * 60 * 10; }

    public int mined()
    {
        return mined;
    }

    @Override
    public SkillResult start(AgentContext context)
    {
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (!swept)
        {
            // Pick up drops left by an earlier, interrupted attempt before looking for new blocks.
            swept = sweep.tick(context).isTerminal();
            if (swept)
            {
                sweep.stop(context);
            }
            return SkillResult.running();
        }
        if (current == null)
        {
            if (mined >= count)
            {
                return SkillResult.success("mined " + mined + "x " + matcher.label() + ", collected " + collectedText());
            }
            Optional<BlockPos> next = context.observer().findNearestBlock("gather:" + matcher.label(),
                    state -> matcher.test(state), radius)
                    .filter(pos -> !skip.contains(pos));
            if (next.isEmpty())
            {
                next = context.observer().findBlocks(matcher, radius, 64).stream()
                        .filter(pos -> !skip.contains(pos)).findFirst();
            }
            if (next.isEmpty())
            {
                return SkillResult.failure(FailureReason.NOT_FOUND, "no more " + matcher.label() + " within "
                        + radius + " blocks; mined " + mined + "/" + count + ", collected " + collectedText());
            }
            current = new MineBlockSkill(next.get());
            SkillResult first = current.start(context);
            if (first.isTerminal())
            {
                return onMineDone(context, first);
            }
            return SkillResult.running();
        }
        SkillResult step = current.tick(context);
        return step.isTerminal() ? onMineDone(context, step) : SkillResult.running();
    }

    private SkillResult onMineDone(AgentContext context, SkillResult result)
    {
        MineBlockSkill done = current;
        current = null;
        done.collected(context.companion()).forEach((item, n) -> collected.merge(item, n, Integer::sum));
        done.stop(context);
        if (result.succeeded())
        {
            mined++;
            failuresInRow = 0;
            return SkillResult.running();
        }
        if (done.broken())
        {
            mined++; // the block is gone even though its drops were not all collected
        }
        BlockPos failedAt = done.pos();
        if (failedAt != null)
        {
            skip.add(failedAt);
        }
        if (result.reason() == FailureReason.WRONG_TOOL || result.reason() == FailureReason.INVENTORY_FULL
                || ++failuresInRow >= MAX_FAILURES)
        {
            return SkillResult.failure(result.reason(), result.message() + "; mined " + mined + "/" + count
                    + ", collected " + collectedText());
        }
        return SkillResult.running();
    }


    private String collectedText()
    {
        if (collected.isEmpty())
        {
            return "nothing";
        }
        StringBuilder out = new StringBuilder();
        collected.forEach((item, n) -> out.append(n).append("x ").append(InventoryOps.itemId(item)).append(", "));
        out.setLength(out.length() - 2);
        return out.toString();
    }

    @Override
    public void stop(AgentContext context)
    {
        sweep.stop(context);
        if (current != null)
        {
            if (current.broken())
            {
                mined++;
            }
            current.stop(context);
            current = null;
        }
    }
}
