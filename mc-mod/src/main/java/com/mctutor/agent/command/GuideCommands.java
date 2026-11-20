package com.mctutor.agent.command;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.knowledge.guide.GuideSection;
import com.mctutor.agent.knowledge.guide.ModGuides;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/**
 * {@code /companion guides}: which loaded mods have guides, which do not ({@code missing}), a
 * search ({@code search <query>}) and {@code reload} after editing the config folder. The missing
 * list is also logged when the server starts.
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GuideCommands
{
    private GuideCommands()
    {
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event)
    {
        ModGuides.reportCoverage();
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event)
    {
        event.getDispatcher().register(Commands.literal("companion")
                .then(Commands.literal("guides")
                        .executes(GuideCommands::list)
                        .then(Commands.literal("missing").executes(GuideCommands::missing))
                        .then(Commands.literal("reload").requires(s -> s.hasPermission(2)).executes(GuideCommands::reload))
                        .then(Commands.literal("search").then(Commands.argument("query", StringArgumentType.greedyString())
                                .executes(GuideCommands::search)))));
    }

    private static int list(CommandContext<CommandSourceStack> context)
    {
        var library = ModGuides.library();
        List<String> installed = library.mods().stream().filter(ModGuides::installed).toList();
        String text = "Guides (" + library.size() + " passages) for: " + (installed.isEmpty() ? "none" : String.join(", ", installed))
                + ". Your own notes go in " + ModGuides.userFolder() + "/<modid>/ (with a sources.md).";
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return installed.size();
    }

    private static int missing(CommandContext<CommandSourceStack> context)
    {
        List<String> missing = ModGuides.missing();
        String text = missing.isEmpty() ? "Every loaded mod has a guide (or is listed as skipped)."
                : "Loaded mods without a guide: " + String.join(", ", missing);
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return missing.size();
    }

    private static int reload(CommandContext<CommandSourceStack> context)
    {
        ModGuides.reload();
        int size = ModGuides.library().size();
        context.getSource().sendSuccess(() -> Component.literal("Reloaded " + size + " guide passages."), false);
        return size;
    }

    private static int search(CommandContext<CommandSourceStack> context)
    {
        String query = StringArgumentType.getString(context, "query");
        List<GuideSection> hits = ModGuides.search(query, 3);
        if (hits.isEmpty())
        {
            context.getSource().sendFailure(Component.literal("No guide passage matches '" + query + "'."));
            return 0;
        }
        hits.forEach(hit -> context.getSource().sendSuccess(() -> Component.literal(hit.render(300)), false));
        return hits.size();
    }
}
