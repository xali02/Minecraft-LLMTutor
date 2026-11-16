package com.mctutor.client.voice;

import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Client for an OpenAI-compatible {@code POST <base>/audio/transcriptions} endpoint (hosted
 * Whisper, or a local whisper.cpp / faster-whisper server). Sends the WAV as multipart form data
 * and returns the transcript text. No game types, so it is tested against a local mock server.
 */
public final class TranscriptionClient
{
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final String language;

    public TranscriptionClient(String baseUrl, String apiKey, String model, String language)
    {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.model = model;
        this.language = language;
    }

    public CompletableFuture<String> transcribe(byte[] wav)
    {
        String boundary = "mctutor" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        part(body, boundary, "model", model);
        if (language != null && !language.isBlank())
        {
            part(body, boundary, "language", language);
        }
        part(body, boundary, "response_format", "json");
        write(body, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\n"
                + "Content-Type: audio/wav\r\n\r\n");
        body.writeBytes(wav);
        write(body, "\r\n--" + boundary + "--\r\n");
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(baseUrl + "/audio/transcriptions"))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()));
        if (apiKey != null && !apiKey.isBlank())
        {
            request.header("Authorization", "Bearer " + apiKey);
        }
        return http.sendAsync(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)).thenApply(response ->
        {
            if (response.statusCode() / 100 != 2)
            {
                throw new IllegalStateException("speech-to-text HTTP " + response.statusCode() + ": "
                        + response.body().substring(0, Math.min(200, response.body().length())));
            }
            String text = response.body().trim();
            if (text.startsWith("{"))
            {
                var json = JsonParser.parseString(text).getAsJsonObject();
                text = json.has("text") ? json.get("text").getAsString() : "";
            }
            return text.trim();
        });
    }

    private static void part(ByteArrayOutputStream body, String boundary, String name, String value)
    {
        write(body, "--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n");
    }

    private static void write(ByteArrayOutputStream body, String text)
    {
        body.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }
}
