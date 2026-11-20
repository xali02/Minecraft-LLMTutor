package com.mctutor.client.quest;

import com.mctutor.client.engine.ChatMessage;
import com.mctutor.client.engine.DeepSeekClient;
import com.mctutor.client.engine.EngineConfig;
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
 * Runs the LLM writing pass over skeleton chapters in the background, one mod at a time, saving
 * after each so a large pack is written across sessions while the player plays. Skipped
 * without an API key; chapters stay as the skeleton built them.
 */
public final class QuestWriter
{
    private static final Logger LOGGER = LogUtils.getLogger();
    static final int GUIDE_PASSAGES = 4;
    static final int GUIDE_CHARS = 600;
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
        SkeletonBuilder builder = new SkeletonBuilder(inputs);
        LiveRegistry registry = LiveRegistry.of(inputs);
        Map<String, Job> jobs = new LinkedHashMap<>();
        for (String modId : mods)
        {
            graph.chapter(modId).filter(c -> Chapter.SKELETON.equals(c.author())).ifPresent(chapter ->
                    jobs.put(modId, new Job(chapter, builder.candidates(modId), guides(modId, chapter.title()))));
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
                ChapterWriter.Result result = ChapterWriter.write(job.skeleton(), job.candidates(), job.guides(), registry,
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

    private record Job(Chapter skeleton, List<MilestoneRanker.Candidate> candidates, List<String> guides)
    {
    }

    private static List<String> guides(String modId, String modName)
    {
        List<String> out = new ArrayList<>();
        for (GuideSection section : ModGuides.library().search(modName + " " + modId + " progression getting started",
                GUIDE_PASSAGES, mod -> mod.equals(modId)))
        {
            out.add(section.render(GUIDE_CHARS));
        }
        return out;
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
