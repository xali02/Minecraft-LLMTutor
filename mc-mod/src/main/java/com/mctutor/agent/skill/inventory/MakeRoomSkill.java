package com.mctutor.agent.skill.inventory;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Set;

/**
 * Handles a full backpack by dropping common filler blocks (never the item being gathered, never
 * tools). Succeeds when at least {@code wantFree} slots are free; fails with INVENTORY_FULL if
 * nothing safe to drop is left, so the planner can decide to return or deposit instead.
 */
public final class MakeRoomSkill implements Skill
{
    public static final Set<Item> JUNK = Set.of(Items.COBBLESTONE, Items.DIRT, Items.GRAVEL, Items.NETHERRACK,
            Items.GRANITE, Items.DIORITE, Items.ANDESITE, Items.TUFF, Items.COBBLED_DEEPSLATE, Items.SAND, Items.ROTTEN_FLESH);

    private final int wantFree;
    private final Set<Item> keep;

    public MakeRoomSkill(int wantFree, Set<Item> keep)
    {
        this.wantFree = Math.max(1, wantFree);
        this.keep = keep;
    }

    @Override public String name() { return "make_room"; }
    @Override public String describe() { return "make_room for " + wantFree + " slot(s)"; }
    @Override public int timeoutTicks() { return 20; }

    @Override
    public SkillResult start(AgentContext context)
    {
        return SkillResult.running();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        int dropped = 0;
        var pack = context.companion().backpack();
        for (int i = 0; i < pack.getContainerSize() && context.companion().freeSlots() < wantFree; i++)
        {
            ItemStack stack = pack.getItem(i);
            if (!stack.isEmpty() && JUNK.contains(stack.getItem()) && !keep.contains(stack.getItem()))
            {
                ItemEntity entity = context.companion().spawnAtLocation(pack.removeItemNoUpdate(i));
                if (entity != null)
                {
                    entity.setPickUpDelay(20 * 60);
                }
                dropped += stack.getCount();
            }
        }
        pack.setChanged();
        int free = context.companion().freeSlots();
        if (free >= wantFree)
        {
            return SkillResult.success("dropped " + dropped + " filler item(s); " + free + " slot(s) free");
        }
        return SkillResult.failure(FailureReason.INVENTORY_FULL, "backpack still full after dropping " + dropped
                + " filler item(s); deposit items or return to the owner");
    }
}
