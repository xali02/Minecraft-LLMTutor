package com.mctutor.agent.skill.movement;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.observe.TerrainRisk;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;

import java.util.Comparator;
import java.util.Optional;

/** Small movement skills: stop, jump, swim to the surface, and step away from a hazard. */
public final class SimpleMovementSkills
{
    private SimpleMovementSkills()
    {
    }

    public static Skill stop()
    {
        return new Skill()
        {
            @Override public String name() { return "stop"; }
            @Override public String describe() { return "stop"; }
            @Override public int timeoutTicks() { return 5; }

            @Override
            public SkillResult start(AgentContext context)
            {
                context.companion().getNavigation().stop();
                return SkillResult.running();
            }

            @Override
            public SkillResult tick(AgentContext context)
            {
                return context.companion().getNavigation().isDone()
                        ? SkillResult.success("navigation stopped")
                        : SkillResult.failure(FailureReason.VERIFICATION_FAILED, "navigation still active");
            }
        };
    }

    public static Skill jump()
    {
        return new Skill()
        {
            private boolean leftGround;

            @Override public String name() { return "jump"; }
            @Override public String describe() { return "jump"; }
            @Override public int timeoutTicks() { return 40; }

            @Override
            public SkillResult start(AgentContext context)
            {
                if (!context.companion().onGround() && !context.companion().isInWater())
                {
                    return SkillResult.failure(FailureReason.INVALID_TARGET, "not on the ground");
                }
                return SkillResult.running();
            }

            @Override
            public SkillResult tick(AgentContext context)
            {
                if (!leftGround)
                {
                    context.companion().getJumpControl().jump();
                    leftGround = !context.companion().onGround();
                    return SkillResult.running();
                }
                return context.companion().onGround() ? SkillResult.success("jumped and landed") : SkillResult.running();
            }
        };
    }

    /** Swim: rise until the companion's head is out of water. */
    public static Skill swimToSurface()
    {
        return new Skill()
        {
            @Override public String name() { return "swim_up"; }
            @Override public String describe() { return "swim_up"; }
            @Override public int timeoutTicks() { return 200; }

            @Override
            public SkillResult start(AgentContext context)
            {
                return SkillResult.running();
            }

            @Override
            public SkillResult tick(AgentContext context)
            {
                if (!context.companion().isEyeInFluid(FluidTags.WATER))
                {
                    return SkillResult.success("head above water");
                }
                context.companion().getJumpControl().jump();
                return SkillResult.running();
            }
        };
    }

    /** AvoidHazard: walk to the nearest safe standing spot within 8 blocks if the current one is not. */
    public static Skill avoidHazard()
    {
        return new Skill()
        {
            private MoveToSkill move;

            @Override public String name() { return "avoid_hazard"; }
            @Override public String describe() { return "avoid_hazard"; }
            @Override public int timeoutTicks() { return 400; }

            @Override
            public SkillResult start(AgentContext context)
            {
                BlockPos here = context.companion().blockPosition();
                TerrainRisk.Assessment risk = TerrainRisk.assessStanding(context.level(), here);
                if (risk.level() == TerrainRisk.Level.SAFE)
                {
                    return SkillResult.success("current position is safe");
                }
                context.observer().rememberHazard(here);
                Optional<BlockPos> safe = findSafeSpot(context, here, 8);
                if (safe.isEmpty())
                {
                    return SkillResult.failure(FailureReason.HAZARD, "no safe spot within 8 blocks; " + risk.why());
                }
                move = new MoveToSkill(safe.get(), 0.8, true);
                return move.start(context);
            }

            @Override
            public SkillResult tick(AgentContext context)
            {
                return move.tick(context);
            }

            @Override
            public void stop(AgentContext context)
            {
                if (move != null)
                {
                    move.stop(context);
                }
            }
        };
    }

    public static Optional<BlockPos> findSafeSpot(AgentContext context, BlockPos around, int radius)
    {
        return BlockPos.betweenClosedStream(around.offset(-radius, -2, -radius), around.offset(radius, 2, radius))
                .map(BlockPos::immutable)
                .filter(pos -> TerrainRisk.dropBelow(context.level(), pos) == 0)
                .filter(pos -> context.level().getBlockState(pos).getCollisionShape(context.level(), pos).isEmpty()
                        && context.level().getBlockState(pos.above()).getCollisionShape(context.level(), pos.above()).isEmpty())
                .filter(pos -> TerrainRisk.assessStanding(context.level(), pos).level() == TerrainRisk.Level.SAFE)
                .min(Comparator.comparingDouble(pos -> pos.distSqr(around)));
    }
}
