package com.mctutor.client.context.blockentity;

import com.mojang.logging.LogUtils;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ordered registry of {@link BlockEntityAdapter}s. First matching adapter wins.
 * Third-party mods register via {@code ContextRegistries.blockEntityAdapters()}, using
 * {@link #register} / {@link #registerFirst}; MCTutor must not import third-party mod classes.
 *
 * <p>Not thread-safe: register during client setup only, then resolve from the client main thread.
 */
public final class AdapterRegistry
{
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Guards against log spam: the scan runs per command over many block entities. */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private static final BlockEntityAdapter FALLBACK = new GenericBlockEntityAdapter();

    private final List<BlockEntityAdapter> adapters = new ArrayList<>();

    /**
     * Appends an adapter at the end of the resolution chain (lower priority).
     */
    public void register(BlockEntityAdapter adapter)
    {
        adapters.add(Objects.requireNonNull(adapter, "adapter"));
    }

    /**
     * Inserts an adapter at the front (highest priority). Prefer this for mod-specific parsers.
     */
    public void registerFirst(BlockEntityAdapter adapter)
    {
        adapters.add(0, Objects.requireNonNull(adapter, "adapter"));
    }

    /**
     * Resolves the first supporting adapter. Never fails: the chain is open to third parties,
     * so a broken adapter or a missing fallback must not abort context collection mid-command.
     * An adapter whose {@code supports} throws is skipped, and an unmatched block entity falls
     * back to {@link GenericBlockEntityAdapter}. Both cases are logged once per offending class.
     */
    public BlockEntityAdapter resolve(BlockEntity blockEntity)
    {
        Objects.requireNonNull(blockEntity, "blockEntity");
        for (BlockEntityAdapter adapter : adapters)
        {
            try
            {
                if (adapter.supports(blockEntity))
                {
                    return adapter;
                }
            }
            catch (RuntimeException | LinkageError failure)
            {
                logOnce(adapter.getClass(),
                        "MCTutor: block-entity adapter {} threw during supports(); skipping it",
                        failure);
            }
        }
        logOnce(blockEntity.getClass(),
                "MCTutor: no block-entity adapter matched {}; using the generic fallback",
                null);
        return FALLBACK;
    }

    private static void logOnce(Class<?> offender, String message, Throwable failure)
    {
        if (!WARNED.add(offender.getName()))
        {
            return;
        }
        if (failure == null)
        {
            LOGGER.warn(message, offender.getName());
        }
        else
        {
            LOGGER.warn(message, offender.getName(), failure);
        }
    }

    public List<BlockEntityAdapter> adapters()
    {
        return List.copyOf(adapters);
    }
}
