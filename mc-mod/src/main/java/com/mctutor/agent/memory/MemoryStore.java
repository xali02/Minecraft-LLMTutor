package com.mctutor.agent.memory;

import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.task.AgentTask;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads and saves each companion's {@link CompanionMemory} as JSON in the world save, under
 * {@code <world>/mctutor/companions/<uuid>.json}, so memory stays local and survives restarts.
 * Writes go through a temp file and are skipped when nothing changed.
 */
public final class MemoryStore
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<UUID, CompanionMemory> CACHE = new ConcurrentHashMap<>();
    private static final Map<UUID, String> SAVED = new ConcurrentHashMap<>();

    private MemoryStore()
    {
    }

    public static Path file(MinecraftServer server, UUID companion)
    {
        return server.getWorldPath(LevelResource.ROOT).resolve("mctutor").resolve("companions").resolve(companion + ".json");
    }

    public static CompanionMemory of(CompanionEntity companion)
    {
        MinecraftServer server = companion.getServer();
        UUID id = companion.getUUID();
        return CACHE.computeIfAbsent(id, k -> load(server, k));
    }

    private static CompanionMemory load(MinecraftServer server, UUID id)
    {
        if (server == null)
        {
            return new CompanionMemory();
        }
        Path path = file(server, id);
        if (!Files.exists(path))
        {
            return new CompanionMemory();
        }
        try
        {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            SAVED.put(id, json);
            return CompanionMemory.fromJson(json);
        }
        catch (IOException | RuntimeException error)
        {
            LOGGER.warn("Could not read companion memory {}: {}", path, error.toString());
            return new CompanionMemory();
        }
    }

    public static void save(CompanionEntity companion)
    {
        MinecraftServer server = companion.getServer();
        CompanionMemory memory = CACHE.get(companion.getUUID());
        if (server == null || memory == null)
        {
            return;
        }
        String json = memory.toJson();
        if (json.equals(SAVED.get(companion.getUUID())))
        {
            return;
        }
        Path path = file(server, companion.getUUID());
        try
        {
            Files.createDirectories(path.getParent());
            Path temp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(temp, json, StandardCharsets.UTF_8);
            Files.move(temp, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            SAVED.put(companion.getUUID(), json);
        }
        catch (IOException error)
        {
            LOGGER.warn("Could not save companion memory {}: {}", path, error.toString());
        }
    }

    /** Drops the cached copy so the next access reads the file again (used by tests). */
    public static void evict(UUID companion)
    {
        CACHE.remove(companion);
        SAVED.remove(companion);
    }

    /** Game-info hook: every finished task becomes a short event line, and building records a place. */
    public static void recordTask(CompanionEntity companion, AgentTask task)
    {
        CompanionMemory memory = of(companion);
        String outcome = task.outcome() == null ? "" : task.outcome();
        memory.addEvent(task.state() + ": " + task.goal() + (outcome.isBlank() ? "" : " -> " + outcome));
        memory.count("tasks " + task.state().name().toLowerCase(java.util.Locale.ROOT), 1);
        save(companion);
    }

    public static void recordPlace(CompanionEntity companion, String name, BlockPos pos, String note)
    {
        CompanionMemory memory = of(companion);
        memory.setPlace(name, new CompanionMemory.Place(companion.level().dimension().location().toString(),
                pos.getX(), pos.getY(), pos.getZ(), note));
        save(companion);
    }
}
