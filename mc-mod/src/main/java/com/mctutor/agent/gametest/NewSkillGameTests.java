package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.llm.PlanValidator;
import com.mctutor.agent.llm.SkillCatalog;
import com.mctutor.agent.llm.SkillSpec;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.HarvestCropsSkill;
import com.mctutor.agent.skill.inventory.EatFoodSkill;
import com.mctutor.agent.skill.inventory.GiveItemSkill;
import com.mctutor.agent.skill.movement.WaitSkill;
import com.mctutor.agent.task.AgentTask;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/** The LLM-callable skills added for give, use, place, withdraw, harvest, eat and wait. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NewSkillGameTests
{
    private NewSkillGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, batch = "new_skills")
    public static void catalogListsTheNewSkills(GameTestHelper helper)
    {
        Set<String> names = SkillCatalog.specs().stream().map(SkillSpec::name).collect(Collectors.toSet());
        for (String skill : new String[]{"withdraw_item", "give_to_owner", "use_block", "place_block", "harvest_crops", "eat_food", "wait"})
        {
            helper.assertTrue(names.contains(skill), "missing skill " + skill);
        }
        helper.succeed();
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 400, batch = "new_skills")
    public static void giveItemHandsItemsToThePlayer(GameTestHelper helper)
    {
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(4, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.APPLE, 5));
        Player player = helper.makeMockPlayer();
        Vec3 at = TestSpawns.feetAt(helper, new BlockPos(12, 2, 8));
        player.moveTo(at.x, at.y, at.z);
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new GiveItemSkill(player, Items.APPLE, 3), result::set);
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(result.get() != null && result.get().succeeded(), "give not done: " + result.get());
            helper.assertTrue(player.getInventory().countItem(Items.APPLE) == 3, "player has " + player.getInventory().countItem(Items.APPLE));
            helper.assertTrue(companion.countItem(Items.APPLE) == 2, "companion has " + companion.countItem(Items.APPLE));
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 400, batch = "new_skills")
    public static void withdrawItemThroughTheCatalog(GameTestHelper helper)
    {
        BlockPos chestPos = new BlockPos(4, 2, 8);
        helper.setBlock(chestPos, Blocks.CHEST);
        ((ChestBlockEntity) helper.getBlockEntity(chestPos)).setItem(0, new ItemStack(Items.IRON_INGOT, 10));
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(10, 2, 8));
        BlockPos abs = helper.absolutePos(chestPos);
        AgentTask task = viaCatalog(companion, "withdraw_item",
                Map.of("item", "minecraft:iron_ingot", "count", 4, "x", abs.getX(), "y", abs.getY(), "z", abs.getZ()));
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(task.state() == AgentTask.State.COMPLETED, "task is " + task.state() + ": " + task.outcome());
            helper.assertTrue(companion.countItem(Items.IRON_INGOT) == 4, "companion has " + companion.countItem(Items.IRON_INGOT));
            int left = ((ChestBlockEntity) helper.getBlockEntity(chestPos)).countItem(Items.IRON_INGOT);
            helper.assertTrue(left == 6, "chest has " + left);
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 400, batch = "new_skills")
    public static void placeBlockThroughTheCatalog(GameTestHelper helper)
    {
        BlockPos spot = new BlockPos(11, 2, 8);
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(6, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.COBBLESTONE, 3));
        BlockPos abs = helper.absolutePos(spot);
        AgentTask task = viaCatalog(companion, "place_block",
                Map.of("block", "minecraft:cobblestone", "x", abs.getX(), "y", abs.getY(), "z", abs.getZ()));
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(task.state() == AgentTask.State.COMPLETED, "task is " + task.state() + ": " + task.outcome());
            helper.assertBlockPresent(Blocks.COBBLESTONE, spot);
            helper.assertTrue(companion.countItem(Items.COBBLESTONE) == 2, "companion has " + companion.countItem(Items.COBBLESTONE));
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 600, batch = "new_skills")
    public static void harvestCropsCollectsAndReplants(GameTestHelper helper)
    {
        BlockPos[] crops = {new BlockPos(10, 2, 8), new BlockPos(11, 2, 8), new BlockPos(12, 2, 8)};
        for (BlockPos crop : crops)
        {
            helper.setBlock(crop.below(), Blocks.FARMLAND);
            // Crops need light to stay planted and the test arena can be dark. Light is computed over
            // the next ticks, so the wheat goes in only once the field is lit.
            helper.setBlock(crop.above(3), Blocks.GLOWSTONE);
        }
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(7, 2, 8));
        // Mature wheat can drop no seeds; carry a few so replanting does not depend on the loot roll.
        companion.backpack().addItem(new ItemStack(Items.WHEAT_SEEDS, 3));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        helper.runAfterDelay(20, () ->
        {
            for (BlockPos crop : crops)
            {
                helper.setBlock(crop, ((CropBlock) Blocks.WHEAT).getStateForAge(7));
            }
        });
        helper.runAfterDelay(25, () -> companion.brain().runSkill(new HarvestCropsSkill(8, 64, true), result::set));
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(result.get() != null && result.get().succeeded(), "harvest not done: " + result.get());
            helper.assertTrue(companion.countItem(Items.WHEAT) == 3, "companion has " + companion.countItem(Items.WHEAT) + " wheat after "
                    + result.get() + "; items left: " + helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                    new net.minecraft.world.phys.AABB(helper.absolutePos(BlockPos.ZERO)).inflate(20)).stream()
                    .map(e -> e.getItem() + "@" + e.blockPosition().toShortString()).toList());
            for (BlockPos crop : crops)
            {
                helper.assertTrue(helper.getBlockState(crop).is(Blocks.WHEAT), "no wheat at " + crop + " (below: " + helper.getBlockState(crop.below()).getBlock() + ", light " + helper.getLevel().getRawBrightness(helper.absolutePos(crop), 0) + ") after: " + result.get());
                helper.assertTrue(!((CropBlock) Blocks.WHEAT).isMaxAge(helper.getBlockState(crop)), "crop at " + crop + " was not replanted");
            }
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 300, batch = "new_skills")
    public static void eatFoodHealsFromTheBackpack(GameTestHelper helper)
    {
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(8, 2, 8));
        companion.setHealth(6.0F);
        companion.backpack().addItem(new ItemStack(Items.BREAD, 4));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new EatFoodSkill(), result::set);
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(result.get() != null && result.get().succeeded(), "eat not done: " + result.get());
            helper.assertTrue(companion.getHealth() >= companion.getMaxHealth() - 0.01F, "health " + companion.getHealth());
            helper.assertTrue(companion.countItem(Items.BREAD) < 4, "no bread eaten");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 200, batch = "new_skills")
    public static void waitStandsStillForTheTime(GameTestHelper helper)
    {
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(8, 2, 8));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        long start = helper.getLevel().getGameTime();
        AtomicReference<Long> finished = new AtomicReference<>();
        companion.brain().runSkill(new WaitSkill(40), done ->
        {
            finished.set(helper.getLevel().getGameTime());
            result.set(done);
        });
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(result.get() != null && result.get().succeeded(), "wait not done: " + result.get());
            helper.assertTrue(finished.get() - start >= 40, "waited only " + (finished.get() - start) + " ticks");
        });
    }

    /** Builds a step the way the planner does (catalog factory from validated arguments) and runs it as a task. */
    private static AgentTask viaCatalog(CompanionEntity companion, String skill, Map<String, Object> args)
    {
        var step = SkillCatalog.toStep(new PlanValidator.PlannedStep(skill, args), companion.brain().context());
        AgentTask task = AgentTask.single(skill, AgentTask.PRIORITY_NORMAL, step);
        companion.brain().tasks().submit(task);
        return task;
    }
}
