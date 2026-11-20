package com.mctutor.client.engine;

import java.util.List;

/**
 * Structured answer from the in-process AI engine (formerly the Python {@code /ask} response).
 */
public record AskResponse(
        String answer,
        List<String> sources,
        double confidence,
        List<String> next_steps)
{
}
