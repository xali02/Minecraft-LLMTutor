package com.mctutor.client.voice;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VoiceTest
{
    @Test
    void wavHeaderDescribesSixteenBitMonoPcm()
    {
        byte[] pcm = new byte[32_000];
        byte[] wav = WavEncoder.encode(pcm, 16_000, 1);
        ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals("RIFF", new String(wav, 0, 4, StandardCharsets.US_ASCII));
        assertEquals(36 + pcm.length, b.getInt(4));
        assertEquals("WAVE", new String(wav, 8, 4, StandardCharsets.US_ASCII));
        assertEquals(1, b.getShort(20));
        assertEquals(1, b.getShort(22));
        assertEquals(16_000, b.getInt(24));
        assertEquals(32_000, b.getInt(28));
        assertEquals(16, b.getShort(34));
        assertEquals("data", new String(wav, 36, 4, StandardCharsets.US_ASCII));
        assertEquals(pcm.length, b.getInt(40));
        assertEquals(44 + pcm.length, wav.length);
    }

    @Test
    void sendsMultipartRequestAndReadsTranscript() throws Exception
    {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        AtomicReference<String> auth = new AtomicReference<>();
        AtomicReference<String> body = new AtomicReference<>();
        AtomicReference<String> type = new AtomicReference<>();
        server.createContext("/v1/audio/transcriptions", exchange ->
        {
            auth.set(exchange.getRequestHeaders().getFirst("Authorization"));
            type.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1));
            byte[] reply = "{\"text\": \" collect ten oak logs \"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.start();
        try
        {
            String base = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/";
            byte[] wav = WavEncoder.encode(new byte[]{1, 2, 3, 4}, 16_000, 1);
            String text = new TranscriptionClient(base, "test-stt-key", "whisper-1", "en").transcribe(wav).join();
            assertEquals("collect ten oak logs", text);
            assertEquals("Bearer test-stt-key", auth.get());
            assertTrue(type.get().startsWith("multipart/form-data; boundary="));
            assertTrue(body.get().contains("name=\"model\"\r\n\r\nwhisper-1\r\n"));
            assertTrue(body.get().contains("name=\"language\"\r\n\r\nen\r\n"));
            assertTrue(body.get().contains("filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\nRIFF"));
        }
        finally
        {
            server.stop(0);
        }
    }

    @Test
    void httpErrorsSurfaceAsFailures() throws Exception
    {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/audio/transcriptions", exchange ->
        {
            byte[] reply = "{\"error\": \"bad key\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(401, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.start();
        try
        {
            var future = new TranscriptionClient("http://127.0.0.1:" + server.getAddress().getPort(), "", "whisper-1", "")
                    .transcribe(WavEncoder.encode(new byte[2], 16_000, 1));
            Exception error = assertThrows(Exception.class, future::join);
            assertTrue(error.getMessage().contains("401"), error.getMessage());
        }
        finally
        {
            server.stop(0);
        }
    }
}
