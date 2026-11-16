package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.llm.LlmPlanner;
import com.mctutor.agent.task.AgentTask;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The planner path end to end in a world, with a scripted model standing in for the LLM: the
 * first reply is invalid and must be corrected, the second replan follows a real failure.
 */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlannerGameTests
{
    private PlannerGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 1200)
    public static void plannedGoalRunsValidatedStepsAndReplansAfterFailure(GameTestHelper helper)
    {
        helper.setBlock(new BlockPos(4, 2, 4), Blocks.OAK_LOG);
        helper.setBlock(new BlockPos(4, 3, 4), Blocks.OAK_LOG);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(10, 2, 10));
        List<String> replies = List.of(
                "{\"steps\": [{\"skill\": \"chop_tree\", \"args\": {}}]}",
                "{\"thought\": \"mine birch\", \"steps\": [{\"skill\": \"gather_blocks\", \"args\": {\"block\": \"minecraft:birch_log\", \"count\": 2, \"radius\": 12}}]}",
                "{\"thought\": \"use the oak instead\", \"steps\": [{\"skill\": \"gather_blocks\", \"args\": {\"block\": \"minecraft:oak_log\", \"count\": 2, \"radius\": 12}}]}");
        AtomicInteger calls = new AtomicInteger();
        List<String> said = new ArrayList<>();
        LlmPlanner planner = new LlmPlanner(messages -> CompletableFuture.completedFuture(
                replies.get(Math.min(calls.getAndIncrement(), replies.size() - 1))), said::add);
        AgentTask task = new AgentTask("collect 2 logs", AgentTask.PRIORITY_NORMAL, List.of(), planner, 2);
        companion.brain().tasks().submit(task);
        helper.succeedWhen(() ->
        {
            helper.assertTrue(task.state() == AgentTask.State.COMPLETED, "task: " + task.describe() + " history " + task.history());
            helper.assertTrue(companion.countItem(Items.OAK_LOG) == 2, "oak logs: " + companion.countItem(Items.OAK_LOG));
            helper.assertTrue(calls.get() == 3, "expected 3 model calls (invalid, birch plan, replan), got " + calls.get());
            helper.assertTrue(task.history().stream().anyMatch(line -> line.contains("NOT_FOUND")),
                    "birch failure not recorded: " + task.history());
        });
    }
}
