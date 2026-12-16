package com.mctutor.client.quest;

import com.mctutor.MCTutorMod;
import com.mctutor.client.context.ModEntry;
import com.mctutor.client.context.ModpackFingerprint;
import com.mctutor.quest.LivePackInputs;
import com.mctutor.quest.MainPath;
import com.mctutor.quest.PackInputs;
import com.mctutor.quest.ProgressStore;
import com.mctutor.quest.Quest;
import com.mctutor.quest.QuestGraph;
import com.mctutor.quest.QuestProgress;
import com.mctutor.quest.QuestSettings;
import com.mctutor.quest.QuestStore;
import com.mctutor.quest.QuestUpdater;
import com.mctutor.quest.SkeletonBuilder;
import com.mojang.logging.LogUtils;
import net.minecraft.advancements.Advancement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * The quest tutorial on the client: loads or builds the graph for the installed mod set when the
 * player joins (once the server's recipes arrive), keeps the player's progress for this world,
 * and runs rebuilds and the LLM writing pass on a background thread. The game stays playable
 * while a graph builds; the screen shows whatever graph is current.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class QuestClient
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r ->
    {
        Thread thread = new Thread(r, "MCTutor quests");
        thread.setDaemon(true);
        return thread;
    });

    private static volatile QuestGraph graph;
    private static volatile QuestProgress progress = new QuestProgress();
    private static String worldKey;
    private static String playerKey;
    private static boolean loadedForThisWorld;
    private static volatile boolean building;
    /** Bumped whenever the graph or progress changes, so the screen knows to refresh. */
    private static volatile int revision;

    private QuestClient()
    {
    }

    public static Path configDir()
    {
        return FMLPaths.CONFIGDIR.get().resolve("mctutor");
    }

    public static QuestStore store()
    {
        return new QuestStore(configDir().resolve("quests"));
    }

    static ProgressStore progressStore()
    {
        return new ProgressStore(configDir().resolve("progress"));
    }

    public static Optional<QuestGraph> graph()
    {
        return Optional.ofNullable(graph);
    }

    public static QuestProgress progress()
    {
        return progress;
    }

    public static boolean building()
    {
        return building;
    }

    public static int revision()
    {
        return revision;
    }

    /** The world the player joined last (its save folder or server address), {@code null} before any. */
    public static String worldKey()
    {
        return worldKey;
    }

    static void changed()
    {
        revision++;
    }

    public static String fingerprint()
    {
        List<ModEntry> mods = LivePackInputs.mods().stream().map(m -> new ModEntry(m.id(), m.version())).toList();
        return ModpackFingerprint.fromMods(mods);
    }

    @SubscribeEvent
    public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event)
    {
        loadedForThisWorld = false;
        Minecraft mc = Minecraft.getInstance();
        worldKey = worldKey(mc);
        playerKey = event.getPlayer().getUUID().toString();
        try
        {
            progress = progressStore().load(worldKey, playerKey);
        }
        catch (IOException | RuntimeException error)
        {
            LOGGER.warn("Could not read quest progress", error);
            progress = new QuestProgress();
        }
        changed();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event)
    {
        saveProgress();
        loadedForThisWorld = false;
        waitTicks = -1;
        QuestFeedback.clear();
    }

    /** Recipes reach the client after login (and again on /reload); the graph needs them. */
    @SubscribeEvent
    public static void onRecipesUpdated(RecipesUpdatedEvent event)
    {
        // New recipes from the server make the game knowledge base stale.
        com.mctutor.knowledge.ModKnowledgeBase.invalidate();
        if (!loadedForThisWorld)
        {
            loadedForThisWorld = true;
            // JEI starts once the tags arrive too; its recipe catalysts name the stations, so wait for it briefly.
            waitTicks = JeiBridge.available() ? JEI_WAIT_TICKS : 0;
        }
    }

    /** Ticks left to wait for JEI before the first load or build; -1 when nothing waits. */
    private static int waitTicks = -1;
    static final int JEI_WAIT_TICKS = 200;

    @SubscribeEvent
    public static void onClientTick(net.minecraftforge.event.TickEvent.ClientTickEvent event)
    {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END || waitTicks < 0)
        {
            return;
        }
        if (waitTicks == 0 || JeiBridge.ready())
        {
            waitTicks = -1;
            loadOrBuild();
        }
        else
        {
            waitTicks--;
        }
    }

    /**
     * Uses the saved graph for this mod set; otherwise updates the most recent saved graph
     * (rebuilding only the chapters of mods that were added, removed or updated), or builds
     * the whole graph when none exists.
     */
    static void loadOrBuild()
    {
        String fingerprint = fingerprint();
        try
        {
            Optional<QuestGraph> saved = store().load(fingerprint);
            if (saved.isPresent())
            {
                // The main path follows the setting as it is now, so switching it needs no rebuild.
                QuestGraph current = MainPath.apply(saved.get(), QuestSettings.load().mainPath());
                if (!current.equals(saved.get()))
                {
                    WORKER.execute(() -> saveQuietly(current));
                }
                setGraph(current);
                QuestWriter.writePending(current);
                return;
            }
            QuestGraph previous = store().latest().orElse(null);
            Set<String> changed = previous == null ? Set.of() : QuestUpdater.changedMods(previous.mods(),
                    new SkeletonBuilder(new PackInputs(LivePackInputs.mods(), null, null, null, null, null, null, null))
                            .modVersions());
            String what = previous == null ? "Building the tutorial for this modpack..."
                    : "Building tutorial for " + changed.size() + " changed mod" + (changed.size() == 1 ? "" : "s") + "...";
            if (previous != null)
            {
                setGraph(previous);
            }
            runBuild(what, inputs -> QuestUpdater.update(previous, new SkeletonBuilder(inputs, LivePackInputs.guides(), QuestSettings.load()), fingerprint, now()));
        }
        catch (IOException | RuntimeException error)
        {
            LOGGER.warn("Could not load the quest graph", error);
        }
    }

    /** {@code /aitutor quests rebuild [modid]}: the whole graph, or one mod's chapter. */
    public static void rebuild(String modId, Consumer<String> reply)
    {
        if (building)
        {
            reply.accept("A tutorial build is already running.");
            return;
        }
        String fingerprint = fingerprint();
        QuestGraph current = graph;
        if (modId == null || current == null)
        {
            runBuild("Rebuilding the tutorial...", inputs ->
            {
                SkeletonBuilder builder = new SkeletonBuilder(inputs, LivePackInputs.guides(), QuestSettings.load());
                QuestGraph built = builder.build(fingerprint, now(), current);
                Set<String> all = new java.util.TreeSet<>();
                MainPath.modChapters(built.chapters()).forEach(c -> all.add(c.modId()));
                return new QuestUpdater.Update(built, all, Set.of(), true);
            });
        }
        else
        {
            runBuild("Rebuilding the " + modId + " chapter...", inputs ->
            {
                QuestGraph rebuilt = QuestUpdater.rebuildMod(current, new SkeletonBuilder(inputs, LivePackInputs.guides(), QuestSettings.load()), modId, now());
                return new QuestUpdater.Update(rebuilt, rebuilt.chapter(modId).isPresent() ? Set.of(modId) : Set.of(),
                        rebuilt.chapter(modId).isPresent() ? Set.of() : Set.of(modId), false);
            });
        }
        reply.accept("Rebuilding; the quest book updates when it is done. Saved to " + store().dir());
    }

    private interface Build
    {
        QuestUpdater.Update run(PackInputs inputs) throws Exception;
    }

    /** Reads the pack on the main thread, then builds, saves and swaps the graph in on the worker. */
    private static void runBuild(String message, Build build)
    {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getConnection() == null)
        {
            return;
        }
        PackInputs inputs;
        try
        {
            inputs = LivePackInputs.collect(mc.level, mc.getConnection().levels(), advancements(mc), JeiBridge.catalysts());
        }
        catch (RuntimeException error)
        {
            LOGGER.warn("Could not read the modpack for the quest graph", error);
            return;
        }
        building = true;
        Object token = new Object();
        QuestToast toast = QuestToast.progress(token, message);
        mc.getToasts().addToast(toast);
        CompletableFuture.supplyAsync(() ->
        {
            try
            {
                QuestUpdater.Update update = build.run(inputs);
                store().save(update.graph());
                return update;
            }
            catch (Exception error)
            {
                throw new IllegalStateException(error);
            }
        }, WORKER).whenComplete((update, error) -> mc.execute(() ->
        {
            building = false;
            if (error != null)
            {
                LOGGER.warn("Quest graph build failed", error);
                toast.finish("Tutorial build failed; see the log.");
                return;
            }
            setGraph(update.graph());
            LOGGER.info("Quest graph {}: {} chapters, {} quests; rebuilt {}, removed {}", update.graph().fingerprint(),
                    update.graph().chapters().size(), update.graph().questCount(), update.rebuilt(), update.removed());
            toast.finish("Tutorial ready: " + MainPath.modChapters(update.graph().chapters()).size() + " mods, "
                    + update.graph().questCount() + " quests");
            QuestWriter.write(update.graph(), update.rebuilt());
        }));
    }

    /**
     * The full advancement tree: from the integrated server in single player (the client only
     * hears about advancements it may show), else what the server sent.
     */
    static Collection<Advancement> advancements(Minecraft mc)
    {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null)
        {
            return server.getAdvancements().getAllAdvancements();
        }
        return mc.getConnection().getAdvancements().getAdvancements().getAllAdvancements();
    }

    static void saveQuietly(QuestGraph toSave)
    {
        try
        {
            store().save(toSave);
        }
        catch (IOException error)
        {
            LOGGER.warn("Could not save the quest graph", error);
        }
    }

    /** Replaces the current graph (main thread). */
    static void setGraph(QuestGraph newGraph)
    {
        graph = newGraph;
        changed();
    }

    /** Marks a quest done; returns {@code true} when it was not done before. */
    public static boolean complete(Quest quest)
    {
        boolean fresh = progress.complete(quest.id(), System.currentTimeMillis());
        if (fresh)
        {
            saveProgress();
            changed();
        }
        return fresh;
    }

    /** Records a finished sub-task of a checklist quest; saves when it is new. */
    public static boolean completeTask(String questId, String taskId)
    {
        boolean fresh = progress.completeTask(questId, taskId, System.currentTimeMillis());
        if (fresh)
        {
            saveProgress();
            changed();
        }
        return fresh;
    }

    public static void reset(Quest quest)
    {
        if (progress.reset(quest.id()))
        {
            saveProgress();
            changed();
        }
    }

    static void saveProgress()
    {
        if (worldKey == null || playerKey == null)
        {
            return;
        }
        try
        {
            progressStore().save(worldKey, playerKey, progress);
        }
        catch (IOException error)
        {
            LOGGER.warn("Could not save quest progress", error);
        }
    }

    static void say(String text)
    {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null)
        {
            mc.player.sendSystemMessage(Component.literal("[MCTutor] " + text));
        }
    }

    static String now()
    {
        return Instant.now().toString();
    }

    /** The save folder name in single player, else the server address. */
    private static String worldKey(Minecraft mc)
    {
        IntegratedServer server = mc.getSingleplayerServer();
        if (server != null)
        {
            Path root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            return "sp_" + root.getFileName();
        }
        return mc.getCurrentServer() == null ? "unknown" : "mp_" + mc.getCurrentServer().ip;
    }

    static ExecutorService worker()
    {
        return WORKER;
    }
}
