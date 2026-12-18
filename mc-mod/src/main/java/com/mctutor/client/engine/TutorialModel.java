package com.mctutor.client.engine;

import com.mctutor.quest.TutorialWriter;

import java.time.Duration;

/**
 * The DeepSeek model as the tutorial pass uses it: JSON answers without reasoning first (a thinking
 * model would spend the token limit on its reasoning and answer nothing), room for a whole chapter's plan,
 * and a longer wait than a chat answer. Free of client classes, so the live trial can run it on
 * the GameTest server.
 */
public final class TutorialModel
{
    /** The most tokens one answer may have: a whole chapter's plan. */
    public static final int MAX_TOKENS = 32000;
    /** The shortest wait for one answer, whatever the configured timeout. */
    public static final Duration MIN_TIMEOUT = Duration.ofMinutes(4);

    private TutorialModel()
    {
    }

    /** The model for {@code config}, or null without an API key. */
    public static TutorialWriter.Llm of(EngineConfig config)
    {
        if (config.apiKey().isEmpty())
        {
            return null;
        }
        Duration timeout = config.timeout().compareTo(MIN_TIMEOUT) < 0 ? MIN_TIMEOUT : config.timeout();
        DeepSeekClient client = new DeepSeekClient(new EngineConfig(config.apiKey().get(), config.baseUrl(), config.model(), timeout),
                MAX_TOKENS, true, false);
        return (system, turns) -> client.chat(system, turns, timeout.plusSeconds(10));
    }
}
