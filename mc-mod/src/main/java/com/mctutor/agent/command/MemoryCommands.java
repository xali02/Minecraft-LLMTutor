package com.mctutor.agent.command;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.memory.ChatService;
import com.mctutor.agent.memory.CompanionMemory;
import com.mctutor.agent.memory.MemoryStore;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** {@code /companion say|memory|remember|sethome}. */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MemoryCommands
{
    private MemoryCommands()
    {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event)
    {
        event.getDispatcher().register(Commands.literal("companion")
                .then(Commands.literal("say").then(Commands.argument("message", StringArgumentType.greedyString())
                        .executes(MemoryCommands::say)))
                .then(Commands.literal("memory").executes(MemoryCommands::show)
                        .then(Commands.literal("forget").then(Commands.argument("key", StringArgumentType.greedyString())
                                .executes(MemoryCommands::forget))))
                .then(Commands.literal("remember").then(Commands.argument("fact", StringArgumentType.greedyString())
                        .executes(MemoryCommands::remember)))
                .then(Commands.literal("sethome").executes(MemoryCommands::setHome)));
    }

    private static int say(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        ChatService.handle(companion, context.getSource().getPlayerOrException(), StringArgumentType.getString(context, "message"));
        return 1;
    }

    private static int show(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        CompanionMemory memory = MemoryStore.of(companion);
        StringBuilder out = new StringBuilder(companion.getName().getString() + " remembers ("
                + memory.facts().size() + " facts, " + memory.recent().size() + " recent lines):");
        memory.facts().forEach(f -> out.append("\n- [").append(f.key).append("] ").append(f.text));
        String block = memory.promptBlock(2000);
        int places = block.indexOf("Known places:");
        if (places >= 0)
        {
            out.append('\n').append(block.substring(places));
        }
        else if (!memory.summary().isBlank())
        {
            out.append("\nEarlier conversation: ").append(memory.summary());
        }
        String text = out.toString();
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static int forget(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        String key = StringArgumentType.getString(context, "key");
        boolean done = MemoryStore.of(companion).forget(key);
        MemoryStore.save(companion);
        context.getSource().sendSuccess(() -> Component.literal(done ? "Forgotten: " + key : "No memory with key " + key), false);
        return done ? 1 : 0;
    }

    private static int remember(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        String fact = StringArgumentType.getString(context, "fact");
        String key = "note." + Integer.toHexString(fact.toLowerCase(java.util.Locale.ROOT).hashCode());
        MemoryStore.of(companion).remember(key, fact, System.currentTimeMillis());
        MemoryStore.save(companion);
        context.getSource().sendSuccess(() -> Component.literal("Remembered [" + key + "]: " + fact), false);
        return 1;
    }

    private static int setHome(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        var pos = context.getSource().getPlayerOrException().blockPosition();
        MemoryStore.recordPlace(companion, "home", pos, "the user's home");
        context.getSource().sendSuccess(() -> Component.literal("Home set to " + pos.toShortString()), false);
        return 1;
    }
}
