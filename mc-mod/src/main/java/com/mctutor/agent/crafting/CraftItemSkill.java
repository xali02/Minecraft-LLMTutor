package com.mctutor.agent.crafting;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.PlaceBlockSkill;
import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mctutor.agent.skill.movement.MoveToSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * CraftItem / UseCraftingTable / VerifyCraftResult. Plans the full production chain, makes sure a
 * crafting table is available when a recipe needs a 3x3 grid (using one within reach, placing a
 * carried one, or crafting one first), then performs each craft by consuming the exact ingredients
 * from the backpack. Success is reported only after recounting the output item.
 */
public final class CraftItemSkill implements Skill
{
    private static final int TABLE_SEARCH = 8;

    private final Item item;
    private final int count;
    private List<CraftingPlanner.CraftOp> ops;
    private int index;
    private int crafted;
    private int startCount;
    private BlockPos table;
    private Skill sub;
    private boolean tablePlanned;
    private java.util.Map<Item, Integer> missing = java.util.Map.of();

    /** Raw materials the plan lacked, after a MISSING_MATERIALS failure. */
    public java.util.Map<Item, Integer> missing()
    {
        return missing;
    }

    public CraftItemSkill(Item item, int count)
    {
        this.item = item;
        this.count = Math.max(1, count);
    }

    @Override public String name() { return "craft_item"; }
    @Override public String describe() { return "craft_item " + count + "x " + InventoryOps.itemId(item); }
    @Override public int timeoutTicks() { return 20 * 120; }

    @Override
    public SkillResult start(AgentContext context)
    {
        CompanionEntity companion = context.companion();
        startCount = companion.countItem(item);
        CraftingPlanner planner = new CraftingPlanner(context.level().getRecipeManager(), context.level().registryAccess());
        if (planner.recipesFor(item).isEmpty())
        {
            return SkillResult.failure(FailureReason.UNSUPPORTED, "no crafting recipe makes " + InventoryOps.itemId(item));
        }
        CraftingPlanner.Plan plan = planner.plan(item, count, InventoryOps.summary(companion));
        if (plan.needsTable() && findTable(context).isEmpty() && companion.countItem(Items.CRAFTING_TABLE) == 0)
        {
            // Plan the table first, then the goal with what is left over.
            CraftingPlanner.Plan tablePlan = planner.plan(Items.CRAFTING_TABLE, 1, InventoryOps.summary(companion));
            if (!tablePlan.feasible())
            {
                missing = totalShortfall(planner, InventoryOps.summary(companion), true);
                return SkillResult.failure(FailureReason.MISSING_MATERIALS, "needs a crafting table; missing " + text(tablePlan));
            }
            CraftingPlanner.Plan rest = planner.plan(item, count, tablePlan.after());
            if (!rest.feasible())
            {
                missing = totalShortfall(planner, InventoryOps.summary(companion), true);
                return SkillResult.failure(FailureReason.MISSING_MATERIALS, "missing " + text(rest));
            }
            ops = new ArrayList<>(tablePlan.ops());
            ops.addAll(rest.ops());
            tablePlanned = true;
        }
        else
        {
            if (!plan.feasible())
            {
                missing = totalShortfall(planner, InventoryOps.summary(companion), false);
                return SkillResult.failure(FailureReason.MISSING_MATERIALS, "missing " + text(plan));
            }
            ops = new ArrayList<>(plan.ops());
        }
        return SkillResult.running();
    }

    /**
     * All raw materials still needed (for the table too, when one must be made). The planner only
     * reports the first shortfall it meets, so this adds that shortfall to a pretend inventory and
     * plans again until the plan works.
     */
    private java.util.Map<Item, Integer> totalShortfall(CraftingPlanner planner, java.util.Map<Item, Integer> inventory, boolean withTable)
    {
        java.util.Map<Item, Integer> pretend = new java.util.HashMap<>(inventory);
        java.util.Map<Item, Integer> total = new java.util.LinkedHashMap<>();
        for (int round = 0; round < 8; round++)
        {
            java.util.Map<Item, Integer> shortfall;
            CraftingPlanner.Plan tablePlan = withTable ? planner.plan(Items.CRAFTING_TABLE, 1, pretend) : null;
            if (tablePlan != null && !tablePlan.feasible())
            {
                shortfall = tablePlan.missing();
            }
            else
            {
                CraftingPlanner.Plan rest = planner.plan(item, count, tablePlan != null ? tablePlan.after() : pretend);
                shortfall = rest.feasible() ? java.util.Map.of() : rest.missing();
            }
            if (shortfall.isEmpty())
            {
                break;
            }
            shortfall.forEach((raw, n) ->
            {
                total.merge(raw, n, Integer::sum);
                pretend.merge(raw, n, Integer::sum);
            });
        }
        return total;
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        if (sub != null)
        {
            SkillResult result = sub.tick(context);
            if (!result.isTerminal())
            {
                return SkillResult.running();
            }
            sub.stop(context);
            Skill done = sub;
            sub = null;
            if (!result.succeeded())
            {
                return SkillResult.failure(result.reason(), "crafting setup failed: " + result.message());
            }
            if (done instanceof PlaceBlockSkill place)
            {
                table = place.pos();
            }
            return SkillResult.running();
        }
        if (index >= ops.size())
        {
            int gained = context.companion().countItem(item) - startCount;
            return gained >= count
                    ? SkillResult.success("crafted " + gained + "x " + InventoryOps.itemId(item) + " in " + ops.size() + " step(s)"
                            + (tablePlanned ? " (made and placed a crafting table)" : ""))
                    : SkillResult.failure(FailureReason.VERIFICATION_FAILED, "expected +" + count + " " + InventoryOps.itemId(item)
                            + ", inventory shows +" + gained);
        }
        CraftingPlanner.CraftOp op = ops.get(index);
        if (op.needsTable())
        {
            Optional<BlockPos> near = Optional.ofNullable(table).filter(pos -> context.level().getBlockState(pos).is(Blocks.CRAFTING_TABLE))
                    .or(() -> findTable(context));
            if (near.isEmpty())
            {
                return placeTable(context);
            }
            table = near.get();
            if (context.companion().getEyePosition().distanceToSqr(Vec3.atCenterOf(table)) > 4.5 * 4.5)
            {
                sub = MoveToSkill.toBlock(table);
                SkillResult first = sub.start(context);
                if (first.isTerminal())
                {
                    sub = null;
                    if (!first.succeeded())
                    {
                        return first;
                    }
                }
                return SkillResult.running();
            }
        }
        return craftOnce(context, op);
    }

