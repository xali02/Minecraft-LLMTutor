package com.mctutor.client.engine;

import com.mctutor.client.engine.tool.ToolCall;

import java.util.List;
import java.util.Set;

/**
 * One chat turn for DeepSeek / OpenAI-compatible Chat Completions.
 *
 * <p>Covers all four turn shapes the tool-calling protocol uses, because every round has to
 * replay the earlier turns verbatim: plain {@code system}/{@code user}/{@code assistant} turns,
 * an {@code assistant} turn that requests tool calls instead of answering, and a {@code tool}
 * turn carrying one result.
 *
 * <p>Prefer the static factories over the canonical constructor; they are the combinations the
 * API actually accepts.
 *
 * @param role       {@code system}, {@code user}, {@code assistant}, or {@code tool}
 * @param content    message text, never null; blank only on an assistant turn requesting tools
 * @param toolCalls  tools the assistant asked for; empty for every other role
 * @param toolCallId which request this result answers; set only on a {@code tool} turn
 */
public record ChatMessage(String role, String content, List<ToolCall> toolCalls, String toolCallId)
{
    public static final String ROLE_SYSTEM = "system";
    public static final String ROLE_USER = "user";
    public static final String ROLE_ASSISTANT = "assistant";
    public static final String ROLE_TOOL = "tool";

    private static final Set<String> ROLES =
            Set.of(ROLE_SYSTEM, ROLE_USER, ROLE_ASSISTANT, ROLE_TOOL);

    public ChatMessage
    {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
        content = content == null ? "" : content;

        if (!ROLES.contains(role))
        {
            throw new IllegalArgumentException("unsupported role: " + role);
        }
        boolean isToolTurn = ROLE_TOOL.equals(role);
        if (isToolTurn && toolCallId == null)
        {
            throw new IllegalArgumentException("a tool turn requires a toolCallId");
        }
        if (!isToolTurn && toolCallId != null)
        {
            throw new IllegalArgumentException("only a tool turn may carry a toolCallId");
        }
        if (!toolCalls.isEmpty() && !ROLE_ASSISTANT.equals(role))
        {
            throw new IllegalArgumentException("only assistant turns may request tool calls");
        }
        if (content.isBlank() && toolCalls.isEmpty())
        {
            throw new IllegalArgumentException("content must not be blank unless tools are requested");
        }
    }

    /** Convenience for the three roles that carry nothing but text. */
    public ChatMessage(String role, String content)
    {
        this(role, content, List.of(), null);
    }

    public static ChatMessage system(String content)
    {
        return new ChatMessage(ROLE_SYSTEM, content);
    }

    public static ChatMessage user(String content)
    {
        return new ChatMessage(ROLE_USER, content);
    }

    public static ChatMessage assistant(String content)
    {
        return new ChatMessage(ROLE_ASSISTANT, content);
    }

    /** The assistant turn to replay when the model asked for tools rather than answering. */
    public static ChatMessage toolRequest(String content, List<ToolCall> toolCalls)
    {
        if (toolCalls == null || toolCalls.isEmpty())
        {
            throw new IllegalArgumentException("toolCalls must not be empty");
        }
        return new ChatMessage(ROLE_ASSISTANT, content, toolCalls, null);
    }

    /** The result of one requested call, tied back to it by {@code toolCallId}. */
    public static ChatMessage toolResult(String toolCallId, String content)
    {
        return new ChatMessage(ROLE_TOOL, content, List.of(), toolCallId);
    }
}
