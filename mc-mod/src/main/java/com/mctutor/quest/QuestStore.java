package com.mctutor.quest;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.Optional;
import java.util.stream.Stream;

/** Quest graphs on disk: {@code <dir>/<fingerprint>.json}, normally {@code config/mctutor/quests/}. */
public final class QuestStore
{
    private final Path dir;

    public QuestStore(Path dir)
    {
        this.dir = dir;
    }

    public Path dir()
    {
        return dir;
    }

    public Path fileFor(String fingerprint)
    {
        return dir.resolve(fingerprint + ".json");
    }

    public void save(QuestGraph graph) throws IOException
    {
        QuestJson.writeAtomically(fileFor(graph.fingerprint()), QuestJson.toJson(graph));
    }

    public Optional<QuestGraph> load(String fingerprint) throws IOException
    {
        Path file = fileFor(fingerprint);
        if (!Files.isRegularFile(file))
        {
            return Optional.empty();
        }
        return Optional.of(QuestJson.graphFromJson(Files.readString(file, StandardCharsets.UTF_8)));
    }

    /** The most recently written graph of any fingerprint: the base for an incremental rebuild. */
    public Optional<QuestGraph> latest() throws IOException
    {
        if (!Files.isDirectory(dir))
        {
            return Optional.empty();
        }
        Optional<Path> newest;
        try (Stream<Path> files = Files.list(dir))
        {
            newest = files.filter(p -> p.getFileName().toString().endsWith(".json"))
                    .max(Comparator.comparing(QuestStore::modified));
        }
        if (newest.isEmpty())
        {
            return Optional.empty();
        }
        return Optional.of(QuestJson.graphFromJson(Files.readString(newest.get(), StandardCharsets.UTF_8)));
    }

    private static FileTime modified(Path file)
    {
        try
        {
            return Files.getLastModifiedTime(file);
        }
        catch (IOException error)
        {
            return FileTime.fromMillis(0);
        }
    }
}
