package com.mctutor.quest;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** JSON form of quest graphs and progress files. */
public final class QuestJson
{
    static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private QuestJson()
    {
    }

    public static String toJson(Object value)
    {
        return GSON.toJson(value);
    }

    public static QuestGraph graphFromJson(String json)
    {
        QuestGraph graph = GSON.fromJson(json, QuestGraph.class);
        if (graph == null)
        {
            throw new JsonParseException("empty quest graph");
        }
        return normalize(graph);
    }

    /** Missing fields arrive as {@code null}; pass every record through its constructor so defaults apply. */
    private static QuestGraph normalize(QuestGraph graph)
    {
        List<Chapter> chapters = new ArrayList<>();
        for (Chapter c : graph.chapters())
        {
            List<Quest> quests = new ArrayList<>();
            for (Quest q : c.quests())
            {
                quests.add(new Quest(q.id(), q.title(), q.description(), q.icon(), q.kind(), q.target(),
                        q.prerequisites(), q.sources(), q.role(), q.tasks(), q.pattern()));
            }
            chapters.add(new Chapter(c.modId(), c.title(), c.summary(), c.icon(), c.position(), quests, c.author(),
                    c.sections()));
        }
        List<ModEdge> edges = new ArrayList<>();
        for (ModEdge e : graph.modEdges())
        {
            if (e.from() != null && e.to() != null && e.kind() != null)
            {
                edges.add(e);
            }
        }
        List<QuestLink> links = new ArrayList<>();
        for (QuestLink l : graph.questLinks())
        {
            if (l != null && l.quest() != null && l.needs() != null)
            {
                links.add(new QuestLink(l.quest(), l.needs(), l.reason()));
            }
        }
        return new QuestGraph(graph.fingerprint(), graph.generatedAt(), graph.mods(), chapters, edges, links);
    }

    /** Writes through a temporary file so a crash never leaves half a file behind. */
    static void writeAtomically(Path file, String content) throws IOException
    {
        Files.createDirectories(file.getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(tmp, content, StandardCharsets.UTF_8);
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
}
