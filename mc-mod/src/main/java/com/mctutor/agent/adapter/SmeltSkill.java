package com.mctutor.agent.adapter;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.crafting.CraftItemSkill;
import com.mctutor.agent.crafting.CraftingPlanner;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.PlaceBlockSkill;
import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mctutor.agent.skill.movement.MoveToSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Optional;

/**
 * Processes items in a machine described by a {@link MachineSpec} (the vanilla furnace, blast
 * furnace and smoker ship as an adapter; mods add theirs). Finds the recipe for the wanted output
 * in the live recipe list, checks input and fuel, uses a machine nearby or places (and if needed
 * crafts) one, loads it, collects the output as it appears, and succeeds only when the wanted
 * count has arrived in the backpack.
 */
public final class SmeltSkill implements Skill
{
    private static final int SEARCH = 16;
    private static final double REACH = 4.5;

    private enum Phase { PREPARE, APPROACH, LOAD, WAIT }

    private final Item output;
    private final int count;
    private final String kind;
    private Phase phase = Phase.PREPARE;
    private MachineSpec spec;
    private Recipe<?> recipe;
    private int perCraft;
    private int cookTicks;
    private BlockPos machine;
    private Skill sub;
    private int before;
    private int waited;
    private int idleTicks;
    private int approachTries;
    private net.minecraft.world.item.Item missingInput;
    private int missingCount;
    private boolean missingFuel;
    private Item missingMachine;

    /** The machine to craft, after it failed because none was nearby, carried or craftable from the backpack. */
    public java.util.Optional<Item> missingMachine()
    {
        return java.util.Optional.ofNullable(missingMachine);
    }

    /** The input item and how many more are needed, after a MISSING_MATERIALS failure for input. */
    public java.util.Optional<net.minecraft.world.item.ItemStack> missingInput()
    {
        return missingInput == null ? java.util.Optional.empty()
                : java.util.Optional.of(new net.minecraft.world.item.ItemStack(missingInput, Math.max(1, missingCount)));
    }

    public boolean missingFuel()
    {
        return missingFuel;
    }

    public net.minecraft.world.item.Item output()
    {
        return output;
    }

    public SmeltSkill(Item output, int count, String kind)
    {
        this.output = output;
        this.count = count;
        this.kind = kind;
    }

    @Override public String name() { return "smelt_item"; }
    @Override public String describe() { return "smelt_item " + count + "x " + InventoryOps.itemId(output) + " (" + kind + ")"; }
    @Override public int timeoutTicks() { return 20 * 60 * 6; }

