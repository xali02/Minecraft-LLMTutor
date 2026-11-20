package com.mctutor.client.voice;

import com.mctutor.client.settings.ClientSettings;
import com.mctutor.agent.memory.ChatProtocol;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Local speech-to-text command line and output parsing, the new voice settings, and multi-goal chat replies. */
class LocalWhisperTest
{
    @Test
    void buildsAQuietCommandLine()
    {
        List<String> cmd = LocalWhisper.command(Path.of("w", "whisper-cli.exe"), Path.of("w", "ggml-base.bin"), Path.of("a.wav"), "", 4);
        assertEquals(Path.of("w", "whisper-cli.exe").toString(), cmd.get(0));
        assertEquals("auto", cmd.get(cmd.indexOf("-l") + 1));
        assertTrue(cmd.contains("-nt") && cmd.contains("-np"));
        assertEquals("zh", LocalWhisper.command(Path.of("x"), Path.of("m"), Path.of("a.wav"), " zh ", 1)
                .get(cmd.indexOf("-l") + 1));
    }

    @Test
    void parsesTranscriptAndDropsNoise()
    {
        String out = "\n [BLANK_AUDIO]\n Alex, bring me ten oak logs.\n[00:00:02.000 --> 00:00:04.000]   And follow me.\n";
        assertEquals("Alex, bring me ten oak logs. And follow me.", LocalWhisper.parseOutput(out));
        assertEquals("", LocalWhisper.parseOutput("[BLANK_AUDIO]\n"));
    }

    @Test
    void reportsMissingFiles(@TempDir Path dir)
    {
        List<String> problems = new LocalWhisper(dir.resolve("nope.exe"), dir.resolve("nope.bin"), "").problems();
        assertEquals(2, problems.size());
    }

    @Test
    void voiceSettingsDefaultToLocalAndRoundTrip(@TempDir Path dir) throws Exception
    {
        assertTrue(ClientSettings.defaults().localStt());
        assertEquals(ClientSettings.DEFAULT_WHISPER_MODEL, ClientSettings.defaults().whisperModel());
        ClientSettings api = new ClientSettings("A", "alex", false, true, "", "", "", "", "chat", 10, "api", "bin/w.exe", "m.bin");
        api.save(dir.resolve("c.properties"));
        ClientSettings loaded = ClientSettings.load(dir.resolve("c.properties"));
        assertEquals(api, loaded);
        assertFalse(loaded.localStt());
        assertEquals("local", new ClientSettings("A", "alex", false, true, "", "", "", "", "chat", 10, "bogus", "", "").sttEngine());
    }

    @Test
    void chatRepliesCarrySeveralGoalsInOrder()
    {
        ChatProtocol.Reply reply = ChatProtocol.parse("{\"reply\": \"On it\", \"goals\": [\"collect 10 oak logs\", \"craft a chest\", "
                + "\"collect 10 oak logs\", \"\"], \"now\": true}");
        assertEquals(List.of("collect 10 oak logs", "craft a chest"), reply.goals());
        assertTrue(reply.now());
        ChatProtocol.Reply single = ChatProtocol.parse("{\"reply\": \"ok\", \"goal\": \"follow me\"}");
        assertEquals(List.of("follow me"), single.goals());
        assertFalse(single.now());
        assertEquals("follow me", single.goal());
    }
}
