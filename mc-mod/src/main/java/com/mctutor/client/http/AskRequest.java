package com.mctutor.client.http;

import com.mctutor.client.context.GameContext;

/**
 * Ask input shape (question + context). Kept for contract alignment; the engine is called in-process.
 */
public record AskRequest(String question, GameContext context, String session_id)
{
}
