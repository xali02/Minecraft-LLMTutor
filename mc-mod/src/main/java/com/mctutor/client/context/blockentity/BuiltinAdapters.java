package com.mctutor.client.context.blockentity;

/**
 * Registers the built-in adapters in priority order: furnace → container → generic.
 */
public final class BuiltinAdapters
{
    private BuiltinAdapters()
    {
    }

    /**
     * @param observations shared store the container adapters consult when a live read is empty
     * @return a new registry populated with MCTutor's vanilla-oriented adapters
     */
    public static AdapterRegistry createDefaultRegistry(ContainerObservationCache observations)
    {
        AdapterRegistry registry = new AdapterRegistry();
        registry.register(new FurnaceBlockEntityAdapter(observations));
        registry.register(new ContainerBlockEntityAdapter(observations));
        registry.register(new GenericBlockEntityAdapter());
        return registry;
    }
}
