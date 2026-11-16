package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.memory.ChatEvents;
import com.mctutor.agent.memory.ChatService;
import com.mctutor.agent.memory.CompanionMemory;
import com.mctutor.agent.memory.MemoryStore;
import com.mctutor.agent.skill.movement.SimpleMovementSkills;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.TaskStep;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/** Memory is written to the world save, survives reloading, and chat both remembers and acts. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MemoryGameTests
{
    private MemoryGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 200, batch = "memory_store")
    public static void gameInfoIsRecordedAndSurvivesReload(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 3));
        AtomicBoolean finished = new AtomicBoolean();
        companion.brain().tasks().submit(AgentTask.single("stand still for the memory test", AgentTask.PRIORITY_NORMAL,
                TaskStep.once(SimpleMovementSkills.stop())).onFinished(t -> finished.set(true)));
        MemoryStore.recordPlace(companion, "test_house", helper.absolutePos(new BlockPos(5, 2, 5)), "built by me");
        helper.succeedWhen(() ->
        {
            helper.assertTrue(finished.get(), "task not finished yet");
            helper.assertTrue(Files.exists(MemoryStore.file(helper.getLevel().getServer(), companion.getUUID())), "memory file missing");
            MemoryStore.evict(companion.getUUID());
            CompanionMemory reloaded = MemoryStore.of(companion);
            helper.assertTrue(reloaded.events().stream().anyMatch(e -> e.contains("stand still for the memory test")),
                    "event lost after reload: " + reloaded.events());
            helper.assertTrue(reloaded.places().containsKey("test_house"), "place lost after reload: " + reloaded.places());
            helper.assertTrue(reloaded.counters().getOrDefault("tasks completed", 0) >= 1, "counter: " + reloaded.counters());
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 200, batch = "memory_chat")
    public static void chatRemembersTheUserAndStartsTheRequestedGoal(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 3));
        companion.setCustomName(net.minecraft.network.chat.Component.literal("Alex"));
        String said = ChatEvents.addressedText("Alex", "alex, my name is Steve. please get me 2 dirt").orElse("");
        ChatService.setModel(messages -> CompletableFuture.completedFuture("{\"reply\": \"On it, Steve!\", \"goal\": \"collect 2 dirt\", "
                + "\"remember\": [{\"key\": \"user.wants\", \"text\": \"Steve asked for dirt.\"}], \"forget\": []}"));
        ChatService.handle(companion, "Steve", helper.absolutePos(new BlockPos(4, 2, 4)), said).whenComplete((reply, error) -> ChatService.setModel(null));
        helper.succeedWhen(() ->
        {
            CompanionMemory memory = MemoryStore.of(companion);
            helper.assertTrue(said.equals("my name is Steve. please get me 2 dirt"), "address not stripped: " + said);
            helper.assertTrue(memory.facts().stream().anyMatch(f -> f.text.equals("The user's name is Steve.")), "heuristic fact: " + memory.facts().size());
            helper.assertTrue(memory.facts().stream().anyMatch(f -> f.key.equals("user.wants")), "model fact missing");
            helper.assertTrue(memory.recent().stream().anyMatch(t -> t.text().equals("On it, Steve!")), "reply not recorded");
            String tasks = companion.brain().tasks().describe();
            helper.assertTrue(tasks.contains("collect 2 dirt") || memory.events().stream().anyMatch(e -> e.contains("collect 2 dirt")),
                    "goal not submitted: " + tasks);
            companion.brain().tasks().cancelAll("test over");
        });
    }
}
