package com.mctutor.agent.command;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.building.Blueprint;
import com.mctutor.agent.building.BuildSkill;
import com.mctutor.agent.building.PrepareMaterialsSkill;
import com.mctutor.agent.building.SiteFinder;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.TaskStep;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** {@code /companion build house [w d h]} and {@code /companion repair}. */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BuildCommands
{
    private record Built(Blueprint blueprint, BlockPos origin)
    {
    }

    private static final Map<UUID, Built> LAST_BUILT = new ConcurrentHashMap<>();

    private BuildCommands()
    {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event)
    {
        event.getDispatcher().register(Commands.literal("companion")
                .then(Commands.literal("build").then(Commands.literal("house")
                        .executes(ctx -> house(ctx, 5, 5, 3))
                        .then(Commands.argument("width", IntegerArgumentType.integer(3, 12))
                                .then(Commands.argument("depth", IntegerArgumentType.integer(3, 12))
                                        .then(Commands.argument("height", IntegerArgumentType.integer(2, 6))
                                                .executes(ctx -> house(ctx, IntegerArgumentType.getInteger(ctx, "width"),
                                                        IntegerArgumentType.getInteger(ctx, "depth"),
                                                        IntegerArgumentType.getInteger(ctx, "height"))))))))
                .then(Commands.literal("repair").executes(BuildCommands::repair)));
    }

    /** Gather and craft materials, pick a site near the player, build, and verify. */
    public static AgentTask houseTask(CompanionEntity companion, Blueprint blueprint, BlockPos near, int w, int d, int h)
    {
        TaskStep prepare = TaskStep.of("prepare materials", ctx -> new PrepareMaterialsSkill(blueprint.materials()));
        TaskStep build = TaskStep.of("build " + blueprint.name(), ctx -> SiteFinder.find(ctx.level(), near, w, d, h + 2, 12)
                .<Skill>map(origin ->
                {
                    LAST_BUILT.put(companion.getUUID(), new Built(blueprint, origin));
                    return new BuildSkill(blueprint, origin, false);
                })
                .orElseGet(() -> failing("no flat free site within 12 blocks")));
        return new AgentTask("build " + blueprint.name(), AgentTask.PRIORITY_NORMAL, List.of(prepare, build), null, 0)
                .onFinished(done ->
                {
                    Built built = LAST_BUILT.get(companion.getUUID());
                    if (done.state() == AgentTask.State.COMPLETED && built != null)
                    {
                        com.mctutor.agent.memory.MemoryStore.recordPlace(companion, built.blueprint().name(), built.origin(), "built by me");
                    }
                });
    }

    private static int house(CommandContext<CommandSourceStack> context, int w, int d, int h) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        Blueprint blueprint = Blueprint.house(w, d, h, Blocks.OAK_PLANKS, Blocks.OAK_DOOR);
        BlockPos near = context.getSource().getPlayerOrException().blockPosition();
        CompanionCommands.submitAndReport(context.getSource(), companion, houseTask(companion, blueprint, near, w, d, h));
        context.getSource().sendSuccess(() -> Component.literal("Building " + blueprint.name() + " (materials: "
                + blueprint.materials().values().stream().mapToInt(Integer::intValue).sum() + " items)."), false);
        return 1;
    }

    private static int repair(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        Built last = LAST_BUILT.get(companion.getUUID());
        if (last == null)
        {
            context.getSource().sendFailure(Component.literal("Nothing built yet to repair."));
            return 0;
        }
        CompanionCommands.runAndReport(context.getSource(), companion, new BuildSkill(last.blueprint(), last.origin(), true));
        return 1;
    }

    private static Skill failing(String why)
    {
        return new Skill()
        {
            @Override public String name() { return "build_structure"; }
            @Override public String describe() { return "build_structure (no site)"; }
            @Override public int timeoutTicks() { return 5; }
            @Override public SkillResult start(com.mctutor.agent.AgentContext c) { return SkillResult.failure(FailureReason.NOT_FOUND, why); }
            @Override public SkillResult tick(com.mctutor.agent.AgentContext c) { return start(c); }
        };
    }
}
