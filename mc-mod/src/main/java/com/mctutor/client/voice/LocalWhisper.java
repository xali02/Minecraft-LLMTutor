package com.mctutor.client.voice;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Offline speech-to-text: runs the whisper.cpp command-line program ({@code whisper-cli}) on this
 * computer with a local ggml model, so no audio leaves the machine and no API key is needed. The
 * WAV goes to a temporary file, the transcript is read from standard output. No game types, so the
 * command line and output parsing are unit tested.
 */
public final class LocalWhisper
{
    /** A transcription that takes longer than this is abandoned. */
    public static final int TIMEOUT_SECONDS = 60;
    private static final Pattern TIMESTAMP = Pattern.compile("^\\[[0-9:.]+ --> [0-9:.]+]\\s*");
    private static final Pattern NON_SPEECH = Pattern.compile("\\[(BLANK_AUDIO|MUSIC|NOISE|SILENCE|INAUDIBLE)]|\\((?:music|noise|silence)\\)",
            Pattern.CASE_INSENSITIVE);

    private final Path executable;
    private final Path model;
    private final String language;
    private final int threads;

    public LocalWhisper(Path executable, Path model, String language)
    {
        this(executable, model, language, Math.max(1, Math.min(8, Runtime.getRuntime().availableProcessors() - 1)));
    }

    public LocalWhisper(Path executable, Path model, String language, int threads)
    {
        this.executable = executable;
        this.model = model;
        this.language = language;
        this.threads = threads;
    }

    /** Problems that make a run pointless (missing program or model), or empty when ready. */
    public List<String> problems()
    {
        List<String> out = new ArrayList<>();
        if (!Files.isRegularFile(executable))
        {
            out.add("whisper.cpp program not found at " + executable);
        }
        if (!Files.isRegularFile(model))
        {
            out.add("whisper model not found at " + model);
        }
        return out;
    }

    /** The whisper-cli command line: no timestamps, no progress output, language or auto-detect. */
    public static List<String> command(Path executable, Path model, Path wav, String language, int threads)
    {
        return List.of(executable.toString(), "-m", model.toString(), "-f", wav.toString(),
                "-l", language == null || language.isBlank() ? "auto" : language.trim(),
                "-t", Integer.toString(Math.max(1, threads)), "-nt", "-np");
    }

    /** The transcript from whisper-cli's standard output: lines joined, timestamps and non-speech markers removed. */
    public static String parseOutput(String stdout)
    {
        StringBuilder out = new StringBuilder();
        for (String raw : stdout.split("\\R"))
        {
            String line = NON_SPEECH.matcher(TIMESTAMP.matcher(raw.trim()).replaceFirst("")).replaceAll("").trim();
            if (line.isEmpty() || line.startsWith("whisper_") || line.startsWith("main:") || line.startsWith("system_info"))
            {
                continue;
            }
            if (!out.isEmpty())
            {
                out.append(' ');
            }
            out.append(line);
        }
        return out.toString().replaceAll("\\s+", " ").trim();
    }

    /** Transcribes a 16 kHz mono WAV off the calling thread. */
    public CompletableFuture<String> transcribe(byte[] wav)
    {
        CompletableFuture<String> result = new CompletableFuture<>();
        Thread worker = new Thread(() ->
        {
            try
            {
                result.complete(run(wav));
            }
            catch (Exception error)
            {
                result.completeExceptionally(error);
            }
        }, "MCTutor local whisper");
        worker.setDaemon(true);
        worker.start();
        return result;
    }

    private String run(byte[] wav) throws IOException, InterruptedException
    {
        List<String> problems = problems();
        if (!problems.isEmpty())
        {
            throw new IllegalStateException(String.join("; ", problems) + " (run scripts/setup-whisper.ps1 or set the paths "
                    + "on the Voice settings page)");
        }
        Path audio = Files.createTempFile("mctutor-speech", ".wav");
        Path errors = Files.createTempFile("mctutor-whisper", ".log");
        try
        {
            Files.write(audio, wav);
            Process process = new ProcessBuilder(command(executable, model, audio, language, threads))
                    .redirectError(errors.toFile())
                    .start();
            process.getOutputStream().close();
            String stdout;
            try (InputStream in = process.getInputStream())
            {
                stdout = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS))
            {
                process.destroyForcibly();
                throw new IllegalStateException("whisper.cpp took longer than " + TIMEOUT_SECONDS + "s");
            }
            if (process.exitValue() != 0)
            {
                String log = Files.readString(errors, StandardCharsets.UTF_8).trim();
                String tail = log.length() > 200 ? log.substring(log.length() - 200) : log;
                throw new IllegalStateException("whisper.cpp exited with " + process.exitValue() + (tail.isEmpty() ? "" : ": " + tail));
            }
            return parseOutput(stdout);
        }
        finally
        {
            Files.deleteIfExists(audio);
            Files.deleteIfExists(errors);
        }
    }
}
