package com.mctutor.agent.adapter;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.mctutor.MCTutorMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Loads {@code data/<namespace>/mctutor_adapters/*.json} from every mod and datapack on (re)load. */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AdapterEvents
{
    private AdapterEvents()
    {
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent event)
    {
        event.addListener(new SimpleJsonResourceReloadListener(new Gson(), "mctutor_adapters")
        {
            @Override
            protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler)
            {
                Map<String, ModAdapter> adapters = new LinkedHashMap<>();
                List<String> errors = new ArrayList<>();
                files.forEach((id, json) ->
                {
                    try
                    {
                        adapters.put(id.toString(), ModAdapter.parse(id.toString(), json.getAsJsonObject()));
                    }
                    catch (RuntimeException error)
                    {
                        errors.add(id + ": " + error.getMessage());
                    }
                });
                AdapterRegistry.replaceDatapack(adapters, errors);
            }
        });
    }
}
