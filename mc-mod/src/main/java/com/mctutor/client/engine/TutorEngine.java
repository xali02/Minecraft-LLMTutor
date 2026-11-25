package com.mctutor.client.engine;

import com.mctutor.client.context.GameContext;
import com.mctutor.knowledge.guide.ModGuides;

import com.mctutor.client.engine.tool.KnowledgeTools;
import com.mctutor.client.knowledge.KnowledgeAccess;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.net.http.HttpTimeoutException;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Facade for the in-process AI engine.
 * Keeps a stable {@code ask(...)} entry for commands; delegates to {@link AnswerService}.
 */
public final class TutorEngine
{
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Guide passages sent with every question before the model asks for more. */
    private static final int GUIDE_EVIDENCE = 3;
    /** Knowledge-base documents sent with every question, and returned per tool search. */
    private static final int GAME_FACTS = 3;
    private static final int GAME_FACTS_PER_SEARCH = 5;

    private TutorEngine()
    {
    }

    /**
     * Asks the in-process engine without blocking the caller thread.
     * Loads {@link EngineConfig} on each call so edits to {@code mctutor.properties} apply next ask.
     *
     * <p>Must be called on the client main thread: making sure the modpack knowledge is current
     * may have to read the client's recipe and tag managers first.
     *
     * @param progress told when the model starts a round of lookups; runs on an HTTP worker thread
     * @return a future completed when DeepSeek responds (or fails)
     */
    public static CompletableFuture<AskResponse> ask(
            String question,
            GameContext context,
            ToolLoop.Progress progress)
    {
        Objects.requireNonNull(question, "question");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(progress, "progress");

        EngineConfig config = EngineConfig.load();
        KnowledgeAccess.Snapshot knowledge = currentKnowledge();

        // Mod guides: the best passages go in as evidence, and the model can search for more.
        java.util.List<com.mctutor.client.engine.tool.LlmTool> extra = new java.util.ArrayList<>();
        java.util.List<com.mctutor.client.engine.PromptEvidence> evidence = new java.util.ArrayList<>();
        if (ModGuides.library().size() > 0)
        {
            extra.add(new com.mctutor.client.engine.tool.ModGuideTool(q -> ModGuides.search(q, 4)));
            for (var section : ModGuides.search(question, GUIDE_EVIDENCE))
            {
                evidence.add(new com.mctutor.client.engine.PromptEvidence("guide:" + section.modId(), section.render(700)));
            }
        }
        // Registry and recipe facts for every installed mod, guide or not.
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.level != null)
        {
            try
            {
                var index = com.mctutor.knowledge.ModKnowledgeBase.snapshot(mc.level);
                extra.add(new com.mctutor.client.engine.tool.GameKnowledgeTool(q -> index.search(q, GAME_FACTS_PER_SEARCH)
                        .stream().map(h -> new com.mctutor.client.engine.tool.GameKnowledgeTool.Hit(h.doc().id(), h.doc().text()))
                        .toList()));
                for (var hit : index.search(question, GAME_FACTS))
                {
                    evidence.add(new com.mctutor.client.engine.PromptEvidence("game:" + hit.doc().id(), hit.doc().text()));
                }
            }
            catch (RuntimeException error)
            {
                LOGGER.warn("Answering without the game knowledge base", error);
            }
        }
        AnswerService answerService = new AnswerService(
                new DeepSeekClient(config),
                KnowledgeTools.forIndex(knowledge.index(), extra),
                stateOf(knowledge),
                progress);
        return answerService.answer(question, context, evidence);
    }

    /** Convenience overload for callers that do not surface lookup progress. */
    public static CompletableFuture<AskResponse> ask(String question, GameContext context)
    {
        return ask(question, context, ToolLoop.Progress.NONE);
    }

    /**
     * Never lets a knowledge problem cost the player an answer: without a pack the model simply
     * loses its lookups and the prompt tells it to admit the uncertainty.
     */
    private static KnowledgeAccess.Snapshot currentKnowledge()
    {
        try
        {
            return KnowledgeAccess.ensureCurrent();
        }
        catch (RuntimeException error)
        {
            LOGGER.warn("Answering without modpack knowledge", error);
            return KnowledgeAccess.Snapshot.unavailable();
        }
    }

    private static KnowledgeState stateOf(KnowledgeAccess.Snapshot knowledge)
    {
        if (!knowledge.isAvailable())
        {
            return KnowledgeState.UNAVAILABLE;
        }
        return knowledge.stale() ? KnowledgeState.STALE : KnowledgeState.CURRENT;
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
