package com.mctutor.client.engine;

import com.mctutor.client.context.GameContext;
import com.mctutor.client.engine.tool.ToolRegistry;
import com.mctutor.client.http.AskResponse;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Turns a player question into an {@link AskResponse}, letting the model look modpack facts up
 * along the way.
 *
 * <p>What the model may consult is fixed for the lifetime of one service, so it is supplied at
 * construction and {@link #answer} stays a question and its context. Callers hold this for a
 * single question anyway.
 *
 * <p>Depends on {@link ToolLoop.Rounds} rather than {@link DeepSeekClient} so a test can answer
 * with canned turns and never open a socket.
 */
public final class AnswerService
{
    private static final double DEFAULT_CONFIDENCE = 0.5;

    private final ToolLoop.Rounds rounds;
    private final ToolRegistry tools;
    private final KnowledgeState knowledgeState;
    private final ToolBudget budget;
    private final ToolLoop.Progress progress;

    public AnswerService(
            ToolLoop.Rounds rounds,
            ToolRegistry tools,
            KnowledgeState knowledgeState,
            ToolBudget budget,
            ToolLoop.Progress progress)
    {
        this.rounds = Objects.requireNonNull(rounds, "rounds");
        this.tools = Objects.requireNonNull(tools, "tools");
        this.knowledgeState = Objects.requireNonNull(knowledgeState, "knowledgeState");
        this.budget = Objects.requireNonNull(budget, "budget");
        this.progress = Objects.requireNonNull(progress, "progress");
    }

    public AnswerService(
            DeepSeekClient llmClient,
            ToolRegistry tools,
            KnowledgeState knowledgeState,
            ToolLoop.Progress progress)
    {
        this(Objects.requireNonNull(llmClient, "llmClient")::complete,
                tools, knowledgeState, ToolBudget.DEFAULT, progress);
    }

    /** No modpack lookups available: one plain request, no tool rounds. */
    public AnswerService(DeepSeekClient llmClient)
    {
        this(llmClient, new ToolRegistry(List.of()), KnowledgeState.UNAVAILABLE,
                ToolLoop.Progress.NONE);
    }

    /**
     * @param question player question
     * @param context  game snapshot
     * @param evidence evidence gathered before asking; null treated as empty. Independent of the
     *                 lookups the model performs itself.
     */
    public CompletableFuture<AskResponse> answer(
            String question,
            GameContext context,
            List<PromptEvidence> evidence)
    {
        Objects.requireNonNull(question, "question");
        Objects.requireNonNull(context, "context");
        List<PromptEvidence> evidenceList = evidence == null ? List.of() : List.copyOf(evidence);

        List<ChatMessage> messages =
                PromptBuilder.buildMessages(question, context, evidenceList, knowledgeState);

        return new ToolLoop(rounds, tools, budget, progress)
                .run(messages)
                .thenApply(result -> toResponse(result, evidenceList));
    }

    /** Convenience overload with no pre-gathered evidence. */
    public CompletableFuture<AskResponse> answer(String question, GameContext context)
    {
        return answer(question, context, List.of());
    }

    private AskResponse toResponse(ToolLoop.Result result, List<PromptEvidence> evidence)
    {
        // A set because the model may look the same thing up across rounds; insertion order keeps
        // the listing stable, with pre-gathered evidence ahead of what the model fetched.
        Set<String> sources = new LinkedHashSet<>();
        sources.add("llm:deepseek");
        for (PromptEvidence item : evidence)
        {
            sources.add(item.source());
        }
        sources.addAll(result.sources());

        return new AskResponse(
                result.answer(),
                new ArrayList<>(sources),
                DEFAULT_CONFIDENCE,
                List.of());
    }
}
