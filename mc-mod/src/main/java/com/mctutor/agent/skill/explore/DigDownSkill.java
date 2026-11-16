package com.mctutor.agent.skill.explore;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.observe.TerrainRisk;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.MineBlockSkill;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Goes underground by digging a walkable 1-wide staircase (never straight down). Before each
 * step it checks the new cells and their neighbours for lava and water and the floor for a safe
 * drop; it stops with HAZARD rather than open into lava, and stops early with success when the
 * staircase breaks into an open cave.
 */
public final class DigDownSkill implements Skill
{
    private final int targetY;
    private final Direction direction;
    private final Deque<BlockPos> toMine = new ArrayDeque<>();
    private MineBlockSkill mining;
    private static final int STEP_TICKS = 60;
    private BlockPos stepTarget;
    private int stepTicks;
    private BlockPos feet;
    private int steps;

    public DigDownSkill(int targetY, Direction direction)
    {
        this.targetY = targetY;
        this.direction = direction.getAxis().isHorizontal() ? direction : Direction.EAST;
    }

    @Override public String name() { return "dig_down"; }
    @Override public String describe() { return "dig_down to y=" + targetY + " heading " + direction.getName(); }
    @Override public int timeoutTicks() { return 20 * 60 * 6; }

    @Override
    public SkillResult start(AgentContext context)
    {
        feet = context.companion().blockPosition();
        if (feet.getY() <= targetY)
        {
            return SkillResult.success("already at y=" + feet.getY());
        }
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (mining != null)
        {
            SkillResult result = mining.tick(context);
            if (!result.isTerminal())
            {
                return SkillResult.running();
            }
            mining.stop(context);
            mining = null;
            if (!result.succeeded() && result.reason() != FailureReason.VERIFICATION_FAILED)
            {
                return SkillResult.failure(result.reason(), "staircase blocked: " + result.message());
            }
            return SkillResult.running();
        }
        if (!toMine.isEmpty())
        {
            BlockPos pos = toMine.poll();
            if (context.level().getBlockState(pos).getCollisionShape(context.level(), pos).isEmpty())
            {
                return SkillResult.running();
            }
            mining = new MineBlockSkill(pos);
            SkillResult first = mining.start(context);
            if (first.isTerminal())
            {
                mining = null;
                return first.succeeded() ? SkillResult.running()
                        : SkillResult.failure(first.reason(), "staircase blocked: " + first.message());
            }
            return SkillResult.running();
        }
        if (stepTarget != null)
        {
            // A single diagonal step into the freshly cleared stair: steer directly rather than
            // asking the pathfinder, which can refuse a 1-wide cell right after it is opened.
            Vec3 centre = Vec3.atBottomCenterOf(stepTarget);
            Vec3 here = context.companion().position();
            boolean arrived = Math.abs(here.x - centre.x) < 0.35 && Math.abs(here.z - centre.z) < 0.35
                    && here.y <= stepTarget.getY() + 0.2;
            if (!arrived)
            {
                if (!context.level().getFluidState(stepTarget).isEmpty() || !context.level().getFluidState(stepTarget.above()).isEmpty())
                {
                    return SkillResult.failure(FailureReason.HAZARD, "fluid flowed into the staircase at " + stepTarget.toShortString()
                            + "; stopped at y=" + feet.getY());
                }
                if (++stepTicks > STEP_TICKS)
                {
                    return SkillResult.failure(FailureReason.UNREACHABLE, "could not step down to " + stepTarget.toShortString()
                            + " from " + String.format("%.2f, %.2f, %.2f", here.x, here.y, here.z) + "; cells "
                            + context.level().getBlockState(stepTarget).getBlock() + "/" + context.level().getBlockState(stepTarget.above()).getBlock()
                            + "/" + context.level().getBlockState(stepTarget.above(2)).getBlock());
                }
                context.companion().getMoveControl().setWantedPosition(centre.x, centre.y, centre.z, 1.0);
                return SkillResult.running();
            }
            stepTarget = null;
            feet = context.companion().blockPosition();
            steps++;
            if (feet.getY() <= targetY)
            {
                return SkillResult.success("reached y=" + feet.getY() + " after " + steps + " stair step(s)");
            }
            if (TerrainRisk.dropBelow(context.level(), feet.relative(direction).below()) > 0
                    && context.level().getBlockState(feet.relative(direction)).isAir()
                    && context.level().getBlockState(feet.relative(direction).below()).isAir())
            {
                return SkillResult.success("broke into an open cave at y=" + feet.getY());
            }
        }
        return planNextStep(context);
    }

    private SkillResult planNextStep(AgentContext context)
    {
        BlockPos nextFeet = feet.relative(direction).below();
        BlockPos[] cells = {nextFeet.above(2), nextFeet.above(), nextFeet};
        for (BlockPos cell : cells)
        {
            for (Direction side : Direction.values())
            {
                BlockPos neighbour = cell.relative(side);
                if (context.level().getFluidState(neighbour).is(FluidTags.LAVA)
                        || context.level().getFluidState(cell).is(FluidTags.LAVA))
                {
                    context.observer().rememberHazard(neighbour);
                    return SkillResult.failure(FailureReason.HAZARD, "lava next to the staircase at " + neighbour.toShortString()
                            + "; stopped at y=" + feet.getY());
                }
                if (context.level().getFluidState(neighbour).is(FluidTags.WATER))
                {
                    return SkillResult.failure(FailureReason.HAZARD, "water would flood the staircase at " + neighbour.toShortString());
                }
            }
        }
        TerrainRisk.Assessment floor = TerrainRisk.assessStanding(context.level(), nextFeet);
        if (floor.isDeadly() || TerrainRisk.dropBelow(context.level(), nextFeet) > TerrainRisk.MAX_SAFE_DROP)
        {
            return SkillResult.failure(FailureReason.HAZARD, "unsafe floor below the next stair: " + floor.why());
        }
        for (BlockPos cell : cells)
        {
            toMine.add(cell);
        }
        stepTarget = nextFeet;
        stepTicks = 0;
        return SkillResult.running();
    }

    @Override
    public void stop(AgentContext context)
    {
        if (mining != null)
        {
            mining.stop(context);
        }
    }
}
