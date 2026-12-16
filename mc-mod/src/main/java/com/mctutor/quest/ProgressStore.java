package com.mctutor.quest;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/**
 * Progress files, one per world and player: {@code <dir>/<world>/<player>.json}, normally under
 * {@code config/mctutor/progress/}. The JSON is {@code {"completed": {"<quest id>": <epoch ms>}, "tasks": {"<quest id>": {"<task id>": <epoch ms>}}}}.
 */
public final class ProgressStore
{
    private final Path dir;

    public ProgressStore(Path dir)
    {
        this.dir = dir;
    }

    public Path fileFor(String worldKey, String playerKey)
    {
        return dir.resolve(safe(worldKey)).resolve(safe(playerKey) + ".json");
    }

    public QuestProgress load(String worldKey, String playerKey) throws IOException
    {
        QuestProgress progress = new QuestProgress();
        Path file = fileFor(worldKey, playerKey);
        if (!Files.isRegularFile(file))
        {
            return progress;
        }
        JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
        if (root.has("completed"))
        {
            for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("completed").entrySet())
            {
                progress.complete(entry.getKey(), entry.getValue().getAsLong());
            }
        }
        if (root.has("tasks"))
        {
            for (Map.Entry<String, JsonElement> quest : root.getAsJsonObject("tasks").entrySet())
            {
                for (Map.Entry<String, JsonElement> task : quest.getValue().getAsJsonObject().entrySet())
                {
                    progress.completeTask(quest.getKey(), task.getKey(), task.getValue().getAsLong());
                }
            }
        }
        return progress;
    }

    public void save(String worldKey, String playerKey, QuestProgress progress) throws IOException
    {
        JsonObject completed = new JsonObject();
        progress.completed().entrySet().stream().sorted(Map.Entry.comparingByValue())
                .forEach(e -> completed.addProperty(e.getKey(), e.getValue()));
        JsonObject root = new JsonObject();
        root.add("completed", completed);
        JsonObject tasks = new JsonObject();
        progress.tasks().forEach((quest, done) ->
        {
            JsonObject entry = new JsonObject();
            done.entrySet().stream().sorted(Map.Entry.comparingByValue())
                    .forEach(e -> entry.addProperty(e.getKey(), e.getValue()));
            tasks.add(quest, entry);
        });
        if (tasks.size() > 0)
        {
            root.add("tasks", tasks);
        }
        QuestJson.writeAtomically(fileFor(worldKey, playerKey), QuestJson.toJson(root));
    }

    /** A file-name-safe form of a world name, server address or player id. */
    static String safe(String key)
    {
        String cleaned = (key == null ? "" : key).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]+", "_");
        return cleaned.isBlank() ? "default" : cleaned;
    }
}