    @Override
    public SkillResult start(AgentContext context)
    {
        List<MachineSpec> specs = AdapterRegistry.machines(kind);
        if (specs.isEmpty())
        {
            return SkillResult.failure(FailureReason.NOT_FOUND, "no adapter describes a '" + kind + "' machine");
        }
        for (MachineSpec candidate : specs)
        {
            for (Recipe<?> found : recipesFor(context, candidate.recipeType()))
            {
                // Prefer a recipe whose input is actually carried; otherwise report the first one.
                boolean carried = countMatching(context.companion().backpack(), found.getIngredients().get(0)) > 0;
                if (recipe == null || carried && countMatching(context.companion().backpack(), recipe.getIngredients().get(0)) == 0)
                {
                    spec = candidate;
                    recipe = found;
                }
            }
        }
        if (recipe == null)
        {
            return SkillResult.failure(FailureReason.NOT_FOUND, "no " + kind + " recipe makes " + InventoryOps.itemId(output));
        }
        perCraft = Math.max(1, recipe.getResultItem(context.level().registryAccess()).getCount());
        cookTicks = recipe instanceof AbstractCookingRecipe cooking ? cooking.getCookingTime() : 200;
        int batches = batches();
        Ingredient input = recipe.getIngredients().get(0);
        int have = countMatching(context.companion().backpack(), input);
        if (have < batches)
        {
            missingInput = input.getItems().length > 0 ? input.getItems()[0].getItem() : null;
            missingCount = batches - have;
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "needs " + batches + "x "
                    + describe(input) + " to make " + count + "x " + InventoryOps.itemId(output) + ", has " + have);
        }
        if (spec.fuelSlot() >= 0 && fuelNeeded(context).isEmpty())
        {
            missingFuel = true;
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "no fuel (coal, charcoal, planks, logs...) for "
                    + batches + " " + kind + " operation(s)");
        }
        before = context.companion().countItem(output);
        return SkillResult.running();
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
            Skill finished = sub;
            sub = null;
            if (!result.succeeded())
            {
                return SkillResult.failure(result.reason(), "while " + (phase == Phase.APPROACH ? "walking to the machine" : "preparing") + ": " + result.message());
            }
            if (finished instanceof PlaceBlockSkill placed)
            {
                machine = placed.pos();
            }
            return SkillResult.running();
        }
        return switch (phase)
        {
            case PREPARE -> prepare(context);
            case APPROACH -> approach(context);
            case LOAD -> load(context);
            case WAIT -> waitForOutput(context);
        };
    }

    private SkillResult prepare(AgentContext context)
    {
        if (machine == null)
        {
            machine = context.observer().findBlocks(state -> spec.blocks().contains(ForgeRegistries.BLOCKS.getKey(state.getBlock())), SEARCH, 16)
                    .stream().filter(pos -> isIdle(context, pos)).findFirst().orElse(null);
        }
        if (machine == null)
        {
            return placeMachine(context);
        }
        phase = Phase.APPROACH;
        return SkillResult.running();
    }

    private SkillResult placeMachine(AgentContext context)
    {
        Optional<Block> carried = spec.blocks().stream().map(ForgeRegistries.BLOCKS::getValue)
                .filter(b -> b != null && context.companion().countItem(b.asItem()) > 0).findFirst();
        if (carried.isEmpty())
        {
            Block first = ForgeRegistries.BLOCKS.getValue(spec.blocks().iterator().next());
            Item machineItem = first == null ? null : first.asItem();
            if (machineItem instanceof BlockItem)
            {
                CraftingPlanner.Plan plan = new CraftingPlanner(context.level().getRecipeManager(), context.level().registryAccess())
                        .plan(machineItem, 1, InventoryOps.summary(context.companion()));
                if (plan.feasible() && !plan.ops().isEmpty())
                {
                    return begin(context, new CraftItemSkill(machineItem, 1));
                }
            }
            missingMachine = machineItem instanceof BlockItem ? machineItem : null;
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "no " + kind + " machine within " + SEARCH
                    + " blocks and none carried or craftable (" + spec.blocks() + ")");
        }
        BlockPos base = context.companion().blockPosition();
        for (Direction side : Direction.Plane.HORIZONTAL)
        {
            BlockPos spot = base.relative(side, 2);
            if (context.level().getBlockState(spot).canBeReplaced()
                    && !context.level().getBlockState(spot.below()).getCollisionShape(context.level(), spot.below()).isEmpty())
            {
                return begin(context, new PlaceBlockSkill(spot, carried.get().defaultBlockState(), true));
            }
        }
        return SkillResult.failure(FailureReason.INVALID_TARGET, "no free floor nearby to place a " + kind + " machine");
    }

    private SkillResult approach(AgentContext context)
    {
        if (++approachTries > 4)
        {
            return SkillResult.failure(FailureReason.UNREACHABLE, "cannot get within reach of the machine at " + machine.toShortString());
        }
        if (context.companion().position().distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(machine)) <= REACH)
        {
            phase = Phase.LOAD;
            return SkillResult.running();
        }
        return begin(context, MoveToSkill.toBlock(machine));
    }

    private SkillResult load(AgentContext context)
    {
        Optional<MachineAccess> access = access(context);
        if (access.isEmpty())
        {
            return SkillResult.failure(FailureReason.INVALID_TARGET, "machine at " + machine.toShortString() + " has no usable inventory");
        }
        MachineAccess slots = access.get();
        Ingredient input = recipe.getIngredients().get(0);
        Container pack = context.companion().backpack();
        int batches = batches();
        int loaded = 0;
        for (int i = 0; i < pack.getContainerSize() && loaded < batches; i++)
        {
            ItemStack stack = pack.getItem(i);
            if (stack.isEmpty() || !input.test(stack))
            {
                continue;
            }
            ItemStack part = stack.split(Math.min(stack.getCount(), batches - loaded));
            ItemStack rest = slots.insert(spec.inputSlot(), part);
            loaded += part.getCount() - rest.getCount();
            stack.grow(rest.getCount());
            pack.setChanged();
            if (!rest.isEmpty())
            {
                break;
            }
        }
        if (loaded == 0)
        {
            return SkillResult.failure(FailureReason.VERIFICATION_FAILED, "the machine refused the input (input slot busy?)");
        }
        if (spec.fuelSlot() >= 0)
        {
            Optional<ItemStack> fuel = fuelNeeded(context);
            if (fuel.isPresent())
            {
                ItemStack fuelStack = InventoryOps.take(pack, fuel.get().getItem(), fuel.get().getCount());
                ItemStack rest = slots.insert(spec.fuelSlot(), fuelStack);
                InventoryOps.insert(pack, rest);
            }
        }
        context.companion().say("Loaded " + loaded + "x " + describe(input) + " into the " + kind + " machine.");
        phase = Phase.WAIT;
        return SkillResult.running();
    }

    private SkillResult waitForOutput(AgentContext context)
    {
        if (++waited % 10 != 0)
        {
            return SkillResult.running();
        }
        Optional<MachineAccess> access = access(context);
        if (access.isEmpty())
        {
            return SkillResult.failure(FailureReason.INVALID_TARGET, "machine at " + machine.toShortString() + " is gone");
        }
        ItemStack ready = access.get().get(spec.outputSlot());
        if (!ready.isEmpty())
        {
            ItemStack taken = access.get().extract(spec.outputSlot(), ready.getCount());
            ItemStack rest = InventoryOps.insert(context.companion().backpack(), taken);
            if (!rest.isEmpty())
            {
                access.get().insert(spec.outputSlot(), rest);
                return SkillResult.failure(FailureReason.INVENTORY_FULL, "backpack is full while collecting the output");
            }
            idleTicks = 0;
        }
        int gained = context.companion().countItem(output) - before;
        if (gained >= count)
        {
            return SkillResult.success("smelted " + gained + "x " + InventoryOps.itemId(output) + " in " + kind + " machine at "
                    + machine.toShortString());
        }
        boolean inputLeft = !access.get().get(spec.inputSlot()).isEmpty();
        idleTicks = inputLeft ? 0 : idleTicks + 10;
        if (!inputLeft && idleTicks > cookTicks + 40)
        {
            return SkillResult.failure(FailureReason.VERIFICATION_FAILED, "machine stopped with " + gained + "/" + count + " made");
        }
        return SkillResult.running();
    }

    private Optional<MachineAccess> access(AgentContext context)
    {
        BlockEntity entity = context.level().getBlockEntity(machine);
        return entity == null ? Optional.empty() : MachineAccess.of(entity);
    }

    private boolean isIdle(AgentContext context, BlockPos pos)
    {
        BlockEntity entity = context.level().getBlockEntity(pos);
        Optional<MachineAccess> access = entity == null ? Optional.empty() : MachineAccess.of(entity);
        return access.isPresent() && (access.get().get(spec.inputSlot()).isEmpty()
                || recipe.getIngredients().get(0).test(access.get().get(spec.inputSlot())));
    }

    private int batches()
    {
        return (count + perCraft - 1) / perCraft;
    }

    /** The cheapest carried fuel stack that covers all operations, or empty. */
    private Optional<ItemStack> fuelNeeded(AgentContext context)
    {
        RecipeType<?> type = recipe.getType();
        Ingredient input = recipe.getIngredients().get(0);
        int totalTicks = batches() * cookTicks;
        Container pack = context.companion().backpack();
        ItemStack best = null;
        for (int i = 0; i < pack.getContainerSize(); i++)
        {
            ItemStack stack = pack.getItem(i);
            if (stack.isEmpty() || input.test(stack))
            {
                continue;
            }
            int burn = ForgeHooks.getBurnTime(stack, type);
            if (burn <= 0)
            {
                continue;
            }
            int needed = (totalTicks + burn - 1) / burn;
            if (context.companion().countItem(stack.getItem()) >= needed && (best == null || needed < best.getCount()))
            {
                best = new ItemStack(stack.getItem(), needed);
            }
        }
        return Optional.ofNullable(best);
    }

    private List<Recipe<?>> recipesFor(AgentContext context, ResourceLocation type)
    {
        List<Recipe<?>> out = new java.util.ArrayList<>();
        for (Recipe<?> candidate : context.level().getRecipeManager().getRecipes())
        {
            ResourceLocation candidateType = ForgeRegistries.RECIPE_TYPES.getKey(candidate.getType());
            if (type.equals(candidateType) && candidate.getResultItem(context.level().registryAccess()).is(output)
                    && !candidate.getIngredients().isEmpty())
            {
                out.add(candidate);
            }
        }
        return out;
    }

    private SkillResult begin(AgentContext context, Skill skill)
    {
        sub = skill;
        SkillResult first = skill.start(context);
        if (first.isTerminal())
        {
            skill.stop(context);
            sub = null;
            if (!first.succeeded())
            {
                return SkillResult.failure(first.reason(), first.message());
            }
            if (skill instanceof PlaceBlockSkill placed)
            {
                machine = placed.pos();
            }
        }
        return SkillResult.running();
    }

    private static int countMatching(Container pack, Ingredient ingredient)
    {
        int n = 0;
        for (int i = 0; i < pack.getContainerSize(); i++)
        {
            if (!pack.getItem(i).isEmpty() && ingredient.test(pack.getItem(i)))
            {
                n += pack.getItem(i).getCount();
            }
        }
        return n;
    }

    private static String describe(Ingredient ingredient)
    {
        ItemStack[] options = ingredient.getItems();
        return options.length == 0 ? "input" : InventoryOps.itemId(options[0].getItem()) + (options.length > 1 ? " (or similar)" : "");
    }

    @Override
    public void stop(AgentContext context)
    {
        if (sub != null)
        {
            sub.stop(context);
        }
    }
}
