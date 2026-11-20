package com.mctutor.agent.command;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.combat.CombatEvaluator;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.memory.CompanionMemory;
import com.mctutor.agent.memory.MemoryStore;
import com.mctutor.agent.zone.ZonePolicy;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

/**
 * Behaviour settings kept in the companion's memory: where it may break and place blocks on its
 * own ({@code /companion zone ...}) and how readily it fights ({@code /companion stance ...}).
 */
@Mod.EventBusSubscriber(modid = MCTutorMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BehaviourCommands
{
    private BehaviourCommands()
    {
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event)
    {
        event.getDispatcher().register(Commands.literal("companion")
                .then(Commands.literal("zone")
                        .executes(BehaviourCommands::list)
                        .then(Commands.literal("list").executes(BehaviourCommands::list))
                        .then(Commands.literal("protect").then(Commands.argument("radius", IntegerArgumentType.integer(2, 128))
                                .executes(ctx -> add(ctx, ZonePolicy.Kind.PROTECTED, null))
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(ctx -> add(ctx, ZonePolicy.Kind.PROTECTED, StringArgumentType.getString(ctx, "name"))))))
                        .then(Commands.literal("free").then(Commands.argument("radius", IntegerArgumentType.integer(2, 128))
                                .executes(ctx -> add(ctx, ZonePolicy.Kind.FREE, null))
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(ctx -> add(ctx, ZonePolicy.Kind.FREE, StringArgumentType.getString(ctx, "name"))))))
                        .then(Commands.literal("remove").then(Commands.argument("name", StringArgumentType.word())
                                .executes(BehaviourCommands::remove)))
                        .then(Commands.literal("mode").then(Commands.argument("mode", StringArgumentType.word())
                                .suggests((ctx, builder) ->
                                {
                                    for (ZonePolicy.Mode mode : ZonePolicy.Mode.values())
                                    {
                                        builder.suggest(mode.id());
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(BehaviourCommands::mode))))
                .then(Commands.literal("stance")
                        .executes(ctx -> reply(ctx, "Stance: " + MemoryStore.of(CompanionCommands.requireCompanion(ctx)).stance()))
                        .then(Commands.argument("stance", StringArgumentType.word())
                                .suggests((ctx, builder) ->
                                {
                                    for (CombatEvaluator.Stance stance : CombatEvaluator.Stance.values())
                                    {
                                        builder.suggest(stance.name().toLowerCase(Locale.ROOT));
                                    }
                                    return builder.buildFuture();
                                })
                                .executes(BehaviourCommands::stance))));
    }

    private static int list(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionMemory memory = MemoryStore.of(CompanionCommands.requireCompanion(context));
        StringBuilder out = new StringBuilder("Zone mode: " + memory.zoneMode().id());
        if (memory.zoneList().isEmpty())
        {
            out.append("\nNo zones. Remembered places count as protected in auto mode.");
        }
        memory.zoneList().forEach(zone -> out.append("\n- ").append(zone.describe()));
        return reply(context, out.toString());
    }

    private static int add(CommandContext<CommandSourceStack> context, ZonePolicy.Kind kind, String name) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        ServerPlayer player = context.getSource().getPlayerOrException();
        int radius = IntegerArgumentType.getInteger(context, "radius");
        BlockPos at = player.blockPosition();
        CompanionMemory memory = MemoryStore.of(companion);
        String zoneName = name != null ? name.toLowerCase(Locale.ROOT)
                : kind.name().toLowerCase(Locale.ROOT) + "_" + (memory.zoneList().size() + 1);
        ZonePolicy.Zone zone = new ZonePolicy.Zone(zoneName, player.level().dimension().location().toString(),
                at.getX(), at.getY(), at.getZ(), radius, kind);
        memory.setZone(zone);
        MemoryStore.save(companion);
        return reply(context, "Zone set: " + zone.describe());
    }

    private static int remove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        String name = StringArgumentType.getString(context, "name").toLowerCase(Locale.ROOT);
        boolean removed = MemoryStore.of(companion).removeZone(name);
        MemoryStore.save(companion);
        return reply(context, removed ? "Removed zone " + name + "." : "No zone named " + name + ".");
    }

    private static int mode(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        String text = StringArgumentType.getString(context, "mode");
        ZonePolicy.Mode mode = ZonePolicy.Mode.parse(text).orElse(null);
        if (mode == null)
        {
            context.getSource().sendFailure(Component.literal("Unknown mode " + text + "; use strict, auto or free."));
            return 0;
        }
        MemoryStore.of(companion).setZoneMode(mode);
        MemoryStore.save(companion);
        return reply(context, "Zone mode: " + mode.id() + switch (mode)
        {
            case STRICT -> " (never breaks or places blocks to get somewhere, except in free zones)";
            case AUTO -> " (free in the wild; not near remembered places or player-built blocks)";
            case FREE -> " (anywhere except protected zones)";
        });
    }

    private static int stance(CommandContext<CommandSourceStack> context) throws CommandSyntaxException
    {
        CompanionEntity companion = CompanionCommands.requireCompanion(context);
        String text = StringArgumentType.getString(context, "stance");
        CombatEvaluator.Stance stance = CombatEvaluator.Stance.parse(text).orElse(null);
        if (stance == null)
        {
            context.getSource().sendFailure(Component.literal("Unknown stance " + text + "; use passive, defensive or aggressive."));
            return 0;
        }
        MemoryStore.of(companion).setStance(stance.name().toLowerCase(Locale.ROOT));
        MemoryStore.save(companion);
        return reply(context, "Stance: " + stance.name().toLowerCase(Locale.ROOT) + " (" + stance.meaning() + ")");
    }

    private static int reply(CommandContext<CommandSourceStack> context, String text)
    {
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }
}
