package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.crafting.CraftItemSkill;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.SkillResult;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicReference;

/** Crafting chains against the live RecipeManager, verified by inventory and world state. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CraftingGameTests
{
    private CraftingGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 600)
    public static void craftsWoodenPickaxeFromLogsIncludingTable(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(8, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.OAK_LOG, 3));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new CraftItemSkill(Items.WOODEN_PICKAXE, 1), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "still crafting");
            helper.assertTrue(done.succeeded(), "craft failed: " + done);
            helper.assertTrue(companion.countItem(Items.WOODEN_PICKAXE) == 1, "pickaxes: " + companion.countItem(Items.WOODEN_PICKAXE));
            // 3 logs = 12 planks: 4 for the table, 2 for 4 sticks, 3 for the pickaxe -> 3 planks and 2 sticks left.
            helper.assertTrue(companion.countItem(Items.OAK_LOG) == 0, "logs left: " + companion.countItem(Items.OAK_LOG));
            helper.assertTrue(companion.countItem(Items.OAK_PLANKS) == 3, "planks left: " + companion.countItem(Items.OAK_PLANKS));
            helper.assertTrue(companion.countItem(Items.STICK) == 2, "sticks left: " + companion.countItem(Items.STICK));
            boolean tablePlaced = BlockPos.betweenClosedStream(helper.absolutePos(new BlockPos(0, 2, 0)),
                    helper.absolutePos(new BlockPos(15, 2, 15))).anyMatch(pos -> helper.getLevel().getBlockState(pos).is(Blocks.CRAFTING_TABLE));
            helper.assertTrue(tablePlaced, "no crafting table was placed");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA)
    public static void reportsMissingRawMaterials(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(8, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.STICK, 2));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new CraftItemSkill(Items.IRON_PICKAXE, 1), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "still running");
            helper.assertTrue(done.failureReason().orElse(null) == FailureReason.MISSING_MATERIALS, "expected MISSING_MATERIALS: " + done);
            helper.assertTrue(done.message().contains("iron"), "message does not name the missing iron: " + done.message());
            helper.assertTrue(companion.countItem(Items.STICK) == 2, "sticks were consumed by a failed craft");
        });
    }
}
