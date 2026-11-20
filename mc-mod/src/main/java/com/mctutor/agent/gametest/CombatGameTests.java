package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.combat.CombatEvaluator;
import com.mctutor.agent.combat.CombatSnapshot;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.task.AgentTask;
import com.mctutor.agent.task.TaskSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicReference;

/** Combat in a real world: decisions from live entities, an actual kill, retreat, and task recovery. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CombatGameTests
{
    private CombatGameTests()
    {
    }

    private static <T extends Mob> T hostile(GameTestHelper helper, EntityType<T> type, BlockPos pos)
    {
        T mob = TestSpawns.spawn(helper, type, pos);
        mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET)); // no burning in daylight
        return mob;
    }

    static CombatEvaluator.Action decisionAgainst(GameTestHelper helper, EntityType<? extends Mob> type)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 8));
        companion.brain().threats().setEnabled(false);
        // Tactics per creature; the stance filter (who to fight at all) is tested separately.
        com.mctutor.agent.memory.MemoryStore.of(companion).setStance("aggressive");
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        Mob mob = hostile(helper, type, new BlockPos(8, 2, 8));
        mob.setNoAi(true);
        companion.brain().context().observer().invalidateEntities();
        companion.brain().context().observer().tick();
        return CombatSnapshot.evaluate(companion.brain().context()).action();
    }

    @GameTest(template = CompanionGameTests.ARENA, batch = "combat_decide")
    public static void respondsDifferentlyToZombieSkeletonSpiderCreeper(GameTestHelper helper)
    {
        // Each mob is evaluated alone in its own copy of the arena region, one after another.
        AtomicReference<String> seen = new AtomicReference<>("");
        helper.startSequence()
                .thenExecute(() -> seen.set(seen.get() + "zombie=" + decisionAgainst(helper, EntityType.ZOMBIE)))
                .thenExecute(() -> helper.killAllEntities())
                .thenExecute(() -> seen.set(seen.get() + " skeleton=" + decisionAgainst(helper, EntityType.SKELETON)))
                .thenExecute(() -> helper.killAllEntities())
                .thenExecute(() -> seen.set(seen.get() + " spider=" + decisionAgainst(helper, EntityType.SPIDER)))
                .thenExecute(() -> helper.killAllEntities())
                .thenExecute(() -> seen.set(seen.get() + " creeper=" + decisionAgainst(helper, EntityType.CREEPER)))
                .thenExecute(() -> helper.assertTrue(seen.get().equals(
                        "zombie=ENGAGE skeleton=CLOSE_GAP spider=ENGAGE creeper=HIT_AND_RUN"), "decisions: " + seen.get()))
                .thenSucceed();
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 800, batch = "combat_kill")
    public static void killsAnAttackingZombie(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.IRON_SWORD));
        Zombie zombie = hostile(helper, EntityType.ZOMBIE, new BlockPos(12, 2, 8));
        zombie.setTarget(companion);
        helper.succeedWhen(() ->
        {
            helper.assertTrue(!zombie.isAlive(), "zombie still alive with " + zombie.getHealth() + " hp");
            helper.assertTrue(companion.isAlive(), "companion died");
            helper.assertTrue(companion.mainHand().is(Items.IRON_SWORD), "did not switch to the sword");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 600, batch = "combat_retreat")
    public static void retreatsWhenBadlyHurt(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(7, 2, 8));
        companion.setHealth(4.0F);
        Zombie zombie = hostile(helper, EntityType.ZOMBIE, new BlockPos(9, 2, 8));
        zombie.setTarget(companion);
        float startDistance = companion.distanceTo(zombie);
        helper.startSequence()
                .thenIdle(60)
                .thenExecute(() ->
                {
                    helper.assertTrue(companion.brain().threats().inCombat()
                                    || companion.brain().tasks().active().isPresent(), "no combat task started");
                    helper.assertTrue(companion.distanceTo(zombie) > startDistance + 2,
                            "did not retreat: distance " + companion.distanceTo(zombie) + " (start " + startDistance + ")");
                    helper.assertTrue(zombie.isAlive(), "a badly hurt companion should not stand and fight");
                })
                .thenSucceed();
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 1600, batch = "combat_resume")
    public static void miningPausesForCombatAndResumes(GameTestHelper helper)
    {
        helper.setBlock(new BlockPos(2, 2, 2), Blocks.COAL_ORE);
        helper.setBlock(new BlockPos(2, 2, 13), Blocks.COAL_ORE);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.STONE_PICKAXE));
        companion.backpack().addItem(new ItemStack(Items.IRON_SWORD));
        AgentTask mining = AgentTask.single("mine 2 coal", AgentTask.PRIORITY_NORMAL,
                TaskSteps.gather(BlockMatcher.of(Blocks.COAL_ORE), 2, 14, 0));
        companion.brain().tasks().submit(mining);
        AtomicReference<Zombie> zombie = new AtomicReference<>();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(companion.countItem(Items.COAL) >= 1, "first coal not mined"))
                .thenExecute(() ->
                {
                    // Next to the companion: from across the arena the zombie could arrive after the
                    // second coal is already mined, and mining would finish without being interrupted.
                    BlockPos near = helper.relativePos(companion.blockPosition());
                    BlockPos spawn = new BlockPos(Math.min(13, near.getX() + 4), 2, Math.max(2, Math.min(13, near.getZ())));
                    zombie.set(hostile(helper, EntityType.ZOMBIE, spawn));
                    zombie.get().setTarget(companion);
                })
                .thenWaitUntil(() -> helper.assertTrue(mining.state() == AgentTask.State.SUSPENDED,
                        "mining not suspended by combat: " + mining.state()))
                .thenWaitUntil(() -> helper.assertTrue(!zombie.get().isAlive(), "zombie still alive"))
                .thenWaitUntil(() -> helper.assertTrue(mining.state() == AgentTask.State.COMPLETED,
                        "mining did not resume: " + mining.describe()))
                .thenExecute(() -> helper.assertTrue(companion.countItem(Items.COAL) == 2, "coal: " + companion.countItem(Items.COAL)))
                .thenSucceed();
    }
}
