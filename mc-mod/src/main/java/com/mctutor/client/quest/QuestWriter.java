package com.mctutor.client.quest;

import com.mctutor.client.engine.EngineConfig;
import com.mctutor.client.engine.TutorialModel;
import com.mctutor.knowledge.ModKnowledgeBase;
import com.mctutor.quest.Chapter;
import com.mctutor.quest.LivePackInputs;
import com.mctutor.quest.LiveRegistry;
import com.mctutor.quest.MainPath;
import com.mctutor.quest.PackInputs;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.SkeletonBuilder;
import com.mctutor.quest.TutorialCache;
import com.mctutor.quest.TutorialPass;
import com.mctutor.quest.TutorialWriter;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Runs the tutorial pass ({@link TutorialPass}) over skeleton chapters in the background, one mod
 * at a time, saving the graph after each so a large pack is written across sessions while the
 * player plays. A plan saved for the mod's version and guide is used without the model; without
 * an API key only saved plans apply and the other chapters stay as the skeleton built them.
 */
public final class QuestWriter
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile boolean running;

    private QuestWriter()
    {
    }

    /** The folder of saved tutorial plans, {@code config/mctutor/tutorials/}. */
    public static TutorialCache cache()
    {
        return new TutorialCache(QuestClient.configDir().resolve("tutorials"));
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
        if (running || mods.isEmpty())
        {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getConnection() == null)
        {
            return;
        }
        PackInputs inputs = LivePackInputs.collect(mc.level, mc.getConnection().levels(), QuestClient.advancements(mc),
                JeiBridge.catalysts());
        SkeletonBuilder builder = new SkeletonBuilder(inputs, LivePackInputs.guides());
        LiveRegistry registry = LiveRegistry.of(inputs);
        TutorialWriter.Llm llm = TutorialModel.of(EngineConfig.load());
        TutorialCache cache = cache();
        List<Chapter> jobs = new ArrayList<>();
        for (String modId : mods)
        {
            graph.chapter(modId).filter(c -> Chapter.SKELETON.equals(c.author()))
                    .filter(c -> llm != null || TutorialPass.cached(builder, modId, cache)).ifPresent(jobs::add);
        }
        if (jobs.isEmpty())
        {
            return;
        }
        // The knowledge base reads the level's recipes: build it here, read it on the worker.
        Map<String, String> texts = ModKnowledgeBase.texts(mc.level);
        TutorialWriter.Documents documents = id -> texts.getOrDefault(id, "");
        running = true;
        Object token = new Object();
        QuestToast toast = QuestToast.progress(token, "Writing tutorial: 0/" + jobs.size() + " mods");
        mc.getToasts().addToast(toast);
        QuestClient.worker().execute(() ->
        {
            int done = 0;
            int generated = 0;
            for (Chapter skeleton : jobs)
            {
                try
                {
                    TutorialPass.Outcome outcome = TutorialPass.run(builder, skeleton.modId(), skeleton, cache, documents, registry, llm);
                    LOGGER.info(TutorialPass.describe(outcome));
                    if (outcome.generated())
                    {
                        generated++;
                        Chapter written = outcome.chapter();
                        mc.execute(() -> QuestClient.graph().ifPresent(current ->
                        {
                            if (current.chapter(written.modId()).isPresent())
                            {
                                QuestGraph next = MainPath.refresh(current.withChapter(written));
                                QuestClient.setGraph(next);
                                QuestClient.worker().execute(() -> save(next));
                            }
                        }));
                    }
                    else if (outcome.result() != null)
                    {
                        LOGGER.info("Kept the skeleton chapter for {}: {}", skeleton.modId(), outcome.result().finalProblems());
                    }
                }
                catch (Exception error)
                {
                    LOGGER.warn("Tutorial pass failed for {}", skeleton.modId(), error);
                }
                done++;
                String text = "Writing tutorial: " + done + "/" + jobs.size() + " mods";
                mc.execute(() -> toast.update(text));
            }
            int written = generated;
            mc.execute(() ->
            {
                running = false;
                toast.finish("Tutorial written for " + written + " of " + jobs.size() + " mods");
            });
        });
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
