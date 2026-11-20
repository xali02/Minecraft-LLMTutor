package com.mctutor.agent.navigation;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.MiningRules;
import com.mctutor.agent.skill.inventory.InventoryOps;
import com.mctutor.agent.zone.ZoneRules;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.List;
import java.util.Optional;

/**
 * Detour: reaches a position that plain walking cannot, by planning with {@link RoutePlanner} and
 * executing each action in the world: open doors, break blocks in the way, bridge gaps, build a
 * step, pillar up or dig down. Only the cheap filler blocks in {@link #SCAFFOLD} are placed, and
 * only where the {@link ZoneRules} allow changes. Each action is verified (position reached, block
 * gone or placed); a failed action triggers a fresh plan from where the companion stands.
 */
public final class RouteSkill implements Skill
{
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Filler blocks it may build with, cheapest first. */
    public static final List<Item> SCAFFOLD = List.of(Items.DIRT, Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.NETHERRACK,
            Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF, Items.STONE, Items.DEEPSLATE, Items.BLACKSTONE,
            Items.SANDSTONE, Items.COARSE_DIRT, Items.END_STONE);
    private static final int ACTION_TIMEOUT = 100;
    private static final int MAX_REPLANS = 3;
    private static final int SEARCH_RADIUS = 24;
    private static final int MAX_NODES = 6000;
    private static final double REACH = 4.5;

    private enum Phase { BREAK, PLACE, MOVE }

    private final BlockPos target;
    private final double range;
    private final DoorHelper doors = new DoorHelper();
    private RoutePlanner.Route route;
    private int index;
    private Phase phase = Phase.BREAK;
    private int actionTicks;
    private int replans;
    private float breakProgress;
    private BlockPos breaking;
    private int broke;
    private int placed;
    private int moves;
    private ZoneRules zones;
    private int pillarTicks;
    /** Ticks to wait for a jump to lift it before stepping up directly. */
    private static final int PILLAR_JUMP_TICKS = 15;

    /** Reach within {@code range} of the bottom centre of {@code target}, like {@code MoveToSkill}. */
    public RouteSkill(BlockPos target, double range)
    {
        this.target = target.immutable();
        this.range = Math.max(0.5, range);
    }

    @Override public String name() { return "detour"; }

    @Override
    public String describe()
    {
        return "detour to " + target.toShortString() + (route == null ? "" : " (" + route.summary() + ")");
    }

    @Override public int timeoutTicks() { return 20 * 90; }

    @Override
    public SkillResult start(AgentContext context)
    {
        zones = ZoneRules.of(context.companion());
        Optional<String> failure = plan(context);
        if (failure.isPresent())
        {
            return SkillResult.failure(FailureReason.UNREACHABLE, failure.get());
        }
        return route.actions().isEmpty() ? SkillResult.success("already within " + range + " of " + target.toShortString())
                : SkillResult.running();
    }

    /** Plans from the current feet position. Returns the reason when no route exists. */
    private Optional<String> plan(AgentContext context)
    {
        CompanionEntity companion = context.companion();
        WorldRouteGrid grid = new WorldRouteGrid(companion, zones, true);
        BlockPos feet = companion.blockPosition();
        if (!grid.cell(feet.getX(), feet.getY(), feet.getZ()).passable())
        {
            feet = feet.above(); // standing on a slab, path block or farmland
        }
        double cx = target.getX() + 0.5;
        double cy = target.getY();
        double cz = target.getZ() + 0.5;
        RoutePlanner.Limits limits = new RoutePlanner.Limits(MAX_NODES, Math.min(64, scaffoldCount(companion)), SEARCH_RADIUS);
        Optional<RoutePlanner.Route> found = RoutePlanner.plan(grid, new RoutePlanner.P(feet.getX(), feet.getY(), feet.getZ()),
                p -> p.distanceTo(cx, cy, cz) <= range, cx, cy, cz, limits);
        if (found.isEmpty())
        {
            return Optional.of("no route to " + target.toShortString() + " even with breaking or building (zone mode "
                    + zones.mode().id() + ", " + scaffoldCount(companion) + " filler block(s) carried"
                    + (zones.mayModify(target) ? "" : "; target area: " + zones.whyRestricted(target)) + ")");
        }
        route = found.get();
        index = 0;
        phase = Phase.BREAK;
        actionTicks = 0;
        LOGGER.info("Companion {} detour to {}: {} (expanded {})", companion.getId(), target.toShortString(),
                route.summary(), route.expanded());
        return Optional.empty();
    }

