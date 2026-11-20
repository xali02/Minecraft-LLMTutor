package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.crafting.CraftItemSkill;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.memory.MemoryStore;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.movement.MoveToSkill;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.TaskStep;
import com.mctutor.agent.zone.ZonePolicy;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Getting to things that plain walking cannot reach: through doors and gates, up a ledge, into a
 * sealed room (and not when zones forbid it), plus the stance and prerequisite behaviour that keep
 * a multi-step job going. They run in their own batches: a companion that wanders off to gather or
 * break in would otherwise pick up loose items in the arenas of other tests running beside it.
 */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NavigationGameTests
{
    private NavigationGameTests()
    {
    }

    /** A wall across the arena (and a little beyond it) at x = 8. */
    private static void wall(GameTestHelper helper, BlockState block, int height)
    {
        for (int z = -2; z <= 17; z++)
        {
            for (int y = 2; y < 2 + height; y++)
            {
                helper.setBlock(new BlockPos(8, y, z), block);
            }
        }
    }

    private static AtomicReference<SkillResult> moveTo(CompanionEntity companion, GameTestHelper helper, BlockPos rel)
    {
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(MoveToSkill.toPosition(helper.absolutePos(rel)), result::set);
        return result;
    }

    private static void assertSucceeded(GameTestHelper helper, AtomicReference<SkillResult> result)
    {
        SkillResult done = result.get();
        helper.assertTrue(done != null, "still moving");
        helper.assertTrue(done.succeeded(), "move failed: " + done);
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 600, batch = "navigation")
    public static void walksThroughAClosedDoorAndShutsIt(GameTestHelper helper)
    {
        wall(helper, Blocks.STONE.defaultBlockState(), 4);
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        helper.setBlock(new BlockPos(8, 2, 8), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        helper.setBlock(new BlockPos(8, 3, 8), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 8));
        AtomicReference<SkillResult> result = moveTo(companion, helper, new BlockPos(13, 2, 8));
        TestSpawns.succeedAndRemove(helper, () ->
        {
            assertSucceeded(helper, result);
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(8, 2, 7));
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(8, 2, 9));
            helper.assertTrue(!helper.getBlockState(new BlockPos(8, 2, 8)).getValue(DoorBlock.OPEN), "door left open");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 600, batch = "navigation")
    public static void opensAFenceGate(GameTestHelper helper)
    {
        wall(helper, Blocks.OAK_FENCE.defaultBlockState(), 1);
        helper.setBlock(new BlockPos(8, 2, 8), Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING, Direction.EAST));
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 8));
        AtomicReference<SkillResult> result = moveTo(companion, helper, new BlockPos(13, 2, 8));
        TestSpawns.succeedAndRemove(helper, () ->
        {
            assertSucceeded(helper, result);
            helper.assertBlockPresent(Blocks.OAK_FENCE, new BlockPos(8, 2, 7));
            helper.assertTrue(!helper.getBlockState(new BlockPos(8, 2, 8)).getValue(FenceGateBlock.OPEN), "gate left open");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 1600, batch = "navigation")
    public static void buildsUpOntoATwoBlockLedge(GameTestHelper helper)
    {
        for (int x = 11; x <= 14; x++)
        {
            for (int z = 6; z <= 10; z++)
            {
                helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
                helper.setBlock(new BlockPos(x, 3, z), Blocks.STONE);
            }
        }
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(4, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.DIRT, 6));
        AtomicReference<SkillResult> result = moveTo(companion, helper, new BlockPos(12, 4, 8));
        TestSpawns.succeedAndRemove(helper, () ->
        {
            assertSucceeded(helper, result);
            helper.assertTrue(companion.getY() >= helper.absolutePos(new BlockPos(12, 4, 8)).getY() - 0.1,
                    "not on top of the ledge: y=" + companion.getY());
        });
    }

    /** A closed stone room with the target inside. */
    private static void sealedRoom(GameTestHelper helper)
    {
        for (int x = 10; x <= 14; x++)
        {
            for (int z = 6; z <= 10; z++)
            {
                for (int y = 2; y <= 5; y++)
                {
                    boolean shell = x == 10 || x == 14 || z == 6 || z == 10 || y == 5;
                    helper.setBlock(new BlockPos(x, y, z), shell ? Blocks.STONE : Blocks.AIR);
                }
            }
        }
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 1600, batch = "navigation")
    public static void breaksIntoASealedRoom(GameTestHelper helper)
    {
        sealedRoom(helper);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.STONE_PICKAXE));
        AtomicReference<SkillResult> result = moveTo(companion, helper, new BlockPos(12, 2, 8));
        TestSpawns.succeedAndRemove(helper, () ->
        {
            assertSucceeded(helper, result);
            helper.assertTrue(result.get().message().contains("broke"), "expected a detour that broke in: " + result.get());
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 1200, batch = "navigation")
    public static void strictZoneModeLeavesTheRoomIntact(GameTestHelper helper)
    {
        sealedRoom(helper);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.STONE_PICKAXE));
        MemoryStore.of(companion).setZoneMode(ZonePolicy.Mode.STRICT);
        AtomicReference<SkillResult> result = moveTo(companion, helper, new BlockPos(12, 2, 8));
        TestSpawns.succeedAndRemove(helper, () ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "still moving");
            helper.assertTrue(done.failureReason().orElse(null) == FailureReason.UNREACHABLE, "expected UNREACHABLE, got " + done);
            for (int x = 10; x <= 14; x++)
            {
                helper.assertBlockPresent(Blocks.STONE, new BlockPos(x, 2, 6));
                helper.assertBlockPresent(Blocks.STONE, new BlockPos(x, 3, 6));
            }
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(10, 2, 8));
            helper.assertBlockPresent(Blocks.STONE, new BlockPos(10, 3, 8));
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 600, batch = "navigation")
    public static void defensiveStanceKeepsWorkingPastAnIdleZombie(GameTestHelper helper)
    {
        Zombie zombie = TestSpawns.spawn(helper, EntityType.ZOMBIE, new BlockPos(13, 2, 3));
        zombie.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.setNoAi(true);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(2, 2, 3));
        companion.backpack().addItem(new ItemStack(Items.IRON_SWORD));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        AgentTask walk = AgentTask.single("walk across", AgentTask.PRIORITY_NORMAL,
                TaskStep.of("walk across", ctx -> MoveToSkill.toPosition(helper.absolutePos(new BlockPos(3, 2, 13)))));
        walk.onFinished(done -> result.set(done.state() == AgentTask.State.COMPLETED ? SkillResult.success(done.outcome())
                : SkillResult.failure(FailureReason.VERIFICATION_FAILED, done.outcome())));
        companion.brain().tasks().submit(walk);
        TestSpawns.succeedAndRemove(helper, () ->
        {
            if (companion.brain().threats().inCombat())
            {
                helper.fail("started a fight with a zombie that was not attacking");
            }
            assertSucceeded(helper, result);
            helper.assertTrue(zombie.isAlive(), "killed an idle zombie");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 2400, batch = "nav_prerequisites")
    public static void fetchesLogsBeforeCraftingAPickaxe(GameTestHelper helper)
    {
        for (BlockPos log : new BlockPos[]{new BlockPos(12, 2, 4), new BlockPos(12, 3, 4), new BlockPos(12, 2, 12),
                new BlockPos(12, 3, 12)})
        {
            helper.setBlock(log, Blocks.OAK_LOG);
        }
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(4, 2, 8));
        AgentTask task = AgentTask.single("craft a wooden pickaxe", AgentTask.PRIORITY_NORMAL,
                TaskStep.of("craft wooden pickaxe", ctx -> new CraftItemSkill(Items.WOODEN_PICKAXE, 1)));
        companion.brain().tasks().submit(task);
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(task.state() == AgentTask.State.COMPLETED, "task: " + task.describe() + " " + task.history());
            helper.assertTrue(companion.countItem(Items.WOODEN_PICKAXE) == 1, "no pickaxe in the backpack");
            helper.assertTrue(task.history().stream().anyMatch(line -> line.startsWith("need ")), "no prerequisite step: "
                    + task.history());
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, batch = "navigation")
    public static void equalPriorityRequestsQueueInOrder(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(4, 2, 8));
        AgentTask first = AgentTask.single("first", AgentTask.PRIORITY_NORMAL,
                TaskStep.of("first", ctx -> MoveToSkill.toPosition(helper.absolutePos(new BlockPos(12, 2, 8)))));
        AgentTask second = AgentTask.single("second", AgentTask.PRIORITY_NORMAL,
                TaskStep.of("second", ctx -> MoveToSkill.toPosition(helper.absolutePos(new BlockPos(4, 2, 4)))));
        companion.brain().tasks().submit(first);
        companion.brain().tasks().submit(second);
        helper.assertTrue(companion.brain().tasks().queued().contains(second), "second request did not queue");
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(first.state() == AgentTask.State.COMPLETED, "first: " + first.describe());
            helper.assertTrue(second.state() == AgentTask.State.COMPLETED, "second: " + second.describe());
        });
    }
}
