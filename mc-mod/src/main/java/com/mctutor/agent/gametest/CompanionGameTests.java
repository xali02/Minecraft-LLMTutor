package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.AgentRegistry;
import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** In-world tests for the companion entity itself. Structure: a 16x8x16 stone-floored arena. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGameTests
{
    public static final String ARENA = "arena";

    private CompanionGameTests()
    {
    }

    public static CompanionEntity spawnCompanion(GameTestHelper helper, BlockPos relative)
    {
        return TestSpawns.companion(helper, relative);
    }

    @GameTest(template = ARENA)
    public static void companionPicksUpDroppedItem(GameTestHelper helper)
    {
        CompanionEntity companion = spawnCompanion(helper, new BlockPos(8, 2, 8));
        Vec3 at = TestSpawns.feetAt(helper, new BlockPos(8, 2, 8)).add(0, 0.2, 0);
        ItemEntity drop = new ItemEntity(helper.getLevel(), at.x, at.y, at.z,
                new ItemStack(Items.COBBLESTONE, 5));
        drop.setPickUpDelay(0);
        helper.getLevel().addFreshEntity(drop);
        helper.succeedWhen(() -> helper.assertTrue(companion.countItem(Items.COBBLESTONE) == 5,
                "companion holds " + companion.countItem(Items.COBBLESTONE) + " cobblestone, expected 5"));
    }
}
