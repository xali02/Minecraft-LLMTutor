package com.mctutor.agent.memory;

import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.llm.LlmPlanner;
import com.mctutor.agent.llm.SkillCatalog;
import com.mctutor.agent.llm.SkillSpec;
import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.client.engine.ChatMessage;
import com.mctutor.client.engine.DeepSeekClient;
import com.mctutor.client.engine.EngineConfig;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Talking to the companion. One model call per message: the prompt carries the compact memory
 * instead of the whole history, the reply may carry a goal (handed to the LLM planner as a task)
 * and condensed facts to remember. Heuristic fact extraction runs first, so basics are remembered
 * even when no model is configured. Older turns are folded into a short summary by a second, rare
 * call once the recent list is full. World state is read on the server thread; the model call runs
 * off-thread; results are applied back on the server thread.
 */
public final class ChatService
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern HOME_HERE = Pattern.compile(
            "(this is|here is|here's) my (home|base|house)|这(里)?是我的(家|基地|房子)", Pattern.CASE_INSENSITIVE);

    private static Function<List<ChatMessage>, CompletableFuture<String>> modelOverride;
    private static final int GUIDE_PASSAGES = 3;
    private static final int GUIDE_CHARS = 1500;

    private ChatService()
    {
    }

    /** Replaces the model (tests). {@code null} restores the configured DeepSeek endpoint. */
    public static void setModel(Function<List<ChatMessage>, CompletableFuture<String>> model)
    {
        modelOverride = model;
    }

    private static Function<List<ChatMessage>, CompletableFuture<String>> model()
    {
        if (modelOverride != null)
        {
            return modelOverride;
        }
        EngineConfig config = EngineConfig.load();
        if (config.apiKey().isEmpty())
        {
            return messages -> CompletableFuture.failedFuture(new IllegalStateException(
                    "no API key: set it in the MCTutor settings screen or config/mctutor.properties"));
        }
        DeepSeekClient client = new DeepSeekClient(config);
        return messages -> client.complete(messages, List.of()).thenApply(turn -> turn.answer().orElse(""));
    }

    /** Handles one message from the owner. Must be called on the server thread. */
    public static CompletableFuture<ChatProtocol.Reply> handle(CompanionEntity companion, ServerPlayer player, String message)
    {
        return handle(companion, player.getGameProfile().getName(), player.blockPosition(), message);
    }

    /** As above, given the speaker's name and position (tests, voice input relayed by the client). */
    public static CompletableFuture<ChatProtocol.Reply> handle(CompanionEntity companion, String owner,
                                                           net.minecraft.core.BlockPos ownerPos, String message)
    {
        CompanionMemory memory = MemoryStore.of(companion);
        long now = System.currentTimeMillis();
        for (FactExtractor.Extracted fact : FactExtractor.extract(message))
        {
            memory.remember(fact.key(), fact.text(), now);
        }
        if (HOME_HERE.matcher(message).find())
        {
            MemoryStore.recordPlace(companion, "home", ownerPos, "the user's home");
        }
        String name = companion.getName().getString();
        List<String> skills = SkillCatalog.specs().stream().map(SkillSpec::name).toList();
        String observation = companion.brain().context().observer().describe() + "; carrying " + InventoryOps.describe(companion)
                + "; current task: " + companion.brain().tasks().describe();
        String guides = com.mctutor.agent.knowledge.guide.ModGuides.promptBlock(message, GUIDE_PASSAGES, GUIDE_CHARS);
        List<ChatMessage> prompt = ChatProtocol.build(name, owner, skills, memory, observation, message, guides);
        memory.addTurn("user", message, now);
        MemoryStore.save(companion);
        CompletableFuture<ChatProtocol.Reply> result = new CompletableFuture<>();
        model().apply(prompt).whenComplete((raw, error) -> companion.getServer().execute(() ->
        {
            if (error != null)
            {
                LOGGER.warn("Chat call failed: {}", error.toString());
                companion.say("(I can't think right now: " + rootMessage(error) + ")");
                result.completeExceptionally(error);
                return;
            }
            ChatProtocol.Reply reply = ChatProtocol.parse(raw);
            apply(companion, owner, memory, reply);
            result.complete(reply);
        }));
        return result;
    }

    private static void apply(CompanionEntity companion, String owner, CompanionMemory memory, ChatProtocol.Reply reply)
    {
        long now = System.currentTimeMillis();
        reply.remember().forEach(fact -> memory.remember(fact.key(), fact.text(), now));
        reply.forget().forEach(memory::forget);
        if (!reply.reply().isBlank())
        {
            companion.say(reply.reply());
            memory.addTurn("companion", reply.reply(), now);
        }
        boolean replace = reply.now();
        for (String goal : reply.goals())
        {
            java.util.function.Consumer<String> narrator = thought -> companion.getServer().execute(() -> companion.say(thought));
            LlmPlanner planner = modelOverride != null ? new LlmPlanner(modelOverride, narrator) : LlmPlanner.fromConfig(narrator);
            AgentTask task = new AgentTask(goal, AgentTask.PRIORITY_NORMAL, List.of(), planner,
                    com.mctutor.agent.command.PlannerCommands.MAX_REPLANS);
            task.onFinished(done -> companion.say("[task #" + done.id() + " " + done.state() + "] " + done.outcome()));
            // Only the first goal may replace the current task; the rest queue behind it in order.
            companion.brain().tasks().submit(task, replace);
            replace = false;
            memory.addEvent("accepted request: " + goal);
        }
        MemoryStore.save(companion);
        if (memory.needsCompaction())
        {
            compact(companion, owner, memory);
        }
    }

    private static void compact(CompanionEntity companion, String owner, CompanionMemory memory)
    {
        List<CompanionMemory.Turn> old = memory.takeOldTurns();
        String previous = memory.summary();
        model().apply(ChatProtocol.summarize(previous, old, companion.getName().getString(), owner))
                .whenComplete((summary, error) -> companion.getServer().execute(() ->
                {
                    if (error == null && summary != null && !summary.isBlank())
                    {
                        memory.setSummary(summary);
                    }
                    else
                    {
                        // Offline fallback: keep the gist of what the user said.
                        StringBuilder gist = new StringBuilder(previous);
                        old.stream().filter(t -> t.role().equals("user"))
                                .forEach(t -> gist.append(gist.isEmpty() ? "" : " | ").append(t.text().length() > 80 ? t.text().substring(0, 80) : t.text()));
                        memory.setSummary(gist.toString());
                    }
                    MemoryStore.save(companion);
                }));
    }

    private static String rootMessage(Throwable error)
    {
        Throwable root = error;
        while (root.getCause() != null && root != root.getCause())
        {
            root = root.getCause();
        }
        String text = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
        return text.length() > 120 ? text.substring(0, 120) : text;
    }
}
