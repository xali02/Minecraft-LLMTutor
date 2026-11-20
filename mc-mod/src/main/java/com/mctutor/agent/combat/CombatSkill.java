package com.mctutor.agent.combat;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.observe.TerrainRisk;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mctutor.agent.skill.movement.SimpleMovementSkills;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.Comparator;
import java.util.Optional;

/**
 * Runs a fight using the evaluator's decision, re-evaluated every {@link #REEVALUATE_TICKS}.
 * Executes the low-level behaviours itself (the LLM never drives ticks): SwitchWeapon, Chase /
 * AttackTarget with an attack cooldown, CloseGap with strafing (dodge) against ranged enemies,
 * HitAndRun against explosive enemies, KeepDistance and Retreat to a safe spot away from all
 * threats. Ends with success once no relevant threat remains for a short while; kills are
 * counted only when the target is verifiably dead.
 */
public final class CombatSkill implements Skill
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int REEVALUATE_TICKS = 10;
    private static final int ATTACK_COOLDOWN = 12;
    private static final int CLEAR_TICKS = 40;
    private static final double ESCAPED_DISTANCE = 14.0;

    private CombatEvaluator.Decision decision;
    private LivingEntity target;
    private int ticks;
    private int cooldown;
    private int clearFor;
    private int kills;
    private boolean backingOff;
    private CombatEvaluator.Action lastLogged;
    private final java.util.Set<Integer> struck = new java.util.HashSet<>();
    /** Enemies it stopped chasing because they led it too far from where the fight started. */
    private final java.util.Set<Integer> abandoned = new java.util.HashSet<>();
    /** Outside the aggressive stance, a target further than this from the fight's start is let go. */
    public static final double LEASH = 12.0;
    private Vec3 start;

    public CombatSkill()
    {
        this(java.util.Set.of());
    }

    /** @param ignored enemies to leave alone from the start (recently let go) */
    public CombatSkill(java.util.Set<Integer> ignored)
    {
        abandoned.addAll(ignored);
    }

    /** Enemies this fight let go (ran too far) or was told to ignore. */
    public java.util.Set<Integer> abandoned()
    {
        return java.util.Set.copyOf(abandoned);
    }

    @Override public String name() { return "combat"; }
    @Override public String describe() { return "combat" + (decision == null ? "" : " (" + decision.action() + ")"); }
    @Override public int timeoutTicks() { return 20 * 90; }

    public Optional<CombatEvaluator.Decision> decision()
    {
        return Optional.ofNullable(decision);
    }

    @Override
    public SkillResult start(AgentContext context)
    {
        reevaluate(context);
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        ticks++;
        cooldown--;
        if (target != null && !target.isAlive())
        {
            if (struck.contains(target.getId()))
            {
                kills++;
            }
            target = null;
            backingOff = false;
            reevaluate(context);
        }
        if (ticks % REEVALUATE_TICKS == 0)
        {
            reevaluate(context);
        }
        if (decision.action() == CombatEvaluator.Action.IGNORE)
        {
            context.companion().getNavigation().stop();
            if (++clearFor >= CLEAR_TICKS)
            {
                return SkillResult.success("area clear; killed " + kills + " enemy(s); health "
                        + Math.round(context.companion().getHealth()) + "/" + Math.round(context.companion().getMaxHealth()));
            }
            return SkillResult.running();
        }
        clearFor = 0;
        boolean fleeing = decision.action() == CombatEvaluator.Action.RETREAT
                || decision.action() == CombatEvaluator.Action.KEEP_DISTANCE;
        double nearest = context.observer().nearbyHostiles().stream()
                .mapToDouble(mob -> mob.distanceTo(context.companion())).min().orElse(Double.MAX_VALUE);
        if (fleeing && nearest > ESCAPED_DISTANCE)
        {
            return SkillResult.success("escaped: nearest enemy " + Math.round(Math.min(nearest, 99)) + " blocks away ("
                    + decision.reason() + ")");
        }
        if (ticks >= timeoutTicks() - 1 && fleeing)
        {
            return SkillResult.failure(FailureReason.DANGER, "could not get away: " + decision.reason());
        }
        switch (decision.action())
        {
            case ENGAGE -> fight(context, false);
            case CLOSE_GAP -> fight(context, true);
            case HIT_AND_RUN -> hitAndRun(context);
            case KEEP_DISTANCE, RETREAT -> flee(context);
            default -> { }
        }
        return SkillResult.running();
    }

    private void reevaluate(AgentContext context)
    {
        context.observer().invalidateEntities();
        context.observer().tick();
        if (start == null)
        {
            start = context.companion().position();
        }
        decision = CombatSnapshot.evaluate(context, abandoned);
        target = decision.target().flatMap(t -> Optional.ofNullable(context.level().getEntity(t.entityId())))
                .filter(LivingEntity.class::isInstance).map(LivingEntity.class::cast).orElse(null);
        if (decision.action() != lastLogged)
        {
            lastLogged = decision.action();
            LOGGER.info("Companion {} combat decision: {}", context.companion().getId(), decision);
        }
    }

    private void fight(AgentContext context, boolean strafe)
    {
        if (target == null)
        {
            return;
        }
        CompanionEntity companion = context.companion();
        if (start != null && target.position().distanceTo(start) > LEASH
                && CombatSnapshot.stance(companion) != CombatEvaluator.Stance.AGGRESSIVE)
        {
            // Do not get dragged across the map: let it go and get back to work.
            LOGGER.info("Companion {} stops chasing {}: {} blocks from where the fight began", companion.getId(),
                    target.getType().toShortString(), Math.round(target.position().distanceTo(start)));
            abandoned.add(target.getId());
            target = null;
            companion.getNavigation().stop();
            reevaluate(context);
            return;
        }
        switchToBestWeapon(companion);
        double reach = 2.0 + target.getBbWidth() / 2.0;
        double distance = companion.distanceTo(target);
        companion.getLookControl().setLookAt(target, 30.0F, 30.0F);
        if (distance <= reach)
        {
            companion.getNavigation().stop();
            strike(companion);
            return;
        }
        if (strafe && distance > 5 && ticks % 20 < 10)
        {
            // Dodge: approach on an offset line so arrows aimed at the straight path miss.
            Vec3 toTarget = target.position().subtract(companion.position()).normalize();
            Vec3 side = new Vec3(-toTarget.z, 0, toTarget.x).scale((ticks / 20) % 2 == 0 ? 2.5 : -2.5);
            Vec3 aim = target.position().add(side);
            companion.getNavigation().moveTo(aim.x, aim.y, aim.z, 1.25);
            return;
        }
        if (ticks % 5 == 0 || companion.getNavigation().isDone())
        {
            companion.getNavigation().moveTo(target, 1.2);
        }
    }

    private void hitAndRun(AgentContext context)
    {
        if (target == null)
        {
            return;
        }
        CompanionEntity companion = context.companion();
        double safe = decision.target().map(t -> t.profile().safeDistance()).orElse(7.0);
        if (backingOff)
        {
            if (companion.distanceTo(target) >= safe)
            {
                backingOff = false;
            }
            else
            {
                fleeFrom(context, target.position(), safe + 2);
            }
            return;
        }
        int before = struck.size();
        fight(context, false);
        if (struck.size() > before || cooldown == ATTACK_COOLDOWN)
        {
            backingOff = true;
        }
    }

    private void strike(CompanionEntity companion)
    {
        if (cooldown > 0)
        {
            return;
        }
        companion.swing(InteractionHand.MAIN_HAND);
        if (companion.doHurtTarget(target))
        {
            struck.add(target.getId());
        }
        cooldown = ATTACK_COOLDOWN;
    }

    private void flee(AgentContext context)
    {
        Vec3 danger = context.observer().nearbyHostiles().stream().map(Entity::position)
                .reduce(Vec3.ZERO, Vec3::add);
        int n = context.observer().nearbyHostiles().size();
        if (n == 0)
        {
            return;
        }
        double keep = decision.target().map(t -> Math.max(t.profile().safeDistance(), 10.0)).orElse(10.0);
        fleeFrom(context, danger.scale(1.0 / n), keep);
    }

    /** Moves to the safe standing spot that is furthest from {@code danger}, preferring the owner's side. */
    private void fleeFrom(AgentContext context, Vec3 danger, double distance)
    {
        CompanionEntity companion = context.companion();
        if (ticks % 10 != 0 && !companion.getNavigation().isDone())
        {
            return;
        }
        Vec3 away = companion.position().subtract(danger);
        if (away.lengthSqr() < 0.01)
        {
            away = new Vec3(1, 0, 0);
        }
        away = away.normalize();
        Optional<BlockPos> best = Optional.empty();
        double bestScore = -Double.MAX_VALUE;
        for (int angle = -90; angle <= 90; angle += 30)
        {
            double rad = Math.toRadians(angle);
            Vec3 dir = new Vec3(away.x * Math.cos(rad) - away.z * Math.sin(rad), 0, away.x * Math.sin(rad) + away.z * Math.cos(rad));
            BlockPos probe = BlockPos.containing(companion.position().add(dir.scale(distance)));
            Optional<BlockPos> spot = SimpleMovementSkills.findSafeSpot(context, probe, 2)
                    .filter(pos -> TerrainRisk.assessStanding(context.level(), pos).level() == TerrainRisk.Level.SAFE);
            if (spot.isPresent())
            {
                double score = Vec3.atCenterOf(spot.get()).distanceTo(danger) - Math.abs(angle) / 30.0;
                if (score > bestScore)
                {
                    bestScore = score;
                    best = spot;
                }
            }
        }
        best.ifPresent(pos -> companion.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.3));
    }

    /** SwitchWeapon: hold the carried item with the highest attack damage. */
    static void switchToBestWeapon(CompanionEntity companion)
    {
        ItemStack held = companion.mainHand();
        double heldDamage = CombatSnapshot.weaponDamage(held);
        ItemStack best = null;
        double bestDamage = heldDamage;
        for (int i = 0; i < companion.backpack().getContainerSize(); i++)
        {
            ItemStack stack = companion.backpack().getItem(i);
            double damage = CombatSnapshot.weaponDamage(stack);
            if (damage > bestDamage)
            {
                best = stack;
                bestDamage = damage;
            }
        }
        if (best != null)
        {
            InventoryOps.equipStack(companion, best);
        }
    }

    public int kills()
    {
        return kills;
    }

    @Override
    public void stop(AgentContext context)
    {
        context.companion().getNavigation().stop();
    }
}
