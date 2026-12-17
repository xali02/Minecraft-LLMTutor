package com.mctutor.client.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mctutor.client.engine.tool.LlmTool;
import com.mctutor.client.engine.tool.ToolCall;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Async client for DeepSeek Chat Completions ({@code POST .../chat/completions}).
 * Does not build prompts or {@link com.mctutor.client.engine.AskResponse}.
 */
public final class DeepSeekClient
{
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    private final EngineConfig config;
    private final int maxTokens;
    private final boolean jsonAnswers;
    private final boolean thinking;
    private final HttpClient httpClient;

    public DeepSeekClient(EngineConfig config)
    {
        this(config, 0, false, true);
    }

    /**
     * @param maxTokens   the most tokens an answer may have; 0 for the API's default. A thinking
     *                    model's reasoning counts towards it.
     * @param jsonAnswers ask for a JSON object answer ({@code response_format: json_object}); the
     *                    prompt must then mention JSON
     * @param thinking    false to ask the model to answer without reasoning first
     *                    ({@code thinking: disabled}); true leaves the model's default
     */
    public DeepSeekClient(EngineConfig config, int maxTokens, boolean jsonAnswers, boolean thinking)
    {
        this.config = Objects.requireNonNull(config, "config");
        this.maxTokens = maxTokens;
        this.jsonAnswers = jsonAnswers;
        this.thinking = thinking;
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
    }

    /**
     * Runs one round of the conversation.
     *
     * <p>An empty {@code tools} list omits the tool definitions from the request entirely, which
     * is how the caller forces a final answer once the budget is spent: cheaper than sending the
     * definitions alongside {@code tool_choice: "none"}, and it leaves the model no opening to
     * ask for a tool it cannot have.
     *
     * @param messages full history, including any earlier tool requests and results
     * @param tools    tools the model may call this round; empty to demand a direct answer
     */
    public CompletableFuture<LlmTurn> complete(List<ChatMessage> messages, List<LlmTool> tools)
    {
        Objects.requireNonNull(messages, "messages");
        Objects.requireNonNull(tools, "tools");
        if (messages.isEmpty())
        {
            return CompletableFuture.failedFuture(
                    new DeepSeekException("messages must not be empty"));
        }

        String apiKey = config.apiKey().orElse(null);
        if (apiKey == null)
        {
            return CompletableFuture.failedFuture(
                    new DeepSeekException(
                            "deepseek.api_key is not configured in " + EngineConfig.configPath()));
        }

        URI uri = URI.create(trimTrailingSlash(config.baseUrl()) + "/chat/completions");
        String body = GSON.toJson(buildRequestBody(messages, tools));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(config.timeout())
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        return httpClient
                .sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(DeepSeekClient::parseResponse)
                .exceptionally(error -> {
                    throw unwrapAndMap(error);
                });
    }

