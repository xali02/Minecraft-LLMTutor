package com.mctutor.client.voice;

import com.mctutor.client.screen.CompanionSettingsScreen;
import com.mctutor.client.settings.ClientSettings;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.TargetDataLine;
import java.io.ByteArrayOutputStream;

/**
 * Push-to-talk: while the key is held the default microphone is recorded (16 kHz mono 16-bit, up to
 * the configured limit); on release the audio is transcribed and the text is sent to the companion,
 * as conversation ({@code /companion say}) or as a direct instruction ({@code /companion do}).
 * Progress is shown on the action bar.
 */
public final class VoiceInput
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AudioFormat FORMAT = new AudioFormat(16_000f, 16, 1, true, false);

    private static volatile TargetDataLine line;
    private static volatile Thread reader;
    private static ByteArrayOutputStream buffer;

    private VoiceInput()
    {
    }

    public static boolean microphoneAvailable()
    {
        try
        {
            return AudioSystem.isLineSupported(new DataLine.Info(TargetDataLine.class, FORMAT));
        }
        catch (RuntimeException error)
        {
            return false;
        }
    }

    public static boolean recording()
    {
        return line != null;
    }

    public static synchronized void start()
    {
        ClientSettings settings = ClientSettings.load(CompanionSettingsScreen.clientSettingsPath());
        if (!settings.voiceEnabled())
        {
            hint("Voice input is off (MCTutor settings > Voice).");
            return;
        }
        if (line != null)
        {
            return;
        }
        try
        {
            TargetDataLine mic = (TargetDataLine) AudioSystem.getLine(new DataLine.Info(TargetDataLine.class, FORMAT));
            mic.open(FORMAT);
            mic.start();
            line = mic;
            buffer = new ByteArrayOutputStream();
            int maxBytes = settings.maxRecordSeconds() * (int) FORMAT.getSampleRate() * 2;
            ByteArrayOutputStream target = buffer;
            reader = new Thread(() ->
            {
                byte[] chunk = new byte[3200];
                while (mic.isOpen() && target.size() < maxBytes)
                {
                    int n = mic.read(chunk, 0, chunk.length);
                    if (n > 0)
                    {
                        synchronized (target)
                        {
                            target.write(chunk, 0, n);
                        }
                    }
                }
            }, "MCTutor voice capture");
            reader.setDaemon(true);
            reader.start();
            hint("Listening... (release to send)");
        }
        catch (Exception error)
        {
            LOGGER.warn("Microphone unavailable: {}", error.toString());
            hint("No microphone available: " + error.getMessage());
            line = null;
        }
    }

    public static synchronized void stop()
    {
        TargetDataLine mic = line;
        if (mic == null)
        {
            return;
        }
        line = null;
        mic.stop();
        mic.close();
        byte[] pcm;
        synchronized (buffer)
        {
            pcm = buffer.toByteArray();
        }
        if (pcm.length < FORMAT.getSampleRate() * 2 * 0.3)
        {
            hint("Too short; hold the key while you speak.");
            return;
        }
        ClientSettings settings = ClientSettings.load(CompanionSettingsScreen.clientSettingsPath());
        hint(settings.localStt() ? "Transcribing locally..." : "Transcribing...");
        byte[] wav = WavEncoder.encode(pcm, (int) FORMAT.getSampleRate(), 1);
        java.util.concurrent.CompletableFuture<String> text = settings.localStt()
                ? localWhisper(settings).transcribe(wav)
                : new TranscriptionClient(settings.sttBaseUrl(), settings.sttApiKey(), settings.sttModel(), settings.sttLanguage())
                        .transcribe(wav);
        text.whenComplete((transcript, error) -> Minecraft.getInstance().execute(() -> deliver(settings, transcript, error)));
    }

    /** whisper.cpp with the configured program and model; relative paths are under the config folder. */
    public static LocalWhisper localWhisper(ClientSettings settings)
    {
        java.nio.file.Path config = net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get();
        return new LocalWhisper(config.resolve(settings.whisperExe()), config.resolve(settings.whisperModel()), settings.sttLanguage());
    }

    private static void deliver(ClientSettings settings, String text, Throwable error)
    {
        Minecraft mc = Minecraft.getInstance();
        if (error != null)
        {
            LOGGER.warn("Transcription failed: {}", error.toString());
            Throwable root = error.getCause() != null ? error.getCause() : error;
            hint("Speech-to-text failed: " + root.getMessage());
            return;
        }
        String clean = text == null ? "" : text.replaceAll("[\\r\\n]+", " ").trim();
        if (clean.isEmpty())
        {
            hint("Heard nothing.");
            return;
        }
        if (clean.length() > 240)
        {
            clean = clean.substring(0, 240);
        }
        hint("Heard: " + clean);
        if (mc.getConnection() != null)
        {
            mc.getConnection().sendCommand((settings.voiceRoute().equals("command") ? "companion do " : "companion say ") + clean);
        }
    }

    private static void hint(String text)
    {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null)
        {
            mc.player.displayClientMessage(Component.literal("[MCTutor voice] " + text), true);
        }
    }
}
