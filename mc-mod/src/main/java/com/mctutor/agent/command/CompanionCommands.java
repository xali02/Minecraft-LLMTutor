package com.mctutor.agent.command;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.AgentRegistry;
import com.mctutor.agent.entity.CompanionEntity;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.TaskStep;
import com.mctutor.agent.skill.movement.FollowEntitySkill;
import com.mctutor.agent.skill.movement.MoveToSkill;
import com.mctutor.agent.skill.movement.SimpleMovementSkills;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Optional;

/** Server-side {@code /companion} command tree. Runs on the server thread. */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class CompanionCommands
{
    private CompanionCommands()
    {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event)
    {
        register(event.getDispatcher());
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher)
    {
        dispatcher.register(Commands.literal("companion")
                .then(Commands.literal("summon").executes(CompanionCommands::summon))
                .then(Commands.literal("dismiss").executes(CompanionCommands::dismiss))
                .then(Commands.literal("status").executes(ctx -> reply(ctx, requireCompanion(ctx).brain().tasks().describe()
                        + "\n  observed: " + requireCompanion(ctx).brain().context().observer().describe())))
                .then(Commands.literal("pause").executes(ctx -> reply(ctx,
                        requireCompanion(ctx).brain().tasks().pause() ? "Paused." : "Nothing to pause.")))
                .then(Commands.literal("resume").executes(ctx -> reply(ctx,
                        requireCompanion(ctx).brain().tasks().resume() ? "Resumed." : "Nothing paused.")))
                .then(Commands.literal("cancel").executes(ctx -> reply(ctx,
                        requireCompanion(ctx).brain().tasks().cancel("cancelled by player") ? "Cancelled." : "No active task.")))
                .then(Commands.literal("follow").executes(CompanionCommands::follow))
                .then(Commands.literal("come").executes(CompanionCommands::come))
                .then(Commands.literal("stop").executes(CompanionCommands::stop))
                .then(Commands.literal("goto").then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(CompanionCommands::goTo))));
    }

    /** The player's companion in the player's current level, if one exists. */
    public static Optional<CompanionEntity> findCompanion(ServerPlayer player)
    {
        ServerLevel level = player.serverLevel();
        List<? extends CompanionEntity> mine = level.getEntities(AgentRegistry.COMPANION.get(),
                companion -> companion.isAlive() && companion.ownerId().map(player.getUUID()::equals).orElse(false));
        return mine.stream().<CompanionEntity>map(c -> c).min((a, b) -> Double.compare(a.distanceToSqr(player), b.distanceToSqr(player)));
    }

    /** The player's companion in a loaded level other than the player's. */
    public static Optional<CompanionEntity> findCompanionElsewhere(ServerPlayer player)
    {
        for (ServerLevel level : player.server.getAllLevels())
        {
            if (level == player.serverLevel())
            {
                continue;
            }
            for (CompanionEntity companion : level.getEntities(AgentRegistry.COMPANION.get(),
                    c -> c.isAlive() && c.ownerId().map(player.getUUID()::equals).orElse(false)))
            {
                return Optional.of(companion);
            }
        }
        return Optional.empty();
    }

    public static CompanionEntity requireCompanion(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException
    {
        ServerPlayer player = context.getSource().getPlayerOrException();
        return findCompanion(player).orElseThrow(() -> new CommandSyntaxException(null,
                Component.literal("You have no companion here. Use /companion summon.")));
    }

    private static int summon(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        ServerPlayer player = context.getSource().getPlayerOrException();
        Optional<CompanionEntity> existing = findCompanion(player).or(() -> findCompanionElsewhere(player));
        if (existing.isPresent())
        {
            boolean moved = com.mctutor.agent.entity.CompanionTravel.bringTo(existing.get(), player.serverLevel(), player.position()).isPresent();
            context.getSource().sendSuccess(() -> Component.literal(moved ? "Companion teleported to you." : "Could not bring the companion here."), false);
            return moved ? 1 : 0;
        }
        CompanionEntity companion = AgentRegistry.COMPANION.get().spawn(player.serverLevel(),
                player.blockPosition(), MobSpawnType.COMMAND);
        if (companion == null)
        {
            context.getSource().sendFailure(Component.literal("Could not spawn the companion here."));
            return 0;
        }
        companion.setOwner(player);
        companion.setCustomName(Component.literal(player.getGameProfile().getName() + "'s Companion"));
        context.getSource().sendSuccess(() -> Component.literal("Companion summoned."), false);
        return 1;
    }

    private static int dismiss(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = requireCompanion(context);
        companion.discard();
        context.getSource().sendSuccess(() -> Component.literal("Companion dismissed."), false);
        return 1;
    }

    private static int reply(CommandContext<CommandSourceStack> context, String text)
    {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    /** Submits a one-skill task and reports its verified outcome to the command source. */
    static void runAndReport(CommandSourceStack source, CompanionEntity companion, Skill skill)
    {
        submitAndReport(source, companion, AgentTask.single(skill.describe(), AgentTask.PRIORITY_NORMAL,
                TaskStep.once(skill)));
    }

    static void submitAndReport(CommandSourceStack source, CompanionEntity companion, AgentTask task)
    {
        submitAndReport(source, companion, task, false);
    }

    /** {@code replace}: a direct order that cancels the current task instead of waiting behind it. */
    static void submitAndReport(CommandSourceStack source, CompanionEntity companion, AgentTask task, boolean replace)
    {
        task.onFinished(done -> source.sendSystemMessage(Component.literal(
                "[task #" + done.id() + " " + done.state() + "] " + done.outcome())));
        boolean busy = companion.brain().tasks().active().isPresent();
        companion.brain().tasks().submit(task, replace);
        if (busy && !replace && companion.brain().tasks().queued().contains(task))
        {
            source.sendSuccess(() -> Component.literal("Queued after the current task (#" + task.id() + "); /companion cancel skips the current one."), false);
        }
    }

    private static int follow(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = requireCompanion(context);
        ServerPlayer player = context.getSource().getPlayerOrException();
        submitAndReport(context.getSource(), companion, AgentTask.single("follow " + player.getGameProfile().getName(),
                AgentTask.PRIORITY_NORMAL, TaskStep.once(new FollowEntitySkill(player, 3.0, false))).openEnded(), true);
        context.getSource().sendSuccess(() -> Component.literal("Following you."), false);
        return 1;
    }

    private static int come(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = requireCompanion(context);
        ServerPlayer player = context.getSource().getPlayerOrException();
        submitAndReport(context.getSource(), companion, AgentTask.single("come to " + player.getGameProfile().getName(),
                AgentTask.PRIORITY_NORMAL, TaskStep.once(new FollowEntitySkill(player, 2.5, true))), true);
        return 1;
    }

    private static int stop(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = requireCompanion(context);
        companion.brain().tasks().cancelAll("stopped by player");
        companion.getNavigation().stop();
        return reply(context, "Stopped and cleared all tasks.");
    }

    private static int goTo(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = requireCompanion(context);
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(context, "pos");
        submitAndReport(context.getSource(), companion, AgentTask.single("go to " + pos.toShortString(),
                AgentTask.PRIORITY_NORMAL, TaskStep.of("go to " + pos.toShortString(), ctx -> MoveToSkill.toPosition(pos))), true);
        return 1;
    }
}
