package com.mctutor.agent.task;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.adapter.SmeltSkill;
import com.mctutor.agent.crafting.CraftItemSkill;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.skill.block.GatherBlocksSkill;
import com.mctutor.agent.skill.block.MineBlockSkill;
import com.mctutor.agent.skill.inventory.InventoryOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Turns "missing a tool / materials / fuel" failures into the steps that fix them, so one request
 * with several hidden steps ("make an iron pickaxe") works out its own chain: no pickaxe for stone
 * means craft a wooden one, no planks means gather logs, no iron ingots means smelt raw iron, which
 * means mining iron ore, which needs a stone pickaxe. Each inserted step can fail the same way and
 * be expanded in turn, within {@link AgentTask#MAX_PREREQUISITES}.
 */
public final class Prerequisites implements Prerequisite.Resolver
{
    public static final Prerequisites INSTANCE = new Prerequisites();
    private static final List<String> TIERS = List.of("wooden", "stone", "iron", "diamond", "netherite");
    private static final List<String> TOOLS = List.of("pickaxe", "shovel", "axe", "hoe");
    private static final int GATHER_RADIUS = 24;
    private static final int EXPLORE_DISTANCE = 48;

    private Prerequisites()
    {
    }

    @Override
    public List<Prerequisite> resolve(AgentContext context, Skill skill, SkillResult result)
    {
        if (result.reason() == FailureReason.WRONG_TOOL)
        {
            Optional<BlockState> block = skill instanceof GatherBlocksSkill gather ? gather.needsToolFor()
                    : skill instanceof MineBlockSkill mine ? Optional.ofNullable(mine.targetState()) : Optional.empty();
            return block.flatMap(Prerequisites::toolFor).map(tool -> List.of(craft(tool, 1))).orElse(List.of());
        }
        if (result.reason() != FailureReason.MISSING_MATERIALS)
        {
            return List.of();
        }
        List<Prerequisite> out = new ArrayList<>();
        if (skill instanceof CraftItemSkill craft)
        {
            for (Map.Entry<Item, Integer> missing : craft.missing().entrySet())
            {
                Optional<Prerequisite> step = obtain(context, missing.getKey(), missing.getValue());
                if (step.isEmpty())
                {
                    return List.of(); // one part cannot be obtained: leave it to the planner or fail
                }
                out.add(step.get());
            }
        }
        else if (skill instanceof SmeltSkill smelt)
        {
            smelt.missingMachine().ifPresent(machine -> out.add(craft(machine, 1)));
            if (smelt.missingFuel())
            {
                out.add(new Prerequisite("fuel", TaskSteps.gather(logs(), 3, GATHER_RADIUS, EXPLORE_DISTANCE)));
            }
            smelt.missingInput().flatMap(stack -> obtain(context, stack.getItem(), stack.getCount())).ifPresent(out::add);
        }
        return dedupe(out);
    }

    /** The lowest-tier vanilla tool that harvests this block, if any. */
    static Optional<Item> toolFor(BlockState state)
    {
        for (String tier : TIERS)
        {
            for (String kind : TOOLS)
            {
                Item tool = ForgeRegistries.ITEMS.getValue(new ResourceLocation("minecraft", tier + "_" + kind));
                if (tool != null && tool != Items.AIR && new ItemStack(tool).isCorrectToolForDrops(state))
                {
                    return Optional.of(tool);
                }
            }
        }
        return Optional.empty();
    }

    /** A step that gets {@code count} of a raw material: smelt it, or mine the block that drops it. */
    static Optional<Prerequisite> obtain(AgentContext context, Item item, int count)
    {
        String id = InventoryOps.itemId(item);
        if (new ItemStack(item).is(ItemTags.LOGS))
        {
            return Optional.of(new Prerequisite("item:logs", TaskSteps.gather(logs(), count, GATHER_RADIUS, EXPLORE_DISTANCE)));
        }
        if (item == Items.COBBLESTONE)
        {
            BlockMatcher stone = new BlockMatcher(Set.of(Blocks.STONE, Blocks.COBBLESTONE), "minecraft:stone");
            return Optional.of(new Prerequisite("item:" + id, TaskSteps.gather(stone, count, GATHER_RADIUS, EXPLORE_DISTANCE)));
        }
        if (smeltable(context, item))
        {
            return Optional.of(new Prerequisite("smelt:" + id, TaskStep.of("smelt " + count + "x " + id,
                    ctx -> new SmeltSkill(item, count, "smelting"))));
        }
        Optional<Block> source = sourceBlock(item);
        return source.map(block -> new Prerequisite("item:" + id,
                TaskSteps.gather(BlockMatcher.of(block), count, GATHER_RADIUS, EXPLORE_DISTANCE)));
    }

    /** The block to mine for an item: the block itself, or an ore named after it (raw_iron -> iron_ore). */
    static Optional<Block> sourceBlock(Item item)
    {
        if (item instanceof BlockItem blockItem && blockItem.getBlock() != Blocks.AIR)
        {
            return Optional.of(blockItem.getBlock());
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(item);
        if (id == null)
        {
            return Optional.empty();
        }
        String path = id.getPath();
        String base = path.startsWith("raw_") ? path.substring(4) : path.equals("lapis_lazuli") ? "lapis" : path;
        for (String candidate : List.of(base + "_ore", "deepslate_" + base + "_ore", "nether_" + base + "_ore"))
        {
            Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id.getNamespace(), candidate));
            if (block != null && block != Blocks.AIR)
            {
                return Optional.of(block);
            }
        }
        return Optional.empty();
    }

    private static boolean smeltable(AgentContext context, Item item)
    {
        return context.level().getRecipeManager().getAllRecipesFor(RecipeType.SMELTING).stream()
                .anyMatch(recipe -> recipe.getResultItem(context.level().registryAccess()).is(item));
    }

    private static Prerequisite craft(Item tool, int count)
    {
        String id = InventoryOps.itemId(tool);
        return new Prerequisite("tool:" + id, TaskStep.of("craft " + id, ctx -> new CraftItemSkill(tool, count)));
    }

    /** Any overworld log: planks and sticks come from whichever kind grows nearby. */
    static BlockMatcher logs()
    {
        Set<Block> logs = new HashSet<>();
        ForgeRegistries.BLOCKS.forEach(block ->
        {
            if (block.defaultBlockState().is(BlockTags.LOGS_THAT_BURN))
            {
                ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
                if (id != null && !id.getPath().startsWith("stripped_") && !id.getPath().endsWith("_wood"))
                {
                    logs.add(block);
                }
            }
        });
        return new BlockMatcher(Set.copyOf(logs), "any log");
    }

    private static List<Prerequisite> dedupe(List<Prerequisite> needs)
    {
        Set<String> seen = new HashSet<>();
        List<Prerequisite> out = new ArrayList<>();
        needs.forEach(need ->
        {
            if (seen.add(need.key()))
            {
                out.add(need);
            }
        });
        return out;
    }
}
