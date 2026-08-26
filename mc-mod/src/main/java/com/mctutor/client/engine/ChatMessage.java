package com.mctutor.client.engine;

/**
 * One chat turn for DeepSeek / OpenAI-compatible Chat Completions.
 *
 * @param role    {@code system}, {@code user}, or {@code assistant}
 * @param content message text
 */
public record ChatMessage(String role, String content)
{
}
