package com.mctutor.client.knowledge;

import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Hands out a knowledge index that matches the modpack currently running, exporting one if
 * needed.
 *
 * <p>Callers get a single method and never deal with the export lifecycle. Behind it: loading a
 * previous export from disk, comparing modpack fingerprints, collecting fresh data when the
 * modpack changed, and persisting the result for next launch.
 *
 * <p>Indexing runs off the in-memory pack, so the answer does not wait on disk; the JSON files
 * are written on a background thread purely so the next launch can skip collection.
 */
public final class KnowledgeAccess
{
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Guards the export directory: one writer at a time, however fast the player asks. */
    private static final AtomicBoolean WRITING = new AtomicBoolean();

    private static final AtomicBoolean WARMING = new AtomicBoolean();

    private KnowledgeAccess()
    {
    }

    /**
     * What the caller may use for this question.
     *
     * @param index the index, or {@code null} when none could be obtained
     * @param stale whether {@code index} is known not to match the running modpack, which happens
     *              when re-exporting was impossible; the prompt should tell the model to hedge
     */
    public record Snapshot(KnowledgeIndex index, boolean stale)
    {
        public Snapshot
        {
            if (index == null && stale)
            {
                throw new IllegalArgumentException("a missing index cannot be stale");
            }
        }

        public static Snapshot unavailable()
        {
            return new Snapshot(null, false);
        }

        public boolean isAvailable()
        {
            return index != null;
        }
    }

    /**
     * Parses a previous export into memory ahead of time, on a background thread.
     *
     * <p>Reading the pack needs no game state, only the disk, and the files grow with the modpack:
     * leaving it to the first question would stall the main thread parsing several hundred
     * kilobytes of JSON, or far more on a large modpack. Doing it at world join means
     * {@link #ensureCurrent} usually has nothing left to do but compare fingerprints.
     *
     * <p>Safe to call from any thread, and a no-op once an index is loaded. A question asked
     * mid-warmup may still parse on the main thread; it only wastes the duplicated work.
     */
    public static void warmInBackground()
    {
        if (KnowledgeStore.get().isPresent() || !WARMING.compareAndSet(false, true))
        {
            return;
        }
        Thread warmer = new Thread(() -> {
            try
            {
                existing();
            }
            finally
            {
                WARMING.set(false);
            }
        }, "mctutor-knowledge-warmup");
        warmer.setDaemon(true);
        warmer.start();
    }

    /**
     * Must be called on the client main thread: collecting reads the client's recipe, tag, and
     * advancement managers, none of which are safe to touch from elsewhere.
     */
    public static Snapshot ensureCurrent()
    {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread())
        {
            throw new IllegalStateException("ensureCurrent must run on the client main thread");
        }

        KnowledgeIndex existing = existing();
        if (existing != null && existing.matchesFingerprint(KnowledgeExporter.currentFingerprint()))
        {
            return new Snapshot(existing, false);
        }

        KnowledgePack pack = KnowledgeExporter.collect();
        if (pack == null)
        {
            // No level loaded, so nothing can be collected. An outdated index still beats none,
            // as long as the prompt says so.
            LOGGER.debug("No level loaded; cannot refresh the knowledge pack");
            return existing == null ? Snapshot.unavailable() : new Snapshot(existing, true);
        }

        KnowledgeIndex fresh = KnowledgeIndex.fromPack(pack);
        KnowledgeStore.set(fresh);
        writeInBackground(pack, KnowledgePaths.exportDir());
        LOGGER.info("Refreshed knowledge index for the current modpack (recipes={}, tags={})",
                pack.recipes().size(), pack.tags().size());
        return new Snapshot(fresh, false);
    }

    /** @return the in-memory index, or one loaded from a previous export, or {@code null} */
    private static KnowledgeIndex existing()
    {
        KnowledgeIndex index = KnowledgeStore.get().orElse(null);
        if (index != null)
        {
            return index;
        }
        Path dir = KnowledgePaths.exportDir();
        try
        {
            return KnowledgeStore.getOrLoad(dir);
        }
        catch (IOException | RuntimeException error)
        {
            // A missing or damaged export is the normal first-run case, not a failure.
            LOGGER.debug("No usable knowledge pack at {}: {}", dir, error.toString());
            return null;
        }
    }

    private static void writeInBackground(KnowledgePack pack, Path dir)
    {
        if (!WRITING.compareAndSet(false, true))
        {
            LOGGER.debug("Skipping knowledge pack write; another one is in progress");
            return;
        }
        Thread writer = new Thread(() -> {
            try
            {
                KnowledgeExporter.write(pack, dir);
            }
            catch (IOException | RuntimeException error)
            {
                // The index is already usable, so a failed write only costs the next launch.
                LOGGER.warn("Could not persist the knowledge pack to {}", dir, error);
            }
            finally
            {
                WRITING.set(false);
            }
        }, "mctutor-knowledge-write");
        writer.setDaemon(true);
        writer.start();
    }
}
