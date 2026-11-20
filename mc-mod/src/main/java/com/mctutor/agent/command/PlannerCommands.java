package com.mctutor.agent.command;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.llm.LlmPlanner;
import com.mctutor.agent.task.AgentTask;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

/** {@code /companion do <instruction>}: natural-language goal planned by the LLM. */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PlannerCommands
{
    public static final int MAX_REPLANS = 3;

    private PlannerCommands()
    {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event)
    {
        event.getDispatcher().register(Commands.literal("companion")
                .then(Commands.literal("do").then(Commands.argument("instruction", StringArgumentType.greedyString())
                        .executes(PlannerCommands::plan))));
    }

    private static int plan(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        String instruction = StringArgumentType.getString(context, "instruction").trim();
        // "do now <goal>" drops the current task; plain "do <goal>" waits behind it.
        boolean now = instruction.toLowerCase(java.util.Locale.ROOT).startsWith("now ");
        String goal = now ? instruction.substring(4).trim() : instruction;
        LlmPlanner planner = LlmPlanner.fromConfig(thought -> companion.getServer().execute(() -> companion.say(thought)));
        AgentTask task = new AgentTask(goal, AgentTask.PRIORITY_NORMAL, List.of(), planner, MAX_REPLANS);
        CompanionCommands.submitAndReport(context.getSource(), companion, task, now);
        context.getSource().sendSuccess(() -> Component.literal("Planning: " + goal), false);
        return 1;
    }
}
