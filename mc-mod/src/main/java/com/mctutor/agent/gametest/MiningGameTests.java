package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.skill.block.GatherBlocksSkill;
import com.mctutor.agent.skill.block.MineBlockSkill;
import com.mctutor.agent.skill.inventory.InventorySkills;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicReference;

/** Block and inventory skills in a real world: counts are read back from the inventory. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MiningGameTests
{
    private MiningGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 1200)
    public static void gatherIronOreCountsRealDrops(GameTestHelper helper)
    {
        BlockPos[] ores = {new BlockPos(3, 2, 3), new BlockPos(6, 2, 11), new BlockPos(11, 2, 5)};
        for (BlockPos ore : ores)
        {
            helper.setBlock(ore, Blocks.IRON_ORE);
        }
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(8, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.STONE_PICKAXE));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new GatherBlocksSkill(BlockMatcher.of(Blocks.IRON_ORE), 3, 12), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "gather still running");
            helper.assertTrue(done.succeeded(), "gather failed: " + done);
            helper.assertTrue(companion.countItem(Items.RAW_IRON) == 3,
                    "expected 3 raw_iron in inventory, found " + companion.countItem(Items.RAW_IRON));
            for (BlockPos ore : ores)
            {
                helper.assertBlockNotPresent(Blocks.IRON_ORE, ore);
            }
            helper.assertTrue(companion.mainHand().is(Items.STONE_PICKAXE), "pickaxe was not equipped");
            helper.assertTrue(companion.mainHand().getDamageValue() == 3, "tool durability not consumed");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA)
    public static void mineRejectsWrongTool(GameTestHelper helper)
    {
        BlockPos obsidian = new BlockPos(9, 2, 8);
        helper.setBlock(obsidian, Blocks.OBSIDIAN);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(8, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.WOODEN_PICKAXE));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new MineBlockSkill(helper.absolutePos(obsidian)), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "mine still running");
            helper.assertTrue(done.failureReason().orElse(null) == FailureReason.WRONG_TOOL, "expected WRONG_TOOL, got " + done);
            helper.assertBlockPresent(Blocks.OBSIDIAN, obsidian);
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 400)
    public static void depositMovesItemsIntoChest(GameTestHelper helper)
    {
        BlockPos chestPos = new BlockPos(4, 2, 8);
        helper.setBlock(chestPos, Blocks.CHEST);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(10, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.COBBLESTONE, 40));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(InventorySkills.transfer(helper.absolutePos(chestPos), null, Integer.MAX_VALUE, true),
                result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null && done.succeeded(), "deposit not done: " + done);
            ChestBlockEntity chest = (ChestBlockEntity) helper.getBlockEntity(chestPos);
            helper.assertTrue(chest.countItem(Items.COBBLESTONE) == 40, "chest has " + chest.countItem(Items.COBBLESTONE));
            helper.assertTrue(companion.countItem(Items.COBBLESTONE) == 0, "companion still holds cobblestone");
        });
    }
}