    @Override
    public SkillResult tick(AgentContext context)
    {
        CompanionEntity companion = context.companion();
        if (index >= route.actions().size())
        {
            doors.release(companion);
            return SkillResult.success("detour reached " + companion.blockPosition().toShortString() + ": " + moves
                    + " move(s), broke " + broke + ", placed " + placed + " block(s)");
        }
        RoutePlanner.Action action = route.actions().get(index);
        if (++actionTicks > ACTION_TIMEOUT)
        {
            return replan(context, "stalled on " + action.describe() + " (" + phase.name().toLowerCase() + " phase, at "
                    + String.format("%.2f %.2f %.2f", companion.getX(), companion.getY(), companion.getZ())
                    + (companion.onGround() ? "" : ", airborne") + ")");
        }
        BlockPos to = pos(action.to());
        doors.openNear(companion, to);
        doors.openNear(companion, to.above());
        doors.closeBehind(companion, false);
        companion.getLookControl().setLookAt(Vec3.atCenterOf(to));
        return switch (phase)
        {
            case BREAK -> breakNext(context, action);
            case PLACE -> place(context, action);
            case MOVE -> move(context, action);
        };
    }

    private SkillResult breakNext(AgentContext context, RoutePlanner.Action action)
    {
        CompanionEntity companion = context.companion();
        for (RoutePlanner.P p : action.breaks())
        {
            BlockPos pos = pos(p);
            BlockState state = context.level().getBlockState(pos);
            if (state.getCollisionShape(context.level(), pos).isEmpty())
            {
                continue; // already clear
            }
            if (WorldRouteGrid.isHazard(state) || MiningRules.isUnbreakable(state, context.level(), pos))
            {
                return replan(context, "cannot break " + pos.toShortString());
            }
            if (companion.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > REACH * REACH)
            {
                return replan(context, "block to break is out of reach at " + pos.toShortString());
            }
            if (!pos.equals(breaking))
            {
                breaking = pos;
                breakProgress = 0;
                MiningRules.bestTool(companion, state).ifPresent(tool -> InventoryOps.equipStack(companion, tool));
            }
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
            ItemStack tool = companion.mainHand();
            breakProgress += MiningRules.progressPerTick(state, context.level(), pos, tool);
            context.level().destroyBlockProgress(companion.getId(), pos, Math.min(9, (int) (breakProgress * 10)));
            if (context.gameTime() % 5 == 0)
            {
                companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            }
            if (breakProgress >= 1.0F)
            {
                context.level().destroyBlockProgress(companion.getId(), pos, -1);
                context.level().destroyBlock(pos, MiningRules.canHarvest(state, tool), companion);
                if (tool.isDamageableItem())
                {
                    tool.hurtAndBreak(1, companion, owner -> owner.broadcastBreakEvent(EquipmentSlot.MAINHAND));
                }
                breaking = null;
                broke++;
            }
            return SkillResult.running();
        }
        phase = Phase.PLACE;
        return SkillResult.running();
    }

