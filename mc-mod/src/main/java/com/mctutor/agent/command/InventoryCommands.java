package com.mctutor.agent.command;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.block.BlockInspector;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.TaskSteps;
import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mctutor.agent.skill.inventory.InventorySkills;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.blocks.BlockStateArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** {@code /companion mine|craft|inventory|inspect|equip|drop|deposit|withdraw}. Merged into the /companion tree. */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class InventoryCommands
{
    public static final int DEFAULT_SEARCH_RADIUS = 24;

    private InventoryCommands()
    {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event)
    {
        CommandBuildContext build = event.getBuildContext();
        event.getDispatcher().register(Commands.literal("companion")
                .then(Commands.literal("mine")
                        .then(Commands.argument("block", BlockStateArgument.block(build))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 256))
                                        .executes(InventoryCommands::mine))))
                .then(Commands.literal("craft").then(Commands.argument("item", ItemArgument.item(build))
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> retryable(ctx, () -> new com.mctutor.agent.crafting.CraftItemSkill(
                                        ItemArgument.getItem(ctx, "item").getItem(), IntegerArgumentType.getInteger(ctx, "count")))))))
                .then(Commands.literal("inventory").executes(InventoryCommands::inventory))
                .then(Commands.literal("inspect").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(InventoryCommands::inspect)))
                .then(Commands.literal("equip").then(Commands.argument("item", ItemArgument.item(build))
                        .executes(ctx -> run(ctx, InventorySkills.equip(ItemArgument.getItem(ctx, "item").getItem())))))
                .then(Commands.literal("drop").then(Commands.argument("item", ItemArgument.item(build))
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 2304))
                                .executes(ctx -> run(ctx, InventorySkills.drop(ItemArgument.getItem(ctx, "item").getItem(),
                                        IntegerArgumentType.getInteger(ctx, "count")))))))
                .then(Commands.literal("deposit").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(ctx -> run(ctx, InventorySkills.transfer(BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                null, Integer.MAX_VALUE, true)))))
                .then(Commands.literal("withdraw").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("item", ItemArgument.item(build))
                                .then(Commands.argument("count", IntegerArgumentType.integer(1, 2304))
                                        .executes(ctx -> run(ctx, InventorySkills.transfer(
                                                BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                ItemArgument.getItem(ctx, "item").getItem(),
                                                IntegerArgumentType.getInteger(ctx, "count"), false))))))));
    }

    /** A task whose step builds a fresh skill per attempt, so missing tools or materials can be fetched first. */
    static int retryable(CommandContext<CommandSourceStack> context, java.util.function.Supplier<com.mctutor.agent.skill.Skill> skill)
            throws CommandSyntaxException
    {
        String description = skill.get().describe();
        CompanionCommands.submitAndReport(context.getSource(), CompanionCommands.requireCompanion(context), AgentTask.single(
                description, AgentTask.PRIORITY_NORMAL, com.mctutor.agent.task.TaskStep.of(description, ctx -> skill.get())));
        return 1;
    }

    private static int run(CommandContext<CommandSourceStack> context, com.mctutor.agent.skill.Skill skill)
            throws CommandSyntaxException
    {
        CompanionCommands.runAndReport(context.getSource(), CompanionCommands.requireCompanion(context), skill);
        return 1;
    }

    private static int mine(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        BlockMatcher matcher = BlockMatcher.of(BlockStateArgument.getBlock(context, "block").getState().getBlock());
        int count = IntegerArgumentType.getInteger(context, "count");
        CompanionCommands.submitAndReport(context.getSource(), companion, AgentTask.single(
                "gather " + count + "x " + matcher.label(), AgentTask.PRIORITY_NORMAL,
                TaskSteps.gather(matcher, count, DEFAULT_SEARCH_RADIUS)));
        context.getSource().sendSuccess(() -> Component.literal("Gathering " + count + "x " + matcher.label() + "."), false);
        return 1;
    }

    private static int inventory(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        context.getSource().sendSuccess(() -> Component.literal(InventoryOps.describe(companion)), false);
        return 1;
    }

    private static int inspect(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        context.getSource().sendSuccess(() -> Component.literal(BlockInspector.inspect(companion, pos)), false);
        return 1;
    }
}
