package com.mctutor.agent.skill.block;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.movement.MoveToSkill;
import net.minecraft.world.entity.item.ItemEntity;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * CollectItem: walks over dropped items within {@code radius} until none that the companion can
 * carry remain. Succeeds with the number of item entities actually picked up.
 */
public final class CollectItemsSkill implements Skill
{
    private final double radius;
    private final Predicate<ItemEntity> filter;
    private ItemEntity target;
    private MoveToSkill move;
    private int retargetAt;
    private int ticks;
    private int pickedUp;
    private int unreachable;
    private final int budgetTicks;

    public CollectItemsSkill(double radius, Predicate<ItemEntity> filter)
    {
        this(radius, filter, 20 * 45);
    }

    /** @param budgetTicks after this long it stops and reports what it picked up (a success: collecting is best effort) */
    public CollectItemsSkill(double radius, Predicate<ItemEntity> filter, int budgetTicks)
    {
        this.budgetTicks = budgetTicks;
        this.radius = radius;
        this.filter = filter;
    }

    @Override public String name() { return "collect_items"; }
    @Override public String describe() { return "collect_items within " + (int) radius; }
    @Override public int timeoutTicks() { return budgetTicks + 20; }

    @Override
    public SkillResult start(AgentContext context)
    {
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        ticks++;
        if (ticks > budgetTicks)
        {
            return SkillResult.success("collected " + pickedUp + " dropped item stack(s) before the time budget ran out");
        }
        if (target != null && !target.isAlive())
        {
            pickedUp++;
            target = null;
        }
        if (target == null || ticks >= retargetAt)
        {
            List<ItemEntity> items = context.level().getEntitiesOfClass(ItemEntity.class,
                    context.companion().getBoundingBox().inflate(radius),
                    item -> item.isAlive() && filter.test(item) && !item.hasPickUpDelay()
                            && context.companion().wantsToPickUp(item.getItem()));
            if (items.isEmpty())
            {
                // Fresh drops cannot be picked up for a few ticks; wait for them rather than leave them behind.
                boolean settling = !context.level().getEntitiesOfClass(ItemEntity.class, context.companion().getBoundingBox().inflate(radius),
                        item -> item.isAlive() && filter.test(item) && item.hasPickUpDelay()
                                && context.companion().wantsToPickUp(item.getItem())).isEmpty();
                if (settling)
                {
                    return SkillResult.running();
                }
                return SkillResult.success("collected " + pickedUp + " dropped item stack(s)");
            }
            ItemEntity nearest = items.stream().min(Comparator.comparingDouble(context.companion()::distanceToSqr)).get();
            if (nearest != target)
            {
                target = nearest;
                if (move != null)
                {
                    move.stop(context);
                }
                // The cell the item lies in: an item on a lower-than-full block (farmland, path) sits inside that block's cell.
                move = new MoveToSkill(net.minecraft.core.BlockPos.containing(target.getX(), target.getY() + 0.25, target.getZ()), 0.7, false).withDetours();
                move.start(context);
            }
            retargetAt = ticks + 20;
        }
        SkillResult moving = move.tick(context);
        if (moving.isTerminal() && !moving.succeeded())
        {
            if (++unreachable >= 3)
            {
                return SkillResult.failure(FailureReason.UNREACHABLE, "could not reach dropped items: " + moving.message());
            }
            target = null;
        }
        return SkillResult.running();
    }

    @Override
    public void stop(AgentContext context)
    {
        if (move != null)
        {
            move.stop(context);
        }
    }
}
