package com.mctutor.client.http;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mctutor.client.context.GameContext;

import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Async HTTP client for the local Python AI Engine ({@code POST /ask}).
 * Network layer: receives POJOs, returns parsed responses; no game-state collection.
 */
public final class AiEngineClient{      // Initilization
    private static final URI ASK_URI = URI.create("http://127.0.0.1:8000/ask");
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            .build();

    private static final Gson GSON = new GsonBuilder()
            .disableHtmlEscaping()
            .create();

    private AiEngineClient()
    {
    }

    /**
     * Sends the question and context to the AI Engine without blocking the caller thread.
     *
     * @return a future completed on an HTTP worker thread when the response arrives
     */
    public static CompletableFuture<AskResponse> ask(String question, GameContext context){     // Async
        Objects.requireNonNull(question, "question");
        Objects.requireNonNull(context, "context");

        AskRequest payload = new AskRequest(question, context, "");     // POJO -> JSON
        String body = GSON.toJson(payload);

        HttpRequest request = HttpRequest.newBuilder()      // HTTP POST Request
                .uri(ASK_URI)
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json; charset=utf-8")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();

        return HTTP_CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(AiEngineClient::parseResponse);
    }

    private static AskResponse parseResponse(HttpResponse<String> response){
        int status = response.statusCode();
        String body = response.body();
        
        // Verify HTTP Status Code
        if (status < 200 || status >= 300){     
            throw new AiEngineException("HTTP " + status + ": " + body);
        }
        
        // Verify JSON Body
        AskResponse parsed = GSON.fromJson(body, AskResponse.class);
        if (parsed == null || parsed.answer() == null){
            throw new AiEngineException("Invalid response body: " + body);
        }
        return parsed;
    }

    public static String friendlyError(Throwable error){       // In-game feedback
        Throwable cause = error;
        if (cause.getCause() != null){
            cause = cause.getCause();
        }

        if (cause instanceof ConnectException){
            return "AI Engine not reachable at 127.0.0.1:8000. Start the Python service first.";
        }

        String message = cause.getMessage();
        return message != null ? message : "Unknown error while contacting AI Engine.";
    }
}