    private SkillResult craftOnce(AgentContext context, CraftingPlanner.CraftOp op)
    {
        CompanionEntity companion = context.companion();
        net.minecraft.world.SimpleContainer pack = companion.backpack();
        int outputBefore = companion.countItem(op.output());
        List<ItemStack> consumed = new ArrayList<>();
        for (Ingredient ingredient : op.recipe().getIngredients())
        {
            if (ingredient.isEmpty())
            {
                continue;
            }
            ItemStack used = takeMatching(pack, ingredient);
            if (used.isEmpty())
            {
                consumed.forEach(stack -> pack.addItem(stack));
                return SkillResult.failure(FailureReason.MISSING_MATERIALS, "ingredient for "
                        + InventoryOps.itemId(op.output()) + " is no longer in the backpack");
            }
            consumed.add(used);
        }
        ItemStack result = op.recipe().getResultItem(context.level().registryAccess()).copy();
        for (ItemStack used : consumed)
        {
            ItemStack remainder = used.getCraftingRemainingItem();
            if (!remainder.isEmpty())
            {
                companion.spawnAtLocation(pack.addItem(remainder));
            }
        }
        ItemStack overflow = pack.addItem(result);
        if (!overflow.isEmpty())
        {
            companion.spawnAtLocation(overflow);
        }
        if (companion.countItem(op.output()) - outputBefore < result.getCount() - overflow.getCount())
        {
            return SkillResult.failure(FailureReason.VERIFICATION_FAILED, "craft of " + InventoryOps.itemId(op.output()) + " not in inventory");
        }
        companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        crafted++;
        if (crafted >= op.times())
        {
            crafted = 0;
            index++;
        }
        return SkillResult.running();
    }

    private static ItemStack takeMatching(Container pack, Ingredient ingredient)
    {
        for (int i = 0; i < pack.getContainerSize(); i++)
        {
            ItemStack stack = pack.getItem(i);
            if (!stack.isEmpty() && ingredient.test(stack))
            {
                ItemStack one = stack.split(1);
                pack.setChanged();
                return one;
            }
        }
        return ItemStack.EMPTY;
    }

    private SkillResult placeTable(AgentContext context)
    {
        if (context.companion().countItem(Items.CRAFTING_TABLE) == 0)
        {
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "needs a crafting table and has none");
        }
        BlockPos base = context.companion().blockPosition();
        for (Direction side : Direction.Plane.HORIZONTAL)
        {
            BlockPos spot = base.relative(side, 2);
            if (context.level().getBlockState(spot).canBeReplaced()
                    && !context.level().getBlockState(spot.below()).getCollisionShape(context.level(), spot.below()).isEmpty())
            {
                sub = new PlaceBlockSkill(spot, Blocks.CRAFTING_TABLE.defaultBlockState(), true);
                SkillResult first = sub.start(context);
                if (first.isTerminal())
                {
                    sub = null;
                    if (!first.succeeded())
                    {
                        continue;
                    }
                    table = spot;
                }
                return SkillResult.running();
            }
        }
        return SkillResult.failure(FailureReason.INVALID_TARGET, "no free floor nearby to place a crafting table");
    }

    private static Optional<BlockPos> findTable(AgentContext context)
    {
        return context.observer().findNearestBlock("crafting_table", state -> state.is(Blocks.CRAFTING_TABLE), TABLE_SEARCH);
    }

    private static String text(CraftingPlanner.Plan plan)
    {
        StringBuilder out = new StringBuilder();
        plan.missing().forEach((missing, n) -> out.append(n).append("x ").append(InventoryOps.itemId(missing)).append(", "));
        if (out.length() >= 2)
        {
            out.setLength(out.length() - 2);
        }
        return out.toString();
    }
}
