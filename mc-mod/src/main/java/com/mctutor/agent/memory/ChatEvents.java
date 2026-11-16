package com.mctutor.agent.memory;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.command.CompanionCommands;
import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;
import java.util.Optional;

/**
 * Chat addressed to the companion by name goes to {@link ChatService}: {@code "Alex, get me some
 * wood"}, {@code "@Alex hi"} or {@code "Alex: ..."}. The message still shows in chat as normal.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ChatEvents
{
    private ChatEvents()
    {
    }

    @SubscribeEvent
    public static void onChat(ServerChatEvent event)
    {
        ServerPlayer player = event.getPlayer();
        Optional<CompanionEntity> companion = CompanionCommands.findCompanion(player);
        if (companion.isEmpty())
        {
            return;
        }
        addressedText(companion.get().getName().getString(), event.getRawText())
                .ifPresent(text -> player.server.execute(() -> ChatService.handle(companion.get(), player, text)));
    }

    /** The message without the address, if it starts with the companion's name (or its first word). */
    public static Optional<String> addressedText(String name, String raw)
    {
        String message = raw.trim();
        if (message.startsWith("@"))
        {
            message = message.substring(1);
        }
        String lower = message.toLowerCase(Locale.ROOT);
        String full = name.toLowerCase(Locale.ROOT);
        String first = full.split("[\\s']")[0];
        for (String candidate : new String[]{full, first})
        {
            if (candidate.length() >= 2 && lower.startsWith(candidate))
            {
                String rest = message.substring(candidate.length());
                if (rest.isEmpty() || ",:，：! ".indexOf(rest.charAt(0)) >= 0)
                {
                    String text = rest.replaceFirst("^[,:，：!\\s]+", "").trim();
                    return text.isEmpty() ? Optional.empty() : Optional.of(text);
                }
            }
        }
        return Optional.empty();
    }
}
