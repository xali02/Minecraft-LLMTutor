package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.skill.block.GatherBlocksSkill;
import com.mctutor.agent.skill.explore.DigDownSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Exploration and survival. Structures: {@code field} (48x48 stone floor) and {@code pit}
 * (16x16, stone from relative y=1 to y=12, so the top surface is walked at y=13).
 */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ExploreGameTests
{
    private static final String FIELD = "field";
    private static final String PIT = "pit";
    private static final int PIT_TOP = 13;

    private ExploreGameTests()
    {
    }

    @GameTest(template = FIELD, timeoutTicks = 2400, batch = "wandering")
    public static void exploresToFindOreOutOfSight(GameTestHelper helper)
    {
        BlockPos ore = new BlockPos(42, 2, 42);
        helper.setBlock(ore, Blocks.COAL_ORE);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 3));
        companion.backpack().addItem(new ItemStack(Items.WOODEN_PICKAXE));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new GatherBlocksSkill(BlockMatcher.of(Blocks.COAL_ORE), 1, 8, 64), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "still exploring");
            helper.assertTrue(done.succeeded(), "explore+gather failed: " + done);
            helper.assertTrue(companion.countItem(Items.COAL) == 1, "coal: " + companion.countItem(Items.COAL));
            helper.assertBlockNotPresent(Blocks.COAL_ORE, ore);
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 600)
    public static void fullBackpackDropsFillerToKeepMining(GameTestHelper helper)
    {
        BlockPos ore = new BlockPos(10, 2, 8);
        helper.setBlock(ore, Blocks.COAL_ORE);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(7, 2, 8));
        companion.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_PICKAXE));
        for (int i = 0; i < companion.backpack().getContainerSize(); i++)
        {
            companion.backpack().setItem(i, new ItemStack(i % 2 == 0 ? Items.COBBLESTONE : Items.DIRT, 64));
        }
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new GatherBlocksSkill(BlockMatcher.of(Blocks.COAL_ORE), 1, 8), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "still running");
            helper.assertTrue(done.succeeded(), "gather with full backpack failed: " + done);
            helper.assertTrue(companion.countItem(Items.COAL) == 1, "coal: " + companion.countItem(Items.COAL));
            helper.assertTrue(companion.mainHand().is(Items.WOODEN_PICKAXE), "tool was dropped");
        });
    }

    @GameTest(template = PIT, timeoutTicks = 2400)
    public static void digsStaircaseUnderground(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(2, PIT_TOP, 8));
        companion.backpack().addItem(new ItemStack(Items.STONE_PICKAXE));
        int targetY = helper.absolutePos(new BlockPos(0, PIT_TOP - 5, 0)).getY();
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new DigDownSkill(targetY, Direction.EAST), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "still digging");
            helper.assertTrue(done.succeeded(), "dig_down failed: " + done);
            helper.assertTrue(companion.getBlockY() <= targetY, "companion at y=" + companion.getBlockY() + ", target " + targetY);
            helper.assertTrue(companion.countItem(Items.COBBLESTONE) >= 10, "stone drops not collected: "
                    + companion.countItem(Items.COBBLESTONE));
        });
    }

    @GameTest(template = PIT, timeoutTicks = 2400)
    public static void digDownStopsBeforeLava(GameTestHelper helper)
    {
        helper.setBlock(new BlockPos(6, PIT_TOP - 2, 8), Blocks.LAVA);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(2, PIT_TOP, 8));
        companion.backpack().addItem(new ItemStack(Items.STONE_PICKAXE));
        int targetY = helper.absolutePos(new BlockPos(0, PIT_TOP - 8, 0)).getY();
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new DigDownSkill(targetY, Direction.EAST), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "still digging");
            helper.assertTrue(done.failureReason().orElse(null) == FailureReason.HAZARD, "expected HAZARD, got " + done);
            helper.assertTrue(!companion.isOnFire() && !companion.isInLava(), "companion touched lava");
            helper.assertBlockPresent(Blocks.LAVA, new BlockPos(6, PIT_TOP - 2, 8));
        });
    }
}
