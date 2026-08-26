package com.mctutor.client.engine;

import com.mctutor.client.context.GameContext;
import com.mctutor.client.http.AskResponse;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Orchestrates prompt building and LLM generation into an {@link AskResponse}.
 * Port of {@code ai-engine/app/answer_service.py}.
 */
public final class AnswerService
{
    private static final double DEFAULT_CONFIDENCE = 0.5;

    private final DeepSeekClient llmClient;

    public AnswerService(DeepSeekClient llmClient)
    {
        this.llmClient = Objects.requireNonNull(llmClient, "llmClient");
    }

    /**
     * Builds messages, calls DeepSeek, and wraps the result as {@link AskResponse}.
     *
     * @param question player question
     * @param context  game snapshot
     * @param evidence optional retrieved evidence; null treated as empty
     */
    public CompletableFuture<AskResponse> answer(
            String question,
            GameContext context,
            List<PromptEvidence> evidence)
    {
        Objects.requireNonNull(question, "question");
        Objects.requireNonNull(context, "context");
        List<PromptEvidence> evidenceList = evidence == null ? List.of() : List.copyOf(evidence);

        List<ChatMessage> messages = PromptBuilder.buildMessages(question, context, evidenceList);

        return llmClient.generate(messages).thenApply(answerText -> {
            List<String> sources = new ArrayList<>();
            sources.add("llm:deepseek");
            for (PromptEvidence item : evidenceList)
            {
                sources.add(item.source());
            }
            return new AskResponse(
                    answerText,
                    List.copyOf(sources),
                    DEFAULT_CONFIDENCE,
                    List.of());
        });
    }

    /** Convenience overload with no retrieved evidence. */
    public CompletableFuture<AskResponse> answer(String question, GameContext context)
    {
        return answer(question, context, List.of());
    }
}
