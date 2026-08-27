package com.mctutor.client.engine;

import com.mctutor.client.engine.tool.ToolCall;

import java.util.List;
import java.util.Optional;

/**
 * What the model produced in one round: an answer, or a batch of tool calls it wants executed
 * before it is willing to answer.
 *
 * <p>The model may request several tools in one turn, so callers must run all of them and reply
 * with one {@code tool} message each before the next round.
 *
 * @param content   answer text; blank when the model only asked for tools
 * @param toolCalls requested calls, in the order the model listed them
 */
public record LlmTurn(String content, List<ToolCall> toolCalls)
{
    public LlmTurn
    {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        if ((content == null || content.isBlank()) && toolCalls.isEmpty())
        {
            throw new IllegalArgumentException("a turn must carry content or tool calls");
        }
    }

    public boolean wantsTools()
    {
        return !toolCalls.isEmpty();
    }

    /** @return the answer text, or empty when the model only asked for tools */
    public Optional<String> answer()
    {
        return content == null || content.isBlank()
                ? Optional.empty()
                : Optional.of(content.strip());
    }
}