    private SkillResult place(AgentContext context, RoutePlanner.Action action)
    {
        if (action.place() == null)
        {
            phase = Phase.MOVE;
            return SkillResult.running();
        }
        CompanionEntity companion = context.companion();
        BlockPos pos = pos(action.place());
        if (!context.level().getBlockState(pos).canBeReplaced())
        {
            phase = Phase.MOVE; // something is already there to stand on
            return SkillResult.running();
        }
        if (action.move() == RoutePlanner.Move.PILLAR)
        {
            Vec3 centre = Vec3.atBottomCenterOf(pos);
            double off = Math.hypot(companion.getX() - centre.x, companion.getZ() - centre.z);
            if (companion.getY() < pos.getY() + 1.0)
            {
                if (++pillarTicks <= PILLAR_JUMP_TICKS && off > 0.25)
                {
                    companion.getMoveControl().setWantedPosition(centre.x, companion.getY(), centre.z, 0.6);
                    return SkillResult.running();
                }
                if (pillarTicks > PILLAR_JUMP_TICKS)
                {
                    // The jump did not lift it (mob jumps are unreliable against a wall): step up, then place.
                    companion.moveTo(centre.x, pos.getY() + 1.0, centre.z, companion.getYRot(), companion.getXRot());
                }
                else
                {
                    if (companion.onGround())
                    {
                        companion.getJumpControl().jump();
                    }
                    return SkillResult.running(); // still rising
                }
            }
            pillarTicks = 0;
        }
        else if (companion.getBoundingBox().intersects(new AABB(pos)))
        {
            return replan(context, "standing where a block must go");
        }
        if (!context.level().getEntities(companion, new AABB(pos), entity -> entity.isAlive() && !entity.isSpectator()
                && entity.blocksBuilding).isEmpty())
        {
            return SkillResult.running(); // wait for the entity to move
        }
        Optional<ItemStack> filler = scaffold(companion);
        if (filler.isEmpty())
        {
            return SkillResult.failure(FailureReason.MISSING_MATERIALS, "ran out of filler blocks for the detour");
        }
        BlockState state = ((BlockItem) filler.get().getItem()).getBlock().defaultBlockState();
        context.level().setBlock(pos, state, 3);
        if (!context.level().getBlockState(pos).is(state.getBlock()))
        {
            return replan(context, "could not place a block at " + pos.toShortString());
        }
        filler.get().shrink(1);
        companion.backpack().setChanged();
        SoundType sound = state.getSoundType();
        context.level().playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F,
                sound.getPitch() * 0.8F);
        context.level().gameEvent(companion, GameEvent.BLOCK_PLACE, pos);
        companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        placed++;
        phase = Phase.MOVE;
        return SkillResult.running();
    }

    private SkillResult move(AgentContext context, RoutePlanner.Action action)
    {
        CompanionEntity companion = context.companion();
        BlockPos to = pos(action.to());
        double cx = to.getX() + 0.5;
        double cz = to.getZ() + 0.5;
        double horizontal = Math.hypot(companion.getX() - cx, companion.getZ() - cz);
        boolean grounded = companion.onGround() || companion.isInWater();
        if (horizontal < 0.35 && Math.abs(companion.getY() - to.getY()) < 0.6 && grounded)
        {
            moves++;
            index++;
            phase = Phase.BREAK;
            actionTicks = 0;
            return SkillResult.running();
        }
        if (action.move() == RoutePlanner.Move.DIG_DOWN || action.move() == RoutePlanner.Move.PILLAR)
        {
            companion.getMoveControl().setWantedPosition(cx, companion.getY(), cz, 0.6);
            return SkillResult.running();
        }
        companion.getMoveControl().setWantedPosition(cx, to.getY(), cz, 1.0);
        if (action.move() == RoutePlanner.Move.STEP_UP && companion.onGround() && horizontal < 1.3
                && companion.getY() < to.getY() - 0.4)
        {
            companion.getJumpControl().jump();
        }
        return SkillResult.running();
    }

    private SkillResult replan(AgentContext context, String why)
    {
        if (++replans > MAX_REPLANS)
        {
            return SkillResult.failure(FailureReason.UNREACHABLE, "detour gave up after " + MAX_REPLANS + " replans: " + why);
        }
        LOGGER.info("Companion {} detour replanning: {}", context.companion().getId(), why);
        context.level().destroyBlockProgress(context.companion().getId(), breaking == null ? BlockPos.ZERO : breaking, -1);
        breaking = null;
        Optional<String> failure = plan(context);
        return failure.<SkillResult>map(reason -> SkillResult.failure(FailureReason.UNREACHABLE, why + "; " + reason))
                .orElse(SkillResult.running());
    }

    static int scaffoldCount(CompanionEntity companion)
    {
        int total = 0;
        for (Item item : SCAFFOLD)
        {
            total += companion.countItem(item);
        }
        return total;
    }

    private static Optional<ItemStack> scaffold(CompanionEntity companion)
    {
        for (Item item : SCAFFOLD)
        {
            for (int i = 0; i < companion.backpack().getContainerSize(); i++)
            {
                ItemStack stack = companion.backpack().getItem(i);
                if (!stack.isEmpty() && stack.is(item))
                {
                    return Optional.of(stack);
                }
            }
        }
        return Optional.empty();
    }

    private static BlockPos pos(RoutePlanner.P p)
    {
        return new BlockPos(p.x(), p.y(), p.z());
    }

    @Override
    public void stop(AgentContext context)
    {
        CompanionEntity companion = context.companion();
        if (breaking != null)
        {
            context.level().destroyBlockProgress(companion.getId(), breaking, -1);
        }
        companion.getMoveControl().setWantedPosition(companion.getX(), companion.getY(), companion.getZ(), 0.0);
        doors.release(companion);
    }
}
