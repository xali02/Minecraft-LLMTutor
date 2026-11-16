package com.mctutor.agent.skill.inventory;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.movement.MoveToSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Inventory skills. Each completes in one or a few ticks and verifies the result by recounting.
 */
public final class InventorySkills
{
    private InventorySkills()
    {
    }

    /** Base for skills that act once and verify; subclasses implement {@link #act}. */
    private abstract static class Instant implements Skill
    {
        @Override public int timeoutTicks() { return 20; }

        @Override
        public SkillResult start(AgentContext context)
        {
            return SkillResult.running();
        }

        @Override
        public SkillResult tick(AgentContext context)
        {
            return act(context);
        }

        abstract SkillResult act(AgentContext context);
    }

    public static Skill equip(Item item)
    {
        return new Instant()
        {
            @Override public String name() { return "equip"; }
            @Override public String describe() { return "equip " + InventoryOps.itemId(item); }

            @Override
            SkillResult act(AgentContext context)
            {
                if (!InventoryOps.equip(context.companion(), item))
                {
                    return SkillResult.failure(FailureReason.MISSING_MATERIALS, "no " + InventoryOps.itemId(item) + " in backpack");
                }
                return context.companion().mainHand().is(item) ? SkillResult.success("holding " + InventoryOps.itemId(item))
                        : SkillResult.failure(FailureReason.VERIFICATION_FAILED, "item not in hand after equip");
            }
        };
    }

    public static Skill unequip()
    {
        return new Instant()
        {
            @Override public String name() { return "unequip"; }
            @Override public String describe() { return "unequip"; }

            @Override
            SkillResult act(AgentContext context)
            {
                return InventoryOps.unequip(context.companion()) && context.companion().mainHand().isEmpty()
                        ? SkillResult.success("hand is empty")
                        : SkillResult.failure(FailureReason.INVENTORY_FULL, "no backpack room for the held item");
            }
        };
    }

    /** Drops items on the ground. The pickup delay keeps the companion from grabbing them back. */
    public static Skill drop(Item item, int count)
    {
        return new Instant()
        {
            @Override public String name() { return "drop_item"; }
            @Override public String describe() { return "drop_item " + count + "x " + InventoryOps.itemId(item); }

            @Override
            SkillResult act(AgentContext context)
            {
                int before = context.companion().backpack().countItem(item);
                ItemStack taken = InventoryOps.take(context.companion().backpack(), item, count);
                if (taken.isEmpty())
                {
                    return SkillResult.failure(FailureReason.MISSING_MATERIALS, "no " + InventoryOps.itemId(item) + " to drop");
                }
                ItemEntity entity = context.companion().spawnAtLocation(taken);
                if (entity != null)
                {
                    entity.setPickUpDelay(20 * 30);
                }
                int dropped = before - context.companion().backpack().countItem(item);
                return SkillResult.success("dropped " + dropped + "x " + InventoryOps.itemId(item));
            }
        };
    }

    /**
     * TransferItem: moves items between the backpack and a container block (chest, barrel...).
     * {@code deposit} true puts items in; false takes them out. A null item means "everything".
     */
    public static Skill transfer(BlockPos containerPos, Item item, int count, boolean deposit)
    {
        return new Skill()
        {
            private final MoveToSkill approach = MoveToSkill.toBlock(containerPos);
            private boolean arrived;

            @Override public String name() { return deposit ? "deposit" : "withdraw"; }

            @Override
            public String describe()
            {
                return name() + " " + (item == null ? "all" : count + "x " + InventoryOps.itemId(item))
                        + " at " + containerPos.toShortString();
            }

            @Override public int timeoutTicks() { return 20 * 60; }

            @Override
            public SkillResult start(AgentContext context)
            {
                if (container(context) == null)
                {
                    return SkillResult.failure(FailureReason.INVALID_TARGET, "no container at " + containerPos.toShortString());
                }
                SkillResult first = approach.start(context);
                arrived = first.succeeded();
                return first.isTerminal() && !first.succeeded() ? first : SkillResult.running();
            }

            @Override
            public SkillResult tick(AgentContext context)
            {
                if (!arrived)
                {
                    SkillResult moving = approach.tick(context);
                    if (moving.isTerminal() && !moving.succeeded())
                    {
                        return moving;
                    }
                    arrived = moving.succeeded();
                    return SkillResult.running();
                }
                Container target = container(context);
                if (target == null)
                {
                    return SkillResult.failure(FailureReason.INVALID_TARGET, "container disappeared");
                }
                Container from = deposit ? context.companion().backpack() : target;
                Container to = deposit ? target : context.companion().backpack();
                int moved = 0;
                for (int i = 0; i < from.getContainerSize(); i++)
                {
                    ItemStack stack = from.getItem(i);
                    if (stack.isEmpty() || item != null && !stack.is(item))
                    {
                        continue;
                    }
                    int want = item == null ? stack.getCount() : Math.min(stack.getCount(), count - moved);
                    if (want <= 0)
                    {
                        break;
                    }
                    ItemStack part = stack.copyWithCount(want);
                    ItemStack rest = InventoryOps.insert(to, part);
                    int done = want - rest.getCount();
                    stack.shrink(done);
                    moved += done;
                }
                from.setChanged();
                if (moved == 0)
                {
                    return SkillResult.failure(deposit ? FailureReason.INVENTORY_FULL : FailureReason.MISSING_MATERIALS,
                            "nothing could be moved");
                }
                return SkillResult.success("moved " + moved + " item(s) " + (deposit ? "into" : "out of") + " the container");
            }

            private Container container(AgentContext context)
            {
                BlockEntity be = context.level().getBlockEntity(containerPos);
                return be instanceof Container c ? c : null;
            }

            @Override
            public void stop(AgentContext context)
            {
                approach.stop(context);
            }
        };
    }
}