    /**
     * One answer to a plain conversation without tools: the system prompt, then user and assistant
     * turns alternating, a user turn first. Waits at most {@code wait}.
     */
    public String chat(String system, List<String> turns, java.time.Duration wait) throws Exception
    {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(system));
        for (int i = 0; i < turns.size(); i++)
        {
            messages.add(i % 2 == 0 ? ChatMessage.user(turns.get(i)) : ChatMessage.assistant(turns.get(i)));
        }
        return complete(messages, List.of()).get(wait.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)
                .answer().orElse("");
    }

    JsonObject buildRequestBody(List<ChatMessage> messages, List<LlmTool> tools)
    {
        JsonObject root = new JsonObject();
        root.addProperty("model", config.model());
        root.addProperty("stream", false);
        if (maxTokens > 0)
        {
            root.addProperty("max_tokens", maxTokens);
        }
        if (!thinking)
        {
            JsonObject off = new JsonObject();
            off.addProperty("type", "disabled");
            root.add("thinking", off);
        }
        if (jsonAnswers)
        {
            JsonObject format = new JsonObject();
            format.addProperty("type", "json_object");
            root.add("response_format", format);
        }

        JsonArray messageArray = new JsonArray();
        for (ChatMessage message : messages)
        {
            messageArray.add(serializeMessage(message));
        }
        root.add("messages", messageArray);

        if (!tools.isEmpty())
        {
            root.add("tools", serializeTools(tools));
            root.addProperty("tool_choice", "auto");
        }
        return root;
    }

    private static JsonObject serializeMessage(ChatMessage message)
    {
        JsonObject item = new JsonObject();
        item.addProperty("role", message.role());
        item.addProperty("content", message.content());
        if (message.toolCallId() != null)
        {
            item.addProperty("tool_call_id", message.toolCallId());
        }
        if (!message.toolCalls().isEmpty())
        {
            JsonArray calls = new JsonArray();
            for (ToolCall call : message.toolCalls())
            {
                JsonObject function = new JsonObject();
                function.addProperty("name", call.name());
                function.addProperty("arguments", call.rawArguments());

                JsonObject entry = new JsonObject();
                entry.addProperty("id", call.id());
                entry.addProperty("type", "function");
                entry.add("function", function);
                calls.add(entry);
            }
            item.add("tool_calls", calls);
        }
        return item;
    }

    private static JsonArray serializeTools(List<LlmTool> tools)
    {
        JsonArray array = new JsonArray();
        for (LlmTool tool : tools)
        {
            JsonObject function = new JsonObject();
            function.addProperty("name", tool.name());
            function.addProperty("description", tool.description());
            function.add("parameters", tool.parametersSchema());

            JsonObject entry = new JsonObject();
            entry.addProperty("type", "function");
            entry.add("function", function);
            array.add(entry);
        }
        return array;
    }

    /** ": <message>" from an error body ({@code {"error": {"message": ...}}}), or nothing. */
    static String errorMessage(String body)
    {
        try
        {
            JsonObject root = com.google.gson.JsonParser.parseString(body == null ? "" : body).getAsJsonObject();
            JsonElement error = root.get("error");
            JsonElement message = error != null && error.isJsonObject() ? error.getAsJsonObject().get("message") : null;
            if (message != null && message.isJsonPrimitive())
            {
                String text = message.getAsString().strip();
                return ": " + (text.length() > 200 ? text.substring(0, 200) : text);
            }
        }
        catch (RuntimeException ignored)
        {
            // not JSON: the status says enough
        }
        return "";
    }

    private static LlmTurn parseResponse(HttpResponse<String> response)
    {
        return parseBody(response.statusCode(), response.body());
    }

    /** The turn in a response with {@code status} and {@code body}. */
    static LlmTurn parseBody(int status, String body)
    {
        if (status < 200 || status >= 300)
        {
            throw new DeepSeekException("DeepSeek returned HTTP " + status + errorMessage(body));
        }

        try
        {
            JsonObject root = GSON.fromJson(body, JsonObject.class);
            if (root == null)
            {
                throw new DeepSeekException("DeepSeek returned an invalid response");
            }
            JsonArray choices = root.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty())
            {
                throw new DeepSeekException("DeepSeek returned an invalid response");
            }
            JsonObject first = choices.get(0).getAsJsonObject();
            JsonObject message = first.getAsJsonObject("message");
            if (message == null)
            {
                throw new DeepSeekException("DeepSeek returned an invalid response");
            }

            String content = optString(message, "content");
            List<ToolCall> toolCalls = parseToolCalls(message.getAsJsonArray("tool_calls"));

            // Blank content is legitimate when the model asked for tools instead of answering.
            if ((content == null || content.isBlank()) && toolCalls.isEmpty())
            {
                // "length" here usually means a thinking model spent max_tokens on its reasoning.
                String reason = optString(first, "finish_reason");
                throw new DeepSeekException("DeepSeek returned an empty answer"
                        + (reason == null || reason.isBlank() ? "" : " (finish_reason: " + reason + ")"));
            }
            return new LlmTurn(content, toolCalls);
        }
        catch (DeepSeekException error)
        {
            throw error;
        }
        catch (JsonParseException | IllegalStateException | ClassCastException | NullPointerException error)
        {
            throw new DeepSeekException("DeepSeek returned an invalid response", error);
        }
    }

    /**
     * Skips entries missing an id or a function name rather than failing the round: a partially
     * malformed batch still leaves the usable calls, and the model can recover from the rest.
     */
    private static List<ToolCall> parseToolCalls(JsonArray toolCalls)
    {
        if (toolCalls == null || toolCalls.isEmpty())
        {
            return List.of();
        }
        List<ToolCall> parsed = new ArrayList<>(toolCalls.size());
        for (JsonElement element : toolCalls)
        {
            if (!element.isJsonObject())
            {
                continue;
            }
            JsonObject call = element.getAsJsonObject();
            JsonObject function = call.getAsJsonObject("function");
            if (function == null)
            {
                continue;
            }
            String id = optString(call, "id");
            String name = optString(function, "name");
            if (id == null || id.isBlank() || name == null || name.isBlank())
            {
                continue;
            }
            parsed.add(new ToolCall(id, name, optString(function, "arguments")));
        }
        return List.copyOf(parsed);
    }

    private static String optString(JsonObject owner, String key)
    {
        JsonElement element = owner.get(key);
        if (element == null || !element.isJsonPrimitive())
        {
            return null;
        }
        return element.getAsString();
    }

    private static DeepSeekException unwrapAndMap(Throwable error)
    {
        Throwable cause = error;
        if (cause.getCause() != null)
        {
            cause = cause.getCause();
        }
        if (cause instanceof DeepSeekException deepSeekException)
        {
            return deepSeekException;
        }
        if (cause instanceof HttpTimeoutException)
        {
            return new DeepSeekException("DeepSeek request timed out", cause);
        }
        return new DeepSeekException("DeepSeek request failed: " + cause.getMessage(), cause);
    }

    private static String trimTrailingSlash(String baseUrl)
    {
        if (baseUrl.endsWith("/"))
        {
            return baseUrl.substring(0, baseUrl.length() - 1);
        }
        return baseUrl;
    }
}
