package com.mctutor.agent.llm;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.skill.block.CollectItemsSkill;
import com.mctutor.agent.skill.inventory.InventorySkills;
import com.mctutor.agent.skill.movement.FollowEntitySkill;
import com.mctutor.agent.skill.movement.MoveToSkill;
import com.mctutor.agent.skill.movement.SimpleMovementSkills;
import com.mctutor.agent.task.TaskStep;
import com.mctutor.agent.task.TaskSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

import static com.mctutor.agent.llm.SkillSpec.Param;
import static com.mctutor.agent.llm.SkillSpec.Type;

/**
 * The skills the LLM may plan with, each paired with a factory that turns a validated step into a
 * {@link TaskStep}. Other modules (combat, crafting, building, adapters) add entries with
 * {@link #register}; the core planner never needs to change for a new skill.
 */
public final class SkillCatalog
{
    public record Entry(SkillSpec spec, BiFunction<PlanValidator.PlannedStep, AgentContext, TaskStep> factory)
    {
    }

    private static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();

    static
    {
        register(new SkillSpec("follow_owner", "follow the player until the next plan step is needed (ends after 'seconds')",
                        List.of(Param.integer("seconds", 5, 600, false, "how long to follow"))),
                (step, context) -> TaskStep.of("follow owner", ctx -> owner(ctx)
                        .<com.mctutor.agent.skill.Skill>map(p -> new TimedSkill(new FollowEntitySkill(p, 3.0, false),
                                step.intArg("seconds", 30) * 20))
                        .orElseGet(() -> SimpleMovementSkills.stop())));
        register(new SkillSpec("return_to_owner", "walk back to the player", List.of()),
                (step, context) -> TaskStep.of("return to owner", ctx -> owner(ctx)
                        .<com.mctutor.agent.skill.Skill>map(p -> new FollowEntitySkill(p, 3.0, true))
                        .orElseGet(() -> SimpleMovementSkills.stop())));
        register(new SkillSpec("move_to", "walk to a position", List.of(
                        Param.integer("x", -30_000_000, 30_000_000, true, ""),
                        Param.integer("y", -64, 320, true, ""),
                        Param.integer("z", -30_000_000, 30_000_000, true, ""))),
                (step, context) ->
                {
                    BlockPos pos = new BlockPos(step.intArg("x", 0), step.intArg("y", 0), step.intArg("z", 0));
                    return TaskStep.of("move to " + pos.toShortString(), ctx -> MoveToSkill.toPosition(pos));
                });
        register(new SkillSpec("gather_blocks", "find, mine and collect blocks nearby; checks tools; ores include deepslate variants",
                        List.of(Param.id("block", Type.BLOCK_ID, true, "block to mine"),
                                Param.integer("count", 1, 64, true, "blocks to mine"),
                                Param.integer("radius", 4, 32, false, "search radius, default 24"))),
                (step, context) -> TaskSteps.gather(BlockMatcher.parse(step.stringArg("block")).orElseThrow(),
                        step.intArg("count", 1), step.intArg("radius", 24), 0)); // the planner explores explicitly
        register(new SkillSpec("explore_for_block", "walk outward on safe ground until a block is seen (does not mine it)",
                        List.of(Param.id("block", Type.BLOCK_ID, true, ""), Param.integer("distance", 12, 128, false, "default 64"))),
                (step, context) ->
                {
                    BlockMatcher matcher = BlockMatcher.parse(step.stringArg("block")).orElseThrow();
                    return TaskStep.of("explore for " + matcher.label(), ctx -> new com.mctutor.agent.skill.explore.ExploreSkill(
                            matcher, matcher.label(), step.intArg("distance", 64), 16));
                });
        register(new SkillSpec("dig_down", "dig a safe staircase down to a y level (needs a pickaxe; stops at lava, water or caves)",
                        List.of(Param.integer("y", -60, 300, true, "target feet height"))),
                (step, context) -> TaskStep.of("dig down to y=" + step.intArg("y", 0),
                        ctx -> new com.mctutor.agent.skill.explore.DigDownSkill(step.intArg("y", 0), ctx.companion().getDirection())));
        register(new SkillSpec("make_room", "drop filler blocks (cobblestone, dirt, gravel...) to free backpack slots",
                        List.of(Param.integer("slots", 1, 27, false, "default 3"))),
                (step, context) -> TaskStep.of("make room", ctx -> new com.mctutor.agent.skill.inventory.MakeRoomSkill(
                        step.intArg("slots", 3), java.util.Set.of())));
        register(new SkillSpec("collect_items", "pick up dropped items nearby", List.of(
                        Param.integer("radius", 2, 16, false, "default 8"))),
                (step, context) -> TaskStep.of("collect items", ctx -> new CollectItemsSkill(step.intArg("radius", 8), item -> true)));
        register(new SkillSpec("equip", "hold an item from the backpack", List.of(Param.id("item", Type.ITEM_ID, true, ""))),
                (step, context) -> TaskStep.of("equip " + step.stringArg("item"), ctx -> InventorySkills.equip(item(step))));
        register(new SkillSpec("drop_item", "drop items on the ground", List.of(
                        Param.id("item", Type.ITEM_ID, true, ""), Param.integer("count", 1, 2304, true, ""))),
                (step, context) -> TaskStep.of("drop " + step.stringArg("item"),
                        ctx -> InventorySkills.drop(item(step), step.intArg("count", 1))));
        register(new SkillSpec("craft_item", "craft an item, planning sub-recipes and placing a crafting table if needed (vanilla and modded recipes)",
                        List.of(Param.id("item", Type.ITEM_ID, true, ""), Param.integer("count", 1, 64, true, ""))),
                (step, context) -> TaskStep.of("craft " + step.intArg("count", 1) + "x " + step.stringArg("item"),
                        ctx -> new com.mctutor.agent.crafting.CraftItemSkill(item(step), step.intArg("count", 1))));
        register(new SkillSpec("smelt_item", "smelt or cook items in a furnace-type machine (uses one nearby, or places or crafts one); needs fuel",
                        List.of(Param.id("item", Type.ITEM_ID, true, "wanted output, e.g. minecraft:iron_ingot"), Param.integer("count", 1, 64, true, ""))),
                (step, context) -> TaskStep.of("smelt " + step.intArg("count", 1) + "x " + step.stringArg("item"),
                        ctx -> new com.mctutor.agent.adapter.SmeltSkill(item(step), step.intArg("count", 1), "smelting")));
        register(new SkillSpec("fight_threats", "deal with nearby hostile mobs now (the combat evaluator chooses attack, keep distance or retreat)",
                        List.of()),
                (step, context) -> TaskStep.of("fight threats", ctx -> new com.mctutor.agent.combat.CombatSkill()));
        register(new SkillSpec("deposit_all", "put the whole backpack into the chest at x,y,z", List.of(
                        Param.integer("x", -30_000_000, 30_000_000, true, ""),
                        Param.integer("y", -64, 320, true, ""),
                        Param.integer("z", -30_000_000, 30_000_000, true, ""))),
                (step, context) ->
                {
                    BlockPos pos = new BlockPos(step.intArg("x", 0), step.intArg("y", 0), step.intArg("z", 0));
                    return TaskStep.of("deposit at " + pos.toShortString(),
                            ctx -> InventorySkills.transfer(pos, null, Integer.MAX_VALUE, true));
                });
        register(new SkillSpec("withdraw_item", "take items out of the chest or container at x,y,z", List.of(
                        Param.id("item", Type.ITEM_ID, true, ""), Param.integer("count", 1, 2304, true, ""),
                        Param.integer("x", -30_000_000, 30_000_000, true, ""),
                        Param.integer("y", -64, 320, true, ""),
                        Param.integer("z", -30_000_000, 30_000_000, true, ""))),
                (step, context) ->
                {
                    BlockPos pos = position(step);
                    return TaskStep.of("withdraw " + step.intArg("count", 1) + "x " + step.stringArg("item") + " at " + pos.toShortString(),
                            ctx -> InventorySkills.transfer(pos, item(step), step.intArg("count", 1), false));
                });
        register(new SkillSpec("give_to_owner", "walk to the player and hand over items from the backpack", List.of(
                        Param.id("item", Type.ITEM_ID, true, ""), Param.integer("count", 1, 2304, true, ""))),
                (step, context) -> TaskStep.of("give " + step.intArg("count", 1) + "x " + step.stringArg("item"), ctx -> owner(ctx)
                        .<com.mctutor.agent.skill.Skill>map(p -> new com.mctutor.agent.skill.inventory.GiveItemSkill(p, item(step), step.intArg("count", 1)))
                        .orElseGet(() -> SimpleMovementSkills.stop())));
        register(new SkillSpec("use_block", "right-click the block at x,y,z as a player would, optionally holding an item first "
                        + "(levers, buttons, doors, composters, beds, modded machines that take an item)", List.of(
                        Param.integer("x", -30_000_000, 30_000_000, true, ""),
                        Param.integer("y", -64, 320, true, ""),
                        Param.integer("z", -30_000_000, 30_000_000, true, ""),
                        Param.id("item", Type.ITEM_ID, false, "item to hold while clicking"))),
                (step, context) ->
                {
                    BlockPos pos = position(step);
                    Item holding = step.stringArg("item") == null || step.stringArg("item").isBlank() ? null : item(step);
                    return TaskStep.of("use block at " + pos.toShortString(),
                            ctx -> new com.mctutor.agent.skill.block.UseBlockSkill(pos, holding));
                });
        register(new SkillSpec("place_block", "place one block from the backpack at x,y,z", List.of(
                        Param.id("block", Type.BLOCK_ID, true, ""),
                        Param.integer("x", -30_000_000, 30_000_000, true, ""),
                        Param.integer("y", -64, 320, true, ""),
                        Param.integer("z", -30_000_000, 30_000_000, true, ""))),
                (step, context) ->
                {
                    BlockPos pos = position(step);
                    net.minecraft.world.level.block.Block block = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(step.stringArg("block")));
                    return TaskStep.of("place " + step.stringArg("block") + " at " + pos.toShortString(),
                            ctx -> new com.mctutor.agent.skill.block.PlaceBlockSkill(pos, block.defaultBlockState(), false));
                });
        register(new SkillSpec("harvest_crops", "harvest fully grown crops nearby (vanilla and modded), collect the drops and replant",
                        List.of(Param.integer("radius", 2, 24, false, "default 8"), Param.integer("count", 1, 256, false, "default 64"),
                                Param.integer("replant", 0, 1, false, "1 (default) to replant, 0 not to"))),
                (step, context) -> TaskStep.of("harvest crops", ctx -> new com.mctutor.agent.skill.block.HarvestCropsSkill(
                        step.intArg("radius", 8), step.intArg("count", 64), step.intArg("replant", 1) == 1)));
        register(new SkillSpec("eat_food", "eat safe food from the backpack until health is full", List.of()),
                (step, context) -> TaskStep.of("eat food", ctx -> new com.mctutor.agent.skill.inventory.EatFoodSkill()));
        register(new SkillSpec("wait", "stand still for some seconds (a furnace to finish, crops to grow)",
                        List.of(Param.integer("seconds", 1, 300, true, ""))),
                (step, context) -> TaskStep.of("wait " + step.intArg("seconds", 5) + "s",
                        ctx -> new com.mctutor.agent.skill.movement.WaitSkill(step.intArg("seconds", 5) * 20)));
    }

    private static BlockPos position(PlanValidator.PlannedStep step)
    {
        return new BlockPos(step.intArg("x", 0), step.intArg("y", 0), step.intArg("z", 0));
    }

    private SkillCatalog()
    {
    }

    public static synchronized void register(SkillSpec spec, BiFunction<PlanValidator.PlannedStep, AgentContext, TaskStep> factory)
    {
        ENTRIES.put(spec.name(), new Entry(spec, factory));
    }

    public static synchronized List<SkillSpec> specs()
    {
        List<SkillSpec> specs = new ArrayList<>();
        ENTRIES.values().forEach(entry -> specs.add(entry.spec()));
        return specs;
    }

    public static synchronized TaskStep toStep(PlanValidator.PlannedStep step, AgentContext context)
    {
        Entry entry = ENTRIES.get(step.skill());
        if (entry == null)
        {
            throw new IllegalArgumentException("unknown skill " + step.skill());
        }
        return entry.factory().apply(step, context);
    }

    /** Registry-backed id checks for the validator. Registry reads are safe off-thread after startup. */
    public static PlanValidator.IdResolver registryIds()
    {
        return new PlanValidator.IdResolver()
        {
            @Override public boolean isBlock(String id) { return ForgeRegistries.BLOCKS.containsKey(new ResourceLocation(id)); }
            @Override public boolean isItem(String id) { return ForgeRegistries.ITEMS.containsKey(new ResourceLocation(id)); }
            @Override public boolean isEntity(String id) { return ForgeRegistries.ENTITY_TYPES.containsKey(new ResourceLocation(id)); }
        };
    }

    private static java.util.Optional<Player> owner(AgentContext context)
    {
        return context.companion().owner();
    }

    private static Item item(PlanValidator.PlannedStep step)
    {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation(step.stringArg("item")));
    }
}
