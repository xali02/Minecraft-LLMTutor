package com.mctutor.agent.command;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.adapter.AdapterRegistry;
import com.mctutor.agent.adapter.ModCapabilities;
import com.mctutor.agent.adapter.SmeltSkill;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

/** {@code /companion adapters [reload|<mod>]}, {@code /companion knowledge <query>} and {@code /companion smelt <item> <count> [kind]}. */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AdapterCommands
{
    private AdapterCommands()
    {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event)
    {
        event.getDispatcher().register(Commands.literal("companion")
                .then(Commands.literal("adapters")
                        .executes(AdapterCommands::list)
                        .then(Commands.literal("reload").executes(AdapterCommands::reload))
                        .then(Commands.argument("mod", StringArgumentType.word())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        ModList.get().getMods().stream().map(m -> m.getModId()), builder))
                                .executes(AdapterCommands::detail)))
                .then(Commands.literal("knowledge").then(Commands.argument("query", StringArgumentType.greedyString())
                        .executes(AdapterCommands::knowledge)))
                .then(Commands.literal("smelt").then(Commands.argument("item", ItemArgument.item(event.getBuildContext()))
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> smelt(ctx, "smelting"))
                                .then(Commands.argument("kind", StringArgumentType.word())
                                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                                AdapterRegistry.machines().stream().map(m -> m.kind()).distinct(), builder))
                                        .executes(ctx -> smelt(ctx, StringArgumentType.getString(ctx, "kind"))))))));
    }

    private static int list(CommandContext<CommandSourceStack> context)
    {
        StringBuilder out = new StringBuilder("Mod support (full/partial = adapter, auto = worked out from registries):");
        for (ModCapabilities.Profile profile : ModCapabilities.all(context.getSource().getLevel()))
        {
            out.append("\n- ").append(profile.summary());
        }
        AdapterRegistry.errors().forEach(error -> out.append("\n! adapter error: ").append(error));
        String text = out.toString();
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int detail(CommandContext<CommandSourceStack> context)
    {
        String mod = StringArgumentType.getString(context, "mod");
        ModCapabilities.Profile p = ModCapabilities.of(context.getSource().getLevel(), mod);
        StringBuilder out = new StringBuilder(p.name() + " " + p.version() + ": " + p.summary());
        if (!p.tools().isEmpty()) out.append("\ntools: ").append(String.join(", ", p.tools()));
        if (!p.weapons().isEmpty()) out.append("\nweapons: ").append(String.join(", ", p.weapons()));
        if (!p.ores().isEmpty()) out.append("\nores: ").append(String.join(", ", p.ores()));
        if (!p.hostiles().isEmpty()) out.append("\nhostile: ").append(String.join(", ", p.hostiles()));
        if (!p.recipeTypes().isEmpty()) out.append("\nrecipe types: ").append(p.recipeTypes());
        p.notes().forEach(note -> out.append("\nnote: ").append(note));
        String text = out.toString();
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int knowledge(CommandContext<CommandSourceStack> context)
    {
        String query = StringArgumentType.getString(context, "query");
        var level = context.getSource().getLevel();
        StringBuilder out = new StringBuilder("Top matches in " + com.mctutor.agent.knowledge.ModKnowledgeBase.size(level) + " documents:");
        com.mctutor.agent.knowledge.ModKnowledgeBase.search(level, query, 5).forEach(hit -> out.append("\n- ")
                .append(String.format(java.util.Locale.ROOT, "%.1f ", hit.score())).append(hit.doc().text()));
        String text = out.toString();
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int reload(CommandContext<CommandSourceStack> context)
    {
        int n = AdapterRegistry.reloadConfigDir();
        context.getSource().sendSuccess(() -> Component.literal("Loaded " + n + " adapter file(s) from "
                + AdapterRegistry.configDir()), false);
        return 1;
    }

    private static int smelt(CommandContext<CommandSourceStack> context, String kind) throws CommandSyntaxException
    {
        var companion = CompanionCommands.requireCompanion(context);
        CompanionCommands.runAndReport(context.getSource(), companion, new SmeltSkill(
                ItemArgument.getItem(context, "item").getItem(), IntegerArgumentType.getInteger(context, "count"), kind));
        return 1;
    }
}
