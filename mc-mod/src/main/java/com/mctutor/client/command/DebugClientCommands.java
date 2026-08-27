package com.mctutor.client.command;
import com.mctutor.client.context.ContextSerializer;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.logging.LogUtils;
import com.mctutor.MCTutorMod;
import com.mctutor.client.context.ContextCollector;
import com.mctutor.client.context.GameContext;
import com.mctutor.client.engine.ChatMessage;
import com.mctutor.client.engine.PromptBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

import java.util.List;

/**
 * Temporary client-only debug command for verifying {@link ContextCollector}.
 * Remove or disable before release milestones.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class DebugClientCommands
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String COMMAND_NAME = "mctutordebug";

    /** Placeholder question: only the context sections matter for size measurement. */
    private static final String DEBUG_QUESTION = "(debug: prompt size probe)";

    private DebugClientCommands()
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
                Commands.literal(COMMAND_NAME)
                        .executes(ctx -> runDebugCollect(ctx.getSource()))
        );
    }

    private static int runDebugCollect(CommandSourceStack source)
    {
        GameContext context = ContextCollector.collect();

        if (context == null)
        {
            Component message = Component.literal("[MCTutor] No player/world available (join a world first).");
            source.sendFailure(message);
            LOGGER.warn("mctutordebug: collect() returned null");
            return 0;
        }

        String json = ContextSerializer.serialize(context);
        LOGGER.info("mctutordebug context json: {}", json);

        int promptChars = logRenderedPrompt(context);
        source.sendSuccess(
                () -> Component.literal("[MCTutor] context JSON + prompt (" + promptChars
                        + " chars) logged (see latest.log)"),
                false);
        return 1;
    }

    /**
     * Renders the prompt the way {@code /aitutor} would, so the wire payload above can be
     * compared against what the model actually receives. {@code PromptBuilder} logs the
     * per-section character breakdown itself at DEBUG level.
     *
     * @return the rendered user message length in characters
     */
    private static int logRenderedPrompt(GameContext context)
    {
        List<ChatMessage> messages = PromptBuilder.buildMessages(DEBUG_QUESTION, context);
        ChatMessage userMessage = messages.get(messages.size() - 1);
        LOGGER.info("mctutordebug rendered user message ({} chars):\n{}",
                userMessage.content().length(), userMessage.content());
        return userMessage.content().length();
    }
}
