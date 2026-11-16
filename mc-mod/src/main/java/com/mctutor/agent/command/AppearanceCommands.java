package com.mctutor.agent.command;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionAppearance;
import com.mctutor.agent.entity.CompanionEntity;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Optional;
import java.util.stream.Stream;

/** {@code /companion rename <name>} and {@code /companion skin <skin> [slim]}; the settings screen sends these. */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AppearanceCommands
{
    private AppearanceCommands()
    {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event)
    {
        event.getDispatcher().register(Commands.literal("companion")
                .then(Commands.literal("rename").then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(ctx -> change(ctx, StringArgumentType.getString(ctx, "name"), null, false))))
                .then(Commands.literal("skin").then(Commands.argument("skin", StringArgumentType.string())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Stream.of("steve", "alex", "ari", "efe", "kai",
                                "makena", "noor", "sunny", "zuri", "\"file:myskin\"", "\"player:Notch\""), builder))
                        .executes(ctx -> change(ctx, null, StringArgumentType.getString(ctx, "skin"), false))
                        .then(Commands.argument("slim", BoolArgumentType.bool())
                                .executes(ctx -> change(ctx, null, StringArgumentType.getString(ctx, "skin"),
                                        BoolArgumentType.getBool(ctx, "slim")))))));
    }

    private static int change(CommandContext<CommandSourceStack> context, String name, String skin, boolean slim)
            throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        Optional<String> error = CompanionAppearance.apply(companion, name == null ? "" : name,
                skin == null ? companion.skin() : skin, skin == null ? companion.slim() : slim);
        if (error.isPresent())
        {
            context.getSource().sendFailure(Component.literal("Refused: " + error.get()));
            return 0;
        }
        context.getSource().sendSuccess(() -> Component.literal(name != null
                ? "Your companion is now called " + companion.getName().getString() + "."
                : "Companion skin set to " + companion.skin() + (companion.slim() ? " (slim)" : "") + "."), false);
        return 1;
    }
}
