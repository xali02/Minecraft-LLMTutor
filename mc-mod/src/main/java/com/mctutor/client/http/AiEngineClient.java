package com.mctutor.client.http;

import com.mctutor.client.context.GameContext;
import com.mctutor.client.engine.AnswerService;
import com.mctutor.client.engine.DeepSeekClient;
import com.mctutor.client.engine.DeepSeekException;
import com.mctutor.client.engine.EngineConfig;

import java.net.http.HttpTimeoutException;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Facade for the in-process AI engine.
 * Keeps a stable {@code ask(...)} entry for commands; delegates to {@link AnswerService}.
 */
public final class AiEngineClient
{
    private AiEngineClient()
    {
    }

    /**
     * Asks the in-process engine without blocking the caller thread.
     * Loads {@link EngineConfig} on each call so edits to {@code mctutor.properties} apply next ask.
     *
     * @return a future completed when DeepSeek responds (or fails)
     */
    public static CompletableFuture<AskResponse> ask(String question, GameContext context)
    {
        Objects.requireNonNull(question, "question");
        Objects.requireNonNull(context, "context");

        EngineConfig config = EngineConfig.load();
        AnswerService answerService = new AnswerService(new DeepSeekClient(config));
        return answerService.answer(question, context);
    }

    /** Maps engine / network failures to a short chat-friendly message. */
    public static String friendlyError(Throwable error)
    {
        Throwable cause = rootCause(error);

        if (cause instanceof DeepSeekException)
        {
            String message = cause.getMessage();
            return message != null ? message : "DeepSeek request failed.";
        }

        if (cause instanceof HttpTimeoutException)
        {
            return "DeepSeek request timed out. Try again or increase deepseek.timeout_seconds in "
                    + EngineConfig.configPath() + ".";
        }

        String message = cause.getMessage();
        return message != null ? message : "Unknown error while contacting the AI engine.";
    }

    private static Throwable rootCause(Throwable error)
    {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current)
        {
            current = current.getCause();
        }
        return current;
    }
}
