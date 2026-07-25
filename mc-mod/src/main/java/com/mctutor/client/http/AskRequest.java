package com.mctutor.client.http;

import com.mctutor.client.context.GameContext;

/**
 * POST {@code /ask} request body. Mod -> Python (Json)
 */
public record AskRequest(String question, GameContext context, String session_id)
{
}
