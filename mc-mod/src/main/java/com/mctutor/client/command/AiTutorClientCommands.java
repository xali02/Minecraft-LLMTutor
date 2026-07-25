package com.mctutor.client.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import com.mctutor.MCTutorMod;
import com.mctutor.client.context.ContextCollector;
import com.mctutor.client.context.ContextSerializer;
import com.mctutor.client.context.GameContext;
import com.mctutor.client.http.AiEngineClient;
import com.mctutor.client.http.AskResponse;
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
                        .then(Commands.argument("question", StringArgumentType.greedyString())
                                .executes(ctx -> runAsk(
                                        StringArgumentType.getString(ctx, "question"))))
        );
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

        sendPlayerMessage(Component.literal("[MCTutor] Sending question to AI Engine..."));

        AiEngineClient.ask(question, context)
                .thenAccept(AiTutorClientCommands::onAskSuccess)
                .exceptionally(error -> {
                    onAskFailure(error);
                    return null;
                });

        return 1;
    }

    /** Runs on an HTTP worker thread; must hop back to the game main thread for chat UI. */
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
            String message = AiEngineClient.friendlyError(error);
            sendPlayerMessage(Component.literal("[MCTutor] " + message));
            LOGGER.error("aitutor HTTP failed", error);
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
