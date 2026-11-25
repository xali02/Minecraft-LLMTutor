package com.mctutor.client.quest;

import com.mctutor.client.engine.ChatMessage;
import com.mctutor.client.engine.DeepSeekClient;
import com.mctutor.client.engine.EngineConfig;
import com.mctutor.knowledge.ModKnowledgeBase;
import com.mctutor.knowledge.guide.GuideSection;
import com.mctutor.knowledge.guide.ModGuides;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.ChapterWriter;
import com.mctutor.quest.LivePackInputs;
import com.mctutor.quest.LiveRegistry;
import com.mctutor.quest.MilestoneRanker;
import com.mctutor.quest.PackInputs;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.SkeletonBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Runs the LLM writing pass over skeleton chapters in the background, one mod at a time (one
 * model call per section), saving
 * after each so a large pack is written across sessions while the player plays. Skipped
 * without an API key; chapters stay as the skeleton built them.
 */
public final class QuestWriter
{
    private static final Logger LOGGER = LogUtils.getLogger();
    static final int GUIDE_PASSAGES = 4;
    static final int GUIDE_CHARS = 600;
    static final int FACT_CHARS = 360;
    private static volatile boolean running;

    private QuestWriter()
    {
    }

    /** Writes every chapter of {@code graph} that is still a skeleton. */
    static void writePending(QuestGraph graph)
    {
        List<String> pending = graph.chapters().stream().filter(c -> Chapter.SKELETON.equals(c.author()))
                .map(Chapter::modId).toList();
        write(graph, pending);
    }

    /** Writes the chapters of {@code mods} (main thread). */
    static void write(QuestGraph graph, Collection<String> mods)
    {
        if (running || mods.isEmpty() || EngineConfig.load().apiKey().isEmpty())
        {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getConnection() == null)
        {
            return;
        }
        PackInputs inputs = LivePackInputs.collect(mc.level, mc.getConnection().levels(), QuestClient.advancements(mc));
        SkeletonBuilder builder = new SkeletonBuilder(inputs, LivePackInputs.guides(), LivePackInputs.tutorials());
        LiveRegistry registry = LiveRegistry.of(inputs);
        Map<String, Job> jobs = new LinkedHashMap<>();
        for (String modId : mods)
        {
            // A chapter that follows a tutorial keeps its quests and the tutorial's words.
            graph.chapter(modId).filter(c -> Chapter.SKELETON.equals(c.author()) && builder.tutorial(modId) == null).ifPresent(chapter ->
                    jobs.put(modId, new Job(chapter, builder.candidates(modId), knowledge(mc, chapter, builder.candidates(modId), builder))));
        }
        if (jobs.isEmpty())
        {
            return;
        }
        running = true;
        Object token = new Object();
        QuestToast toast = QuestToast.progress(token, "Writing tutorial: 0/" + jobs.size() + " mods");
        mc.getToasts().addToast(toast);
        DeepSeekClient client = new DeepSeekClient(EngineConfig.load());
        QuestClient.worker().execute(() ->
        {
            int done = 0;
            int accepted = 0;
            for (Job job : jobs.values())
            {
                ChapterWriter.Result result = ChapterWriter.write(job.skeleton(), job.candidates(), job.knowledge(), registry,
                        (system, turns) -> complete(client, system, turns));
                done++;
                if (result.accepted())
                {
                    accepted++;
                    Chapter written = result.chapter();
                    mc.execute(() -> QuestClient.graph().ifPresent(current ->
                    {
                        if (current.chapter(written.modId()).isPresent())
                        {
                            QuestGraph next = current.withChapter(written);
                            QuestClient.setGraph(next);
                            QuestClient.worker().execute(() -> save(next));
                        }
                    }));
                }
                else
                {
                    LOGGER.info("Kept the skeleton chapter for {}: {}", job.skeleton().modId(), result.problems());
                }
                String text = "Writing tutorial: " + done + "/" + jobs.size() + " mods";
                mc.execute(() -> toast.update(text));
            }
            int written = accepted;
            mc.execute(() ->
            {
                running = false;
                toast.finish("Tutorial written for " + written + " of " + jobs.size() + " mods");
            });
        });
    }

    private record Job(Chapter skeleton, List<MilestoneRanker.Candidate> candidates, ChapterWriter.Knowledge knowledge)
    {
    }

    /**
     * What the writer reads for one chapter: guide passages of that mod for each section (searched
     * on the worker; the guide index is read-only), and the game knowledge base's documents for
     * every quest and candidate target, read here on the main thread because building the
     * knowledge base reads the level's recipes.
     */
    private static ChapterWriter.Knowledge knowledge(Minecraft mc, Chapter chapter, List<MilestoneRanker.Candidate> candidates,
                                                     SkeletonBuilder builder)
    {
        Map<String, String> facts = new java.util.HashMap<>();
        Map<String, String> stations = new java.util.HashMap<>();
        Map<String, String> names = new java.util.HashMap<>();
        builder.inputs().items().forEach(i -> names.put(i.id(), i.name()));
        List<String> targets = new ArrayList<>();
        chapter.quests().forEach(q -> targets.add(q.target().id()));
        candidates.stream().limit(20).forEach(c -> targets.add(c.target()));
        for (String target : targets)
        {
            StringBuilder text = new StringBuilder();
            for (String id : List.of(target, "block:" + target, "entity:" + target))
            {
                ModKnowledgeBase.byId(mc.level, id).forEach(d -> text.append(text.length() == 0 ? "" : " | ").append(d.text()));
            }
            if (text.length() > 0)
            {
                facts.put(target, text.length() > FACT_CHARS ? text.substring(0, FACT_CHARS) + "..." : text.toString());
            }
            List<String> machine = builder.stationsFor(target);
            if (!machine.isEmpty())
            {
                stations.put(target, String.join(", ", machine.stream().map(m -> names.getOrDefault(m, m) + " (" + m + ")").toList()));
            }
        }
        String modId = chapter.modId();
        return new ChapterWriter.Knowledge()
        {
            @Override
            public List<String> guides(String sectionName, List<com.mctutor.quest.Quest> quests)
            {
                StringBuilder query = new StringBuilder(chapter.title()).append(' ').append(sectionName);
                quests.stream().limit(8).forEach(q -> query.append(' ').append(q.title()));
                List<String> out = new ArrayList<>();
                for (GuideSection section : ModGuides.library().search(query.toString(), GUIDE_PASSAGES, mod -> mod.equals(modId)))
                {
                    out.add(section.render(GUIDE_CHARS) + (section.sources().isEmpty() ? "" : " (source: " + section.sources().get(0) + ")"));
                }
                return out;
            }

            @Override
            public String facts(String targetId)
            {
                return facts.getOrDefault(targetId, "");
            }

            @Override
            public String station(String targetId)
            {
                return stations.getOrDefault(targetId, "");
            }
        };
    }

    private static String complete(DeepSeekClient client, String system, List<String> turns) throws Exception
    {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(system));
        for (int i = 0; i < turns.size(); i++)
        {
            messages.add(i % 2 == 0 ? ChatMessage.user(turns.get(i)) : ChatMessage.assistant(turns.get(i)));
        }
        return client.complete(messages, List.of()).get(3, TimeUnit.MINUTES).answer().orElse("");
    }

    private static void save(QuestGraph graph)
    {
        try
        {
            QuestClient.store().save(graph);
        }
        catch (java.io.IOException error)
        {
            LOGGER.warn("Could not save the quest graph", error);
        }
    }
}
