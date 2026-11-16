package com.mctutor.agent.llm;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.ReplanHandler;
import com.mctutor.agent.task.TaskStep;
import com.mctutor.client.engine.ChatMessage;
import com.mctutor.client.engine.DeepSeekClient;
import com.mctutor.client.engine.EngineConfig;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/**
 * Asks the LLM for a plan. Called once per meaningful event (task start, step failure) - never per
 * tick. The observation is captured on the server thread; the HTTP call runs on the client's
 * worker thread; the plan is validated (with up to {@link #MAX_CORRECTIONS} correction rounds)
 * before being handed back to the TaskManager, which applies it on the server thread.
 */
public final class LlmPlanner implements ReplanHandler
{
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int MAX_CORRECTIONS = 2;

    private final Function<List<ChatMessage>, CompletableFuture<String>> model;
    private final java.util.function.Consumer<String> narrator;

    public LlmPlanner(Function<List<ChatMessage>, CompletableFuture<String>> model, java.util.function.Consumer<String> narrator)
    {
        this.model = model;
        this.narrator = narrator;
    }

    /** Planner backed by the configured DeepSeek endpoint ({@code config/mctutor.properties}). */
    public static LlmPlanner fromConfig(java.util.function.Consumer<String> narrator)
    {
        DeepSeekClient client = new DeepSeekClient(EngineConfig.load());
        return new LlmPlanner(messages -> client.complete(messages, List.of())
                .thenApply(turn -> turn.answer().orElse("")), narrator);
    }

    @Override
    public CompletableFuture<Plan> replan(AgentTask task, AgentContext context, String feedback)
    {
        // Snapshot everything from the world now, on the server thread.
        String observation = context.observer().describe() + "\n" + InventoryOps.describe(context.companion());
        List<String> history = task.history();
        List<SkillSpec> catalog = SkillCatalog.specs();
        String knowledge = PlannerKnowledge.forGoal(task.goal(), context);
        PlanValidator validator = new PlanValidator(catalog, SkillCatalog.registryIds());
        List<ChatMessage> messages = new ArrayList<>(PlannerPrompt.build(catalog, knowledge, task.goal(), observation, history, feedback));
        LOGGER.info("Planning task #{} ({} chars of prompt)", task.id(), messages.stream().mapToInt(m -> m.content().length()).sum());
        return attempt(messages, validator, 0).thenApply(result ->
        {
            if (!result.thought().isBlank())
            {
                narrator.accept(result.thought());
            }
            if (result.done())
            {
                return Plan.finished(result.thought().isBlank() ? "planner reports nothing left to do" : result.thought());
            }
            List<TaskStep> steps = new ArrayList<>();
            result.steps().forEach(step -> steps.add(SkillCatalog.toStep(step, context)));
            return Plan.of(steps, result.thought());
        });
    }

    private CompletableFuture<PlanValidator.Result> attempt(List<ChatMessage> messages, PlanValidator validator, int round)
    {
        return model.apply(messages).thenCompose(reply ->
        {
            PlanValidator.Result result = validator.validate(reply);
            if (result.isValid())
            {
                LOGGER.info("Plan accepted after {} correction(s): {} step(s), done={}", round, result.steps().size(), result.done());
                return CompletableFuture.completedFuture(result);
            }
            LOGGER.warn("Plan rejected (round {}): {}", round, result.errors());
            if (round >= MAX_CORRECTIONS)
            {
                return CompletableFuture.failedFuture(new IllegalStateException(
                        "model produced no valid plan: " + String.join("; ", result.errors())));
            }
            List<ChatMessage> next = new ArrayList<>(messages);
            next.add(ChatMessage.assistant(reply));
            next.add(PlannerPrompt.correction(result.errors()));
            return attempt(next, validator, round + 1);
        });
    }

}
