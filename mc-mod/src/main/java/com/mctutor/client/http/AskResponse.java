package com.mctutor.client.http;

import java.util.List;

/**
 * POST {@code /ask} response body. Python -> Mod (Json)
 */
public record AskResponse(
        String answer,
        List<String> sources,
        double confidence,
        List<String> next_steps)
{
}
