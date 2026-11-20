package com.mctutor.agent.skill.block;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.entity.CompanionHands;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mctutor.agent.skill.movement.MoveToSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

/**
 * Walks within reach of a block and right-clicks it through the companion's player hands
 * ({@link CompanionHands}), optionally holding an item first: flip a lever, press a button, put
 * an item into a composter or a modded machine, open a door, ring a bell.
 */
public final class UseBlockSkill implements Skill
{
    private static final double REACH = 4.5;

    private final BlockPos pos;
    private final Item holding;
    private MoveToSkill approach;
    private boolean approachStarted;

    /** @param holding item to hold while clicking, or {@code null} to use whatever is in hand */
    public UseBlockSkill(BlockPos pos, Item holding)
    {
        this.pos = pos.immutable();
        this.holding = holding;
    }

    @Override public String name() { return "use_block"; }
    @Override public String describe() { return "use block at " + pos.toShortString() + (holding == null ? "" : " with " + InventoryOps.itemId(holding)); }
    @Override public int timeoutTicks() { return 20 * 30; }

    @Override
    public SkillResult start(AgentContext context)
    {
        if (context.level().getBlockState(pos).isAir())
        {
            return SkillResult.failure(FailureReason.INVALID_TARGET, "there is no block at " + pos.toShortString());
        }
        if (holding != null && context.companion().countItem(holding) == 0)
        {
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "no " + InventoryOps.itemId(holding) + " to use");
        }
        approach = MoveToSkill.toBlock(pos);
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (context.companion().getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > REACH * REACH)
        {
            if (!approachStarted)
            {
                approachStarted = true;
                SkillResult first = approach.start(context);
                if (first.isTerminal() && !first.succeeded())
                {
                    return first;
                }
            }
            SkillResult moving = approach.tick(context);
            if (moving.isTerminal() && !moving.succeeded())
            {
                return moving;
            }
            if (!moving.isTerminal())
            {
                return SkillResult.running();
            }
            if (context.companion().getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > REACH * REACH)
            {
                return SkillResult.failure(FailureReason.UNREACHABLE, "cannot get within reach of " + pos.toShortString());
            }
        }
        if (approach != null)
        {
            approach.stop(context);
        }
        if (holding != null && !context.companion().mainHand().is(holding) && !InventoryOps.equip(context.companion(), holding))
        {
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "could not hold " + InventoryOps.itemId(holding));
        }
        String before = context.level().getBlockState(pos).toString();
        InteractionResult result = CompanionHands.useBlock(context.companion(), pos, facing(context));
        if (result.consumesAction())
        {
            String after = context.level().getBlockState(pos).toString();
            return SkillResult.success("used " + MineBlockSkill.blockId(context.level().getBlockState(pos))
                    + (before.equals(after) ? "" : " (now " + after.replaceFirst("^Block\\{[^}]*}", "").trim() + ")"));
        }
        return SkillResult.failure(FailureReason.INVALID_TARGET, MineBlockSkill.blockId(context.level().getBlockState(pos))
                + " did not react to being used" + (holding == null ? "" : " with " + InventoryOps.itemId(holding)));
    }

    @Override
    public void stop(AgentContext context)
    {
        if (approach != null)
        {
            approach.stop(context);
        }
    }

    /** The face of the block that points toward the companion. */
    private Direction facing(AgentContext context)
    {
        Vec3 d = context.companion().getEyePosition().subtract(Vec3.atCenterOf(pos));
        return Direction.getNearest(d.x, d.y, d.z);
    }
}
