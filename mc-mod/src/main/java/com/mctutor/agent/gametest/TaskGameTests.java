package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.skill.movement.MoveToSkill;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.TaskStep;
import com.mctutor.agent.task.TaskSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicInteger;

/** Task lifecycle in game: pause/resume and preemption by a higher-priority task. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TaskGameTests
{
    private TaskGameTests()
    {
    }

    private static CompanionEntity setUpOres(GameTestHelper helper)
    {
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.COAL_ORE);
        helper.setBlock(new BlockPos(13, 2, 2), Blocks.COAL_ORE);
        helper.setBlock(new BlockPos(13, 2, 13), Blocks.COAL_ORE);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.WOODEN_PICKAXE));
        return companion;
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 1600)
    public static void pausedMiningTaskResumesToCompletion(GameTestHelper helper)
    {
        CompanionEntity companion = setUpOres(helper);
        AgentTask task = AgentTask.single("mine 3 coal", AgentTask.PRIORITY_NORMAL,
                TaskSteps.gather(BlockMatcher.of(Blocks.COAL_ORE), 3, 14));
        companion.brain().tasks().submit(task);
        AtomicInteger coalAtPause = new AtomicInteger();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(companion.countItem(Items.COAL) >= 1, "first coal not mined yet"))
                .thenExecute(() ->
                {
                    helper.assertTrue(companion.brain().tasks().pause(), "pause refused");
                    coalAtPause.set(companion.countItem(Items.COAL));
                })
                .thenIdle(60)
                .thenExecute(() ->
                {
                    helper.assertTrue(task.state() == AgentTask.State.PAUSED, "task state " + task.state());
                    helper.assertTrue(!companion.brain().runner().isBusy(), "a skill ran while paused");
                    helper.assertTrue(companion.countItem(Items.COAL) == coalAtPause.get(), "mined while paused");
                    helper.assertTrue(companion.brain().tasks().resume(), "resume refused");
                })
                .thenWaitUntil(() -> helper.assertTrue(task.state() == AgentTask.State.COMPLETED,
                        "task not completed: " + task.describe()))
                .thenExecute(() -> helper.assertTrue(companion.countItem(Items.COAL) == 3,
                        "expected exactly 3 coal, have " + companion.countItem(Items.COAL)))
                .thenSucceed();
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 1600)
    public static void urgentTaskPreemptsAndMiningResumes(GameTestHelper helper)
    {
        CompanionEntity companion = setUpOres(helper);
        AgentTask mining = AgentTask.single("mine 3 coal", AgentTask.PRIORITY_NORMAL,
                TaskSteps.gather(BlockMatcher.of(Blocks.COAL_ORE), 3, 14));
        companion.brain().tasks().submit(mining);
        BlockPos refuge = helper.absolutePos(new BlockPos(8, 2, 14));
        AgentTask urgent = AgentTask.single("run to refuge", AgentTask.PRIORITY_URGENT,
                TaskStep.of("move to refuge", context -> MoveToSkill.toPosition(refuge)));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(companion.countItem(Items.COAL) >= 1, "first coal not mined yet"))
                .thenExecute(() -> companion.brain().tasks().submit(urgent))
                .thenExecute(() -> helper.assertTrue(mining.state() == AgentTask.State.SUSPENDED,
                        "mining should be suspended, is " + mining.state()))
                .thenWaitUntil(() -> helper.assertTrue(urgent.state() == AgentTask.State.COMPLETED,
                        "urgent task: " + urgent.describe()))
                .thenWaitUntil(() -> helper.assertTrue(mining.state() == AgentTask.State.COMPLETED,
                        "mining did not resume and finish: " + mining.describe()))
                .thenExecute(() -> helper.assertTrue(companion.countItem(Items.COAL) == 3,
                        "expected 3 coal, have " + companion.countItem(Items.COAL)))
                .thenSucceed();
    }
}
