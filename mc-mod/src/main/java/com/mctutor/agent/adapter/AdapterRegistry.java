package com.mctutor.agent.adapter;

import com.mctutor.agent.combat.CombatProfile;
import com.mctutor.agent.combat.CombatProfiles;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Every adapter the companion knows, from three sources: datapack resources (reloaded with
 * {@code /reload}), JSON files in {@code config/mctutor/adapters/} (read on every reload), and
 * adapters added at runtime through {@link #loadRuntime}. A merged snapshot is rebuilt whenever a
 * source changes; combat profiles from adapters overlay the built-in ones.
 */
public final class AdapterRegistry
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private record Snapshot(Map<String, List<ModAdapter>> byMod, Map<ResourceLocation, String> protectedBlocks,
                            List<MachineSpec> machines)
    {
    }

    private static final Map<String, ModAdapter> DATAPACK = new LinkedHashMap<>();
    private static final Map<String, ModAdapter> CONFIG = new LinkedHashMap<>();
    private static final Map<String, ModAdapter> RUNTIME = new LinkedHashMap<>();
    private static final List<String> ERRORS = new ArrayList<>();
    private static volatile Snapshot snapshot = new Snapshot(Map.of(), Map.of(), List.of());

    private AdapterRegistry()
    {
    }

    public static Path configDir()
    {
        return FMLPaths.CONFIGDIR.get().resolve("mctutor").resolve("adapters");
    }

    public static synchronized void replaceDatapack(Map<String, ModAdapter> adapters, List<String> errors)
    {
        DATAPACK.clear();
        DATAPACK.putAll(adapters);
        ERRORS.clear();
        ERRORS.addAll(errors);
        reloadConfigDir();
    }

    /** Re-reads {@code config/mctutor/adapters/*.json}. Returns the number loaded. */
    public static synchronized int reloadConfigDir()
    {
        CONFIG.clear();
        Path dir = configDir();
        if (Files.isDirectory(dir))
        {
            try (Stream<Path> files = Files.list(dir))
            {
                for (Path file : files.filter(f -> f.toString().endsWith(".json")).sorted().toList())
                {
                    String source = "config/" + file.getFileName();
                    try
                    {
                        CONFIG.put(source, ModAdapter.parse(source, Files.readString(file, StandardCharsets.UTF_8)));
                    }
                    catch (RuntimeException | IOException error)
                    {
                        ERRORS.add(source + ": " + error.getMessage());
                        LOGGER.warn("Bad adapter {}: {}", source, error.toString());
                    }
                }
            }
            catch (IOException error)
            {
                LOGGER.warn("Cannot list {}: {}", dir, error.toString());
            }
        }
        rebuild();
        return CONFIG.size();
    }

    /** Parses and activates an adapter immediately (used by tests and other mods' code). */
    public static synchronized ModAdapter loadRuntime(String source, String json)
    {
        ModAdapter adapter = ModAdapter.parse(source, json);
        RUNTIME.put(source, adapter);
        rebuild();
        return adapter;
    }

    public static synchronized void removeRuntime(String source)
    {
        RUNTIME.remove(source);
        rebuild();
    }

    private static void rebuild()
    {
        Map<String, List<ModAdapter>> byMod = new LinkedHashMap<>();
        Map<ResourceLocation, String> protectedBlocks = new HashMap<>();
        List<MachineSpec> machines = new ArrayList<>();
        Map<String, CombatProfile> combat = new HashMap<>();
        for (Collection<ModAdapter> source : List.of(DATAPACK.values(), CONFIG.values(), RUNTIME.values()))
        {
            for (ModAdapter adapter : source)
            {
                byMod.computeIfAbsent(adapter.mod(), k -> new ArrayList<>()).add(adapter);
                adapter.protectedBlocks().forEach(id -> protectedBlocks.put(id, adapter.source()));
                machines.addAll(adapter.machines());
                adapter.combat().forEach(profile -> combat.put(profile.entityId(), profile));
            }
        }
        snapshot = new Snapshot(Map.copyOf(byMod), Map.copyOf(protectedBlocks), List.copyOf(machines));
        CombatProfiles.setOverlay(combat);
        ModCapabilities.clear();
        com.mctutor.agent.knowledge.ModKnowledgeBase.invalidate();
        LOGGER.info("Adapters active: {} mod(s), {} machine(s), {} protected block(s), {} combat profile(s)",
                byMod.size(), machines.size(), protectedBlocks.size(), combat.size());
    }

    public static Map<String, List<ModAdapter>> byMod()
    {
        return snapshot.byMod();
    }

    public static List<ModAdapter> forMod(String mod)
    {
        return snapshot.byMod().getOrDefault(mod, List.of());
    }

    public static synchronized List<String> errors()
    {
        return List.copyOf(ERRORS);
    }

    /** The adapter source that forbids mining this block, if any. */
    public static Optional<String> protectedBy(BlockState state)
    {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        return id == null ? Optional.empty() : Optional.ofNullable(snapshot.protectedBlocks().get(id));
    }

    public static List<MachineSpec> machines(String kind)
    {
        return snapshot.machines().stream().filter(m -> m.kind().equals(kind)).toList();
    }

    public static List<MachineSpec> machines()
    {
        return snapshot.machines();
    }

    public static Optional<MachineSpec> machineFor(Block block)
    {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        return snapshot.machines().stream().filter(m -> m.blocks().contains(id)).findFirst();
    }
}
