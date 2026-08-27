package com.mctutor.client.engine.tool;

import com.google.gson.JsonObject;

/**
 * One function the LLM may call to look something up.
 *
 * <p>Name, schema, and behaviour live on the same object so registering a tool means adding
 * one instance, rather than keeping parallel metadata tables in sync.
 *
 * <p><b>Contract implementations must honour</b>
 * <ul>
 *   <li>{@link #execute} never throws. The model routinely produces arguments that do not
 *       match the schema, and letting that propagate would abort the whole answer instead of
 *       giving the model a chance to correct itself. Report the problem as
 *       {@link ToolResult.Status#INVALID_ARGUMENTS}.</li>
 *   <li>{@link #name} is unique within a registry and at most 64 characters, the limit the
 *       chat completions API places on function names.</li>
 *   <li>Implementations are read-only and safe to call off the client main thread, because
 *       the tool loop runs on HTTP worker threads.</li>
 * </ul>
 */
public interface LlmTool
{
    /** Function name the model calls, in {@code snake_case}. */
    String name();

    /**
     * What the model reads when deciding whether to call this. Written for the model, not
     * for developers: it should say when to call the tool, not just what it returns.
     */
    String description();

    /** JSON Schema object describing {@link #execute}'s arguments. */
    JsonObject parametersSchema();

    /**
     * Runs the lookup.
     *
     * @param arguments already-parsed arguments; the caller handles unparseable JSON, so this
     *                  is never {@code null}, but its contents are untrusted
     */
    ToolResult execute(JsonObject arguments);
}
