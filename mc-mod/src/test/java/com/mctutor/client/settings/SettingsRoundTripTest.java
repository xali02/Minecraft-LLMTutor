package com.mctutor.client.settings;

import com.mctutor.client.engine.EngineConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsRoundTripTest
{
    @Test
    void engineConfigRoundTrips(@TempDir Path dir) throws Exception
    {
        Path file = dir.resolve("mctutor.properties");
        EngineConfig written = new EngineConfig("test-key-123", "https://example.invalid/v1", "some-model", Duration.ofMillis(12_500));
        written.save(file);
        EngineConfig read = EngineConfig.load(file);
        assertEquals("test-key-123", read.apiKey().orElseThrow());
        assertEquals("https://example.invalid/v1", read.baseUrl());
        assertEquals("some-model", read.model());
        assertEquals(Duration.ofMillis(12_500), read.timeout());
    }

    @Test
    void missingEngineConfigIsCreatedWithDefaults(@TempDir Path dir)
    {
        Path file = dir.resolve("sub").resolve("mctutor.properties");
        EngineConfig read = EngineConfig.load(file);
        assertTrue(read.apiKey().isEmpty());
        assertTrue(file.toFile().exists());
    }

    @Test
    void clientSettingsRoundTrip(@TempDir Path dir) throws Exception
    {
        Path file = dir.resolve("mctutor-client.properties");
        ClientSettings written = new ClientSettings("Alex", "player:Notch", true, true, "http://localhost:8080/v1", "stt-key",
                "whisper-large", "zh", "command", 15);
        written.save(file);
        assertEquals(written, ClientSettings.load(file));
    }

    @Test
    void invalidValuesFallBackToSafeDefaults()
    {
        ClientSettings s = new ClientSettings("  Bob  ", "../../etc/passwd", false, false, " ", null, null, null, "rm -rf", 999);
        assertEquals("Bob", s.companionName());
        assertEquals("steve", s.skin());
        assertEquals("chat", s.voiceRoute());
        assertEquals(30, s.maxRecordSeconds());
        assertEquals("whisper-1", s.sttModel());
    }
}
