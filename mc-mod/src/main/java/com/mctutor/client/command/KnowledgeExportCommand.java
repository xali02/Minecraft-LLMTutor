package com.mctutor.client.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import com.mctutor.MCTutorMod;
import com.mctutor.client.knowledge.KnowledgeExporter;
import com.mctutor.client.knowledge.KnowledgeIndex;
import com.mctutor.client.knowledge.KnowledgeManifest;
import com.mctutor.client.knowledge.KnowledgePack;
import com.mctutor.client.knowledge.KnowledgePaths;
import com.mctutor.client.knowledge.KnowledgeStore;
import com.mctutor.client.knowledge.RecipeChain;
import com.mctutor.client.knowledge.RecipeRecord;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/**
 * {@code /mctutor export} writes the knowledge pack; {@code /mctutor query} probes the index.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class KnowledgeExportCommand
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ROOT = "mctutor";
    private static final int QUERY_PREVIEW = 8;

    private KnowledgeExportCommand()
    {
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event)
    {
        register(event.getDispatcher());
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher)
    {
        dispatcher.register(
                Commands.literal(ROOT)
                        .then(Commands.literal("export")
                                .executes(ctx -> runExport()))
                        .then(Commands.literal("query")
                                .then(Commands.argument("id", StringArgumentType.greedyString())
                                        .executes(ctx -> runQuery(
                                                StringArgumentType.getString(ctx, "id"))))));
    }

    private static int runExport()
    {
        if (Minecraft.getInstance().level == null)
        {
            sendPlayerMessage(Component.literal("[MCTutor] No world loaded. Join a world first."));
            return 0;
        }

        sendPlayerMessage(Component.literal("[MCTutor] Exporting knowledge pack..."));
        long started = System.nanoTime();
        try
        {
            KnowledgePack pack = KnowledgeExporter.exportToDefaultDir();
            if (pack == null)
            {
                sendPlayerMessage(Component.literal("[MCTutor] Export failed: no client level."));
                return 0;
            }

            Path dir = KnowledgePaths.exportDir();
            KnowledgeStore.set(KnowledgeIndex.load(dir));

            long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
            KnowledgeManifest manifest = pack.manifest();
            LOGGER.info(
                    "mctutor export: recipes={} tags={} advancements={} fingerprint={} elapsedMs={} dir={}",
                    manifest.recipeCount(),
                    manifest.tagCount(),
                    manifest.advancementCount(),
                    manifest.modpackFingerprint(),
                    elapsedMs,
                    dir.toAbsolutePath());

            sendPlayerMessage(Component.literal(
                    "[MCTutor] Exported " + manifest.recipeCount() + " recipes, "
                            + manifest.tagCount() + " tags, "
                            + manifest.advancementCount() + " advancements in "
                            + elapsedMs + " ms."));
            sendPlayerMessage(Component.literal("[MCTutor] Pack: " + dir.toAbsolutePath()));
            sendPlayerMessage(Component.literal(
                    "[MCTutor] Fingerprint: " + shortFingerprint(manifest.modpackFingerprint())));
            return 1;
        }
        catch (Exception error)
        {
            LOGGER.error("mctutor export failed", error);
            sendPlayerMessage(Component.literal("[MCTutor] Export failed: " + error.getMessage()));
            return 0;
        }
    }

    private static int runQuery(String rawId)
    {
        String id = rawId == null ? "" : rawId.trim();
        if (id.isEmpty())
        {
            sendPlayerMessage(Component.literal("[MCTutor] Usage: /mctutor query <item or tag id>"));
            return 0;
        }

        KnowledgeIndex index;
        try
        {
            index = KnowledgeStore.getOrLoad(KnowledgePaths.exportDir());
        }
        catch (Exception error)
        {
            sendPlayerMessage(Component.literal(
                    "[MCTutor] No knowledge pack loaded. Run /mctutor export first."));
            LOGGER.warn("mctutor query: failed to load index: {}", error.toString());
            return 0;
        }

        List<RecipeRecord> asResult = index.recipesByResult(id);
        List<RecipeRecord> asIngredient = index.recipesByIngredient(id);
        List<RecipeRecord> asTagSlot = index.recipesByIngredientTag(id);
        RecipeChain chain = index.recipeChain(id);

        sendPlayerMessage(Component.literal("[MCTutor] Query " + id));
        sendPlayerMessage(Component.literal(
                "  produces: " + asResult.size()
                        + "  used as item: " + asIngredient.size()
                        + "  used as tag: " + asTagSlot.size()));
        index.tag(id).ifPresent(record -> sendPlayerMessage(Component.literal(
                "  tag[" + record.registry() + "] members=" + record.members().size()
                        + previewIds(record.members()))));

        if (!asResult.isEmpty())
        {
            sendPlayerMessage(Component.literal("  result recipes:" + previewRecipes(asResult)));
        }
        if (!chain.recipes().isEmpty())
        {
            sendPlayerMessage(Component.literal(
                    "  chain depth=" + chain.depthReached()
                            + " recipes=" + chain.recipes().size()
                            + (chain.truncated() ? " truncated" : "")
                            + previewRecipes(chain.recipes())));
        }

        if (!index.matchesFingerprint(KnowledgeExporter.currentFingerprint()))
        {
            sendPlayerMessage(Component.literal(
                    "[MCTutor] Warning: pack fingerprint does not match the current mod list. Re-export."));
        }
        return 1;
    }

    private static String previewRecipes(List<RecipeRecord> recipes)
    {
        return recipes.stream()
                .limit(QUERY_PREVIEW)
                .map(RecipeRecord::id)
                .collect(Collectors.joining(", ", " ", recipes.size() > QUERY_PREVIEW ? "…" : ""));
    }

    private static String previewIds(List<String> ids)
    {
        if (ids.isEmpty())
        {
            return "";
        }
        return ids.stream()
                .limit(QUERY_PREVIEW)
                .collect(Collectors.joining(", ", " [", ids.size() > QUERY_PREVIEW ? "…]" : "]"));
    }

    private static String shortFingerprint(String fingerprint)
    {
        if (fingerprint == null || fingerprint.isEmpty())
        {
            return "(empty)";
        }
        return fingerprint.length() <= 16 ? fingerprint : fingerprint.substring(0, 16) + "…";
    }

    private static void sendPlayerMessage(Component message)
    {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null)
        {
            LOGGER.warn("Cannot send chat message, player is null: {}", message.getString());
            return;
        }
        player.sendSystemMessage(message);
    }
}
