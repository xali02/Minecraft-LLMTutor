package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.movement.FollowEntitySkill;
import com.mctutor.agent.skill.movement.MoveToSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicReference;

/** Movement skills exercised in a real server world. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MovementGameTests
{
    private MovementGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 400)
    public static void navigateToBlockReachesIt(GameTestHelper helper)
    {
        BlockPos goldRel = new BlockPos(2, 2, 2);
        helper.setBlock(goldRel, Blocks.GOLD_BLOCK);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(13, 2, 13));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(MoveToSkill.toBlock(helper.absolutePos(goldRel)), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "move_to still running");
            helper.assertTrue(done.succeeded(), "move_to failed: " + done);
            double dist = Math.sqrt(companion.distanceToSqr(Vec3.atBottomCenterOf(helper.absolutePos(goldRel))));
            helper.assertTrue(dist <= 2.6, "reported success but is " + dist + " blocks away");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA)
    public static void moveToRejectsLavaTarget(GameTestHelper helper)
    {
        BlockPos lavaRel = new BlockPos(5, 2, 5);
        helper.setBlock(lavaRel.below(), Blocks.STONE);
        helper.setBlock(lavaRel, Blocks.LAVA);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(12, 2, 12));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(MoveToSkill.toPosition(helper.absolutePos(lavaRel)), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "move_to still running");
            helper.assertTrue(done.failureReason().orElse(null) == FailureReason.HAZARD,
                    "expected HAZARD failure, got " + done);
            helper.assertTrue(!companion.isInLava(), "companion walked into lava");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 600)
    public static void followTracksMovingTarget(GameTestHelper helper)
    {
        ArmorStand target = TestSpawns.spawn(helper, EntityType.ARMOR_STAND, new BlockPos(3, 2, 3));
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(12, 2, 12));
        companion.brain().runSkill(new FollowEntitySkill(target, 2.5, false), result -> { });
        Vec3 second = TestSpawns.feetAt(helper, new BlockPos(12, 2, 3));
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(companion.distanceTo(target) <= 3.0,
                        "not near target at first spot: " + companion.distanceTo(target)))
                .thenExecute(() -> target.teleportTo(second.x, second.y, second.z))
                .thenIdle(5)
                .thenWaitUntil(() -> helper.assertTrue(companion.distanceTo(target) <= 3.0,
                        "did not re-path to moved target: " + companion.distanceTo(target)))
                .thenExecute(() -> helper.assertTrue(companion.brain().runner().isBusy(),
                        "follow ended instead of continuing"))
                .thenSucceed();
    }
}
