package com.mctutor.agent.skill.movement;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.observe.TerrainRisk;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/**
 * Follows an entity (normally the owner) indefinitely, or approaches it once when
 * {@code untilReached} is set (NavigateToEntity). Re-paths as the target moves. In follow mode,
 * when the target is more than {@link #TELEPORT_DISTANCE} away and on a safe spot, the companion
 * teleports next to it, like vanilla tamed animals.
 */
public final class FollowEntitySkill implements Skill
{
    public static final double TELEPORT_DISTANCE = 24.0;
    private static final int FOLLOW_TIMEOUT = 20 * 60 * 60;

    private final Entity target;
    private final double stopDistance;
    private final boolean untilReached;
    private final NavigationDriver driver = new NavigationDriver(1.1);

    public FollowEntitySkill(Entity target, double stopDistance, boolean untilReached)
    {
        this.target = target;
        this.stopDistance = stopDistance;
        this.untilReached = untilReached;
    }

    @Override
    public String name()
    {
        return untilReached ? "navigate_to_entity" : "follow";
    }

    @Override
    public String describe()
    {
        return name() + " " + target.getName().getString();
    }

    @Override
    public int timeoutTicks()
    {
        return untilReached ? 20 * 60 : FOLLOW_TIMEOUT;
    }

    @Override
    public SkillResult start(AgentContext context)
    {
        if (!target.isAlive() || target.level() != context.level())
        {
            return SkillResult.failure(FailureReason.INVALID_TARGET, "target is gone or in another dimension");
        }
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (!target.isAlive() || target.level() != context.level())
        {
            return SkillResult.failure(FailureReason.INVALID_TARGET, "target is gone or in another dimension");
        }
        double distance = context.companion().distanceTo(target);
        if (distance <= stopDistance)
        {
            context.companion().getNavigation().stop();
            context.companion().getLookControl().setLookAt(target);
            return untilReached ? SkillResult.success("reached " + target.getName().getString()) : SkillResult.running();
        }
        if (!untilReached && distance > TELEPORT_DISTANCE && tryTeleportNear(context))
        {
            return SkillResult.running();
        }
        SkillResult driving = driver.drive(context.companion(), target.blockPosition(), (int) stopDistance,
                () -> (double) context.companion().distanceTo(target));
        if (!untilReached && driving.isTerminal())
        {
            // Following never gives up on a transient failure; it waits for the target to move.
            return SkillResult.running();
        }
        return driving;
    }

    private boolean tryTeleportNear(AgentContext context)
    {
        BlockPos base = target.blockPosition();
        for (int dx = -2; dx <= 2; dx++)
        {
            for (int dz = -2; dz <= 2; dz++)
            {
                if (Math.abs(dx) < 2 && Math.abs(dz) < 2)
                {
                    continue;
                }
                BlockPos spot = base.offset(dx, 0, dz);
                boolean free = context.level().noCollision(context.companion(),
                        context.companion().getBoundingBox().move(
                                spot.getX() + 0.5 - context.companion().getX(),
                                spot.getY() - context.companion().getY(),
                                spot.getZ() + 0.5 - context.companion().getZ()));
                if (free && TerrainRisk.dropBelow(context.level(), spot) == 0
                        && TerrainRisk.assessStanding(context.level(), spot).level() == TerrainRisk.Level.SAFE)
                {
                    context.companion().getNavigation().stop();
                    context.companion().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5,
                            context.companion().getYRot(), context.companion().getXRot());
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public void stop(AgentContext context)
    {
        driver.stop(context.companion());
    }
}
