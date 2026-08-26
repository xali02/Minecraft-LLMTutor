package com.mctutor.client.engine;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonSyntaxException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Async client for DeepSeek Chat Completions ({@code POST .../chat/completions}).
 * Port of {@code ai-engine/llm/deepseek.py}; does not build prompts or AskResponse.
 */
public final class DeepSeekClient
{
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);

    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    private final EngineConfig config;
    private final HttpClient httpClient;

    public DeepSeekClient(EngineConfig config)
    {
        this.config = Objects.requireNonNull(config, "config");
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
    }

    /**
     * Calls DeepSeek and returns the assistant message content (trimmed).
     */
    public CompletableFuture<String> generate(List<ChatMessage> messages)
    {
        Objects.requireNonNull(messages, "messages");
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
        String body = GSON.toJson(buildRequestBody(messages));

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

    private JsonObject buildRequestBody(List<ChatMessage> messages)
    {
        JsonObject root = new JsonObject();
        root.addProperty("model", config.model());
        root.addProperty("stream", false);

        JsonArray messageArray = new JsonArray();
        for (ChatMessage message : messages)
        {
            JsonObject item = new JsonObject();
            item.addProperty("role", message.role());
            item.addProperty("content", message.content());
            messageArray.add(item);
        }
        root.add("messages", messageArray);
        return root;
    }

    private static String parseResponse(HttpResponse<String> response)
    {
        int status = response.statusCode();
        String body = response.body();

        if (status < 200 || status >= 300)
        {
            throw new DeepSeekException("DeepSeek returned HTTP " + status);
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
            JsonElement contentElement = message.get("content");
            if (contentElement == null || !contentElement.isJsonPrimitive())
            {
                throw new DeepSeekException("DeepSeek returned an invalid response");
            }
            String content = contentElement.getAsString();
            if (content == null || content.isBlank())
            {
                throw new DeepSeekException("DeepSeek returned an empty answer");
            }
            return content.strip();
        }
        catch (DeepSeekException error)
        {
            throw error;
        }
        catch (JsonSyntaxException | JsonParseException | IllegalStateException | ClassCastException
               | NullPointerException error)
        {
            throw new DeepSeekException("DeepSeek returned an invalid response", error);
        }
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
