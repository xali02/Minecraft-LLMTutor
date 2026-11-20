package com.mctutor.agent.skill.movement;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.observe.TerrainRisk;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Walks to within {@code range} blocks of a position. Also serves as NavigateToBlock (range ~2,
 * so the companion ends next to the block). Refuses targets whose standing spot is deadly.
 */
public final class MoveToSkill implements Skill
{
    private final BlockPos target;
    private final double range;
    private final boolean checkTargetRisk;
    private final NavigationDriver driver;
    private int timeout;
    private boolean detours;
    private boolean detourTried;
    private com.mctutor.agent.navigation.RouteSkill detour;

    public MoveToSkill(BlockPos target, double range, boolean checkTargetRisk)
    {
        this(target, range, checkTargetRisk, true);
    }

    /** @param allowOneWayDrops false to refuse paths with a drop that cannot be walked back up */
    public MoveToSkill(BlockPos target, double range, boolean checkTargetRisk, boolean allowOneWayDrops)
    {
        this.driver = new NavigationDriver(1.0, allowOneWayDrops);
        this.target = target.immutable();
        this.range = Math.max(0.5, range);
        this.checkTargetRisk = checkTargetRisk;
    }

    public static MoveToSkill toPosition(BlockPos target)
    {
        return new MoveToSkill(target, 1.5, true).withDetours();
    }

    /** NavigateToBlock: approach a block (which is usually solid, so its own cell is not checked). */
    public static MoveToSkill toBlock(BlockPos block)
    {
        return new MoveToSkill(block, 2.5, false).withDetours();
    }

    @Override
    public String name()
    {
        return "move_to";
    }

    @Override
    public String describe()
    {
        return "move_to " + target.toShortString() + " (within " + range + ")";
    }

    @Override
    public int timeoutTicks()
    {
        return timeout;
    }

    @Override
    public SkillResult start(AgentContext context)
    {
        double distance = Math.sqrt(context.companion().distanceToSqr(Vec3.atBottomCenterOf(target)));
        timeout = 100 + (int) (distance * 20);
        if (checkTargetRisk)
        {
            TerrainRisk.Assessment risk = TerrainRisk.assessStanding(context.level(), target);
            if (risk.isDeadly())
            {
                context.observer().rememberHazard(target);
                return SkillResult.failure(FailureReason.HAZARD, "target is unsafe: " + risk.why());
            }
        }
        return arrived(context) ? SkillResult.success("already within " + range + " of " + target.toShortString())
                : SkillResult.running();
    }

    /**
     * When walking fails (no path, walled off, stuck), plan a detour that may open doors, climb,
     * break or place blocks where the zone rules allow. Used by the static factories.
     */
    public MoveToSkill withDetours()
    {
        this.detours = true;
        return this;
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (detour != null)
        {
            SkillResult result = detour.tick(context);
            if (!result.isTerminal())
            {
                return SkillResult.running();
            }
            detour.stop(context);
            detour = null;
            if (!result.succeeded())
            {
                return result;
            }
            return arrived(context) ? SkillResult.success("reached " + context.companion().blockPosition().toShortString()
                    + " by " + result.message()) : SkillResult.running();
        }
        if (arrived(context))
        {
            return SkillResult.success("reached " + context.companion().blockPosition().toShortString());
        }
        SkillResult driving = driver.drive(context.companion(), target, (int) Math.floor(range),
                () -> Math.sqrt(context.companion().distanceToSqr(Vec3.atBottomCenterOf(target))));
        if (detours && !detourTried && driving.isTerminal()
                && (driving.reason() == FailureReason.NO_PATH || driving.reason() == FailureReason.UNREACHABLE))
        {
            detourTried = true;
            driver.stop(context.companion());
            detour = new com.mctutor.agent.navigation.RouteSkill(target, range);
            timeout += detour.timeoutTicks();
            SkillResult first = detour.start(context);
            if (first.isTerminal())
            {
                detour.stop(context);
                detour = null;
                return first.succeeded() ? SkillResult.running()
                        : SkillResult.failure(first.reason(), driving.message() + "; " + first.message());
            }
            return SkillResult.running();
        }
        return driving;
    }

    private boolean arrived(AgentContext context)
    {
        return context.companion().distanceToSqr(Vec3.atBottomCenterOf(target)) <= range * range;
    }

    @Override
    public void stop(AgentContext context)
    {
        if (detour != null)
        {
            detour.stop(context);
        }
        driver.stop(context.companion());
    }
}
