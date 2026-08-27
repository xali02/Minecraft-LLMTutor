package com.mctutor.client.context;

import com.mctutor.client.context.blockentity.AdapterRegistry;
import com.mctutor.client.context.blockentity.BuiltinAdapters;
import com.mctutor.client.context.blockentity.ContainerObservationCache;

/**
 * Public extension point of MCTutor's context layer: owns the shared
 * {@link AdapterRegistry} used when scanning nearby block entities, and the
 * {@link ContainerObservationCache} that remembers container contents the player has seen.
 *
 * <p><b>Registration contract for other mods</b>
 * <ul>
 *   <li>Register during client setup ({@code FMLClientSetupEvent}, the documented
 *       client-side setup phase in the Forge docs, <i>Mod Lifecycle</i>). Registering later
 *       races with context collection.</li>
 *   <li>Use {@link AdapterRegistry#registerFirst} for mod-specific adapters so they take
 *       priority over MCTutor's generic fallback; {@link AdapterRegistry#register} appends
 *       behind the built-ins and will rarely ever match.</li>
 *   <li>The registry is <b>not thread-safe</b>. Mutate it only during setup; afterwards it is
 *       read from the client main thread while collecting context.</li>
 * </ul>
 *
 * <p>Usage inside a {@code FMLClientSetupEvent} subscriber:
 * <pre>{@code
 * event.enqueueWork(() ->
 *         ContextRegistries.blockEntityAdapters().registerFirst(new MyMachineAdapter()));
 * }</pre>
 */
public final class ContextRegistries
{
    private static final ContainerObservationCache CONTAINER_OBSERVATIONS = new ContainerObservationCache();

    private static final AdapterRegistry BLOCK_ENTITY_ADAPTERS =
            BuiltinAdapters.createDefaultRegistry(CONTAINER_OBSERVATIONS);

    private ContextRegistries()
    {
    }

    /**
     * @return the shared block-entity adapter chain; see the registration contract above
     */
    public static AdapterRegistry blockEntityAdapters()
    {
        return BLOCK_ENTITY_ADAPTERS;
    }

    /**
     * @return the shared store of container contents observed while the player had a GUI open;
     *         written by the screen listener, read by the container adapters
     */
    public static ContainerObservationCache containerObservations()
    {
        return CONTAINER_OBSERVATIONS;
    }
}
