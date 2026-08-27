package com.mctutor.client.engine.tool;

/**
 * Outcome of one tool call: what the model gets told, and whether it counts as evidence.
 *
 * @param content text handed back as the {@code tool} message content; never blank, because
 *                the model needs something to react to even when the lookup failed
 * @param source  citation id for {@code AskResponse.sources}; {@code null} unless
 *                {@code status} is {@link Status#OK}, so a failed lookup never appears as
 *                a source the answer was based on
 */
public record ToolResult(Status status, String content, String source)
{
    public enum Status
    {
        /** The lookup succeeded and produced usable knowledge. */
        OK,

        /** Arguments were well-formed but the pack holds nothing for them. */
        NOT_FOUND,

        /**
         * Arguments were missing, malformed, or of the wrong type. Tracked separately from
         * {@link #NOT_FOUND} because it is the signal that the model is inventing arguments.
         */
        INVALID_ARGUMENTS,

        /**
         * The tool broke its no-throw contract. A bug on our side rather than a bad question,
         * so it is worth spotting in logs, but the model is still told so it can answer without
         * this lookup.
         */
        FAILED
    }

    public ToolResult
    {
        if (status == null)
        {
            throw new IllegalArgumentException("status must not be null");
        }
        if (content == null || content.isBlank())
        {
            throw new IllegalArgumentException("content must not be blank");
        }
        if (status == Status.OK && (source == null || source.isBlank()))
        {
            throw new IllegalArgumentException("OK results must carry a source");
        }
        if (status != Status.OK && source != null)
        {
            throw new IllegalArgumentException("only OK results may carry a source");
        }
    }

    public static ToolResult ok(String source, String content)
    {
        return new ToolResult(Status.OK, content, source);
    }

    public static ToolResult notFound(String content)
    {
        return new ToolResult(Status.NOT_FOUND, content, null);
    }

    public static ToolResult invalidArguments(String content)
    {
        return new ToolResult(Status.INVALID_ARGUMENTS, content, null);
    }

    public static ToolResult failed(String content)
    {
        return new ToolResult(Status.FAILED, content, null);
    }

    public boolean isEvidence()
    {
        return status == Status.OK;
    }
}
