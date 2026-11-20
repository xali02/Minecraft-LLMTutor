package com.mctutor.agent.skill.movement;

import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.observe.TerrainRisk;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.SkillResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.Path;

import java.util.function.Supplier;

/**
 * Shared path following for movement skills: builds vanilla paths, rejects paths through deadly
 * terrain, re-paths when the goal moves or the path ends early, and detects being stuck.
 */
final class NavigationDriver
{
    private static final int STUCK_WINDOW = 60;
    private static final int MAX_STUCK = 3;
    private static final int MAX_NO_PATH = 3;

    private final double speed;
    private int ticks;
    private BlockPos lastGoal;
    private double progressDist = Double.MAX_VALUE;
    private int stuckCount;
    private int noPathCount;
    private int retryAt;
    private int partialAtEnd;

    private final boolean allowOneWayDrops;
    private final com.mctutor.agent.navigation.DoorHelper doors = new com.mctutor.agent.navigation.DoorHelper();

    NavigationDriver(double speed)
    {
        this(speed, true);
    }

    NavigationDriver(double speed, boolean allowOneWayDrops)
    {
        this.speed = speed;
        this.allowOneWayDrops = allowOneWayDrops;
    }

    /**
     * Advances towards {@code goal}. Returns running while moving, or a failure when no safe path
     * exists after retries or the companion is stuck. Never returns success: callers decide arrival.
     */
    SkillResult drive(CompanionEntity companion, BlockPos goal, int accuracy, Supplier<Double> distance)
    {
        ticks++;
        boolean goalMoved = lastGoal == null || lastGoal.distManhattan(goal) > 1;
        if ((goalMoved || companion.getNavigation().isDone()) && ticks >= retryAt)
        {
            Path path = companion.getNavigation().createPath(goal, accuracy);
            if (path == null)
            {
                companion.getNavigation().stop();
                retryAt = ticks + 10;
                // Vanilla refuses to path while airborne; only grounded refusals count as failures.
                if ((companion.onGround() || companion.isInWater()) && ++noPathCount >= MAX_NO_PATH)
                {
                    return SkillResult.failure(FailureReason.NO_PATH, "no path to " + goal.toShortString());
                }
                return SkillResult.running();
            }
            TerrainRisk.Assessment risk = TerrainRisk.assessPath(companion.level(), path);
            if (risk.isDeadly())
            {
                companion.getNavigation().stop();
                return SkillResult.failure(FailureReason.HAZARD, "path rejected: " + risk.why());
            }
            if (!allowOneWayDrops && TerrainRisk.maxStepDown(path) >= 2)
            {
                companion.getNavigation().stop();
                return SkillResult.failure(FailureReason.HAZARD, "path drops " + TerrainRisk.maxStepDown(path)
                        + " blocks at once and could not be climbed back");
            }
            if (!path.canReach() && path.getEndNode() != null
                    && path.getEndNode().asBlockPos().closerToCenterThan(companion.position(), 1.5))
            {
                // Vanilla returned a partial path that ends where we already stand: the goal is
                // walled off. Give up quickly instead of waiting for the stuck detector.
                companion.getNavigation().stop();
                retryAt = ticks + 10;
                if (++partialAtEnd >= MAX_NO_PATH)
                {
                    return SkillResult.failure(FailureReason.UNREACHABLE, "no complete path to " + goal.toShortString()
                            + "; the best path ends at " + path.getEndNode().asBlockPos().toShortString());
                }
                return SkillResult.running();
            }
            noPathCount = 0;
            lastGoal = goal;
            companion.getNavigation().moveTo(path, speed);
        }
        doors.tick(companion, companion.getNavigation().getPath());
        if (ticks % STUCK_WINDOW == 0)
        {
            double now = distance.get();
            if (now > progressDist - 0.5)
            {
                stuckCount++;
                companion.getJumpControl().jump();
                companion.getNavigation().recomputePath();
                if (stuckCount >= MAX_STUCK)
                {
                    companion.getNavigation().stop();
                    return SkillResult.failure(FailureReason.UNREACHABLE,
                            "stuck " + String.format("%.1f", now) + " blocks from " + goal.toShortString()
                                    + " (at " + companion.blockPosition().toShortString() + ")");
                }
            }
            else
            {
                stuckCount = 0;
            }
            progressDist = now;
        }
        return SkillResult.running();
    }

    void stop(CompanionEntity companion)
    {
        companion.getNavigation().stop();
        doors.release(companion);
    }
}
