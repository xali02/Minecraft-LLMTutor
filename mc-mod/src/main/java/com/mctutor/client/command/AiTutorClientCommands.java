package com.mctutor.client.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import com.mctutor.MCTutorMod;
import com.mctutor.client.context.ContextCollector;
import com.mctutor.client.context.ContextSerializer;
import com.mctutor.client.context.GameContext;
import com.mctutor.client.engine.tool.RecipeChainTool;
import com.mctutor.client.engine.tool.RecipesForItemTool;
import com.mctutor.client.engine.tool.ToolCall;
import com.mctutor.client.engine.tool.UsesOfItemTool;
import com.mctutor.client.engine.TutorEngine;
import com.mctutor.client.engine.AskResponse;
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

import java.util.List;
import java.util.stream.Collectors;

/**
 * Registers the {@code /aitutor} client command.
 * Forge entry layer: listens for command registration, dispatches player input.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class AiTutorClientCommands
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String COMMAND_NAME = "aitutor";

    private AiTutorClientCommands()
    {
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event){
        register(event.getDispatcher());
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher){
        dispatcher.register(
                Commands.literal(COMMAND_NAME)
                        .then(Commands.literal("quests")
                                .then(Commands.literal("rebuild")
                                        .executes(ctx -> rebuildQuests(null))
                                        .then(Commands.argument("modid", StringArgumentType.word())
                                                .executes(ctx -> rebuildQuests(StringArgumentType.getString(ctx, "modid"))))))
                        .then(Commands.argument("question", StringArgumentType.greedyString())
                                .executes(ctx -> runAsk(
                                        StringArgumentType.getString(ctx, "question"))))
        );
    }

    private static int rebuildQuests(String modId)
    {
        com.mctutor.client.quest.QuestClient.rebuild(modId,
                text -> sendPlayerMessage(Component.literal("[MCTutor] " + text)));
        return 1;
    }

    private static int runAsk(String question){
        LOGGER.info("aitutor triggered, question=\"{}\"", question);

        GameContext context = ContextCollector.collect();
        if (context == null)
        {
            sendPlayerMessage(Component.literal("[MCTutor] No player/world available (join a world first)."));
            LOGGER.warn("aitutor: collect() returned null");
            return 0;
        }

        String contextJson = ContextSerializer.serialize(context);
        LOGGER.info("aitutor context json: {}", contextJson);

        sendPlayerMessage(Component.literal("[MCTutor] Asking AI tutor..."));

        TutorEngine.ask(question, context, AiTutorClientCommands::onToolRound)
                .thenAccept(AiTutorClientCommands::onAskSuccess)
                .exceptionally(error -> {
                    onAskFailure(error);
                    return null;
                });

        return 1;
    }

    /**
     * Shows what the model decided to look up. Runs on an HTTP worker thread, so the chat write
     * hops back to the main thread.
     */
    private static void onToolRound(int round, List<ToolCall> calls)
    {
        String what = calls.stream()
                .map(AiTutorClientCommands::describe)
                .collect(Collectors.joining(", "));
        LOGGER.info("aitutor tool round {}: {}", round, what);
        Minecraft.getInstance().execute(
                () -> sendPlayerMessage(Component.literal("[MCTutor] Looking up " + what + "...")));
    }

    /**
     * Phrases one lookup for chat. Matching on the tools' own name constants keeps a renamed tool
     * a compile error rather than a silently generic message.
     */
    private static String describe(ToolCall call)
    {
        String target = call.argumentSummary();
        return switch (call.name())
        {
            case RecipesForItemTool.NAME -> "recipes for " + target;
            case UsesOfItemTool.NAME -> "uses of " + target;
            case RecipeChainTool.NAME -> "the full material chain for " + target;
            default -> call.name() + " (" + target + ")";
        };
    }

    /** May run on an HTTP worker thread; hop back to the game main thread for chat UI. */
    private static void onAskSuccess(AskResponse response)
    {
        Minecraft.getInstance().execute(() -> {
            sendPlayerMessage(Component.literal("[MCTutor] " + response.answer()));
            LOGGER.info("aitutor answer received, confidence={}", response.confidence());
        });
    }

    private static void onAskFailure(Throwable error)
    {
        Minecraft.getInstance().execute(() -> {
            String message = TutorEngine.friendlyError(error);
            sendPlayerMessage(Component.literal("[MCTutor] " + message));
            LOGGER.error("aitutor ask failed", error);
        });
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
