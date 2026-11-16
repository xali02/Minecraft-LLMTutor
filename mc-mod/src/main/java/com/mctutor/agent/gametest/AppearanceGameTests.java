package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionAppearance;
import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Rename and reskin requests update the entity, are validated, and persist through NBT. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AppearanceGameTests
{
    private AppearanceGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, batch = "appearance")
    public static void renameAndReskinAreValidatedAndSaved(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 3));
        helper.assertTrue(CompanionAppearance.apply(companion, "  §cAlex  ", "player:Notch", true).isEmpty(), "valid request refused");
        helper.assertTrue(companion.getName().getString().equals("Alex"), "name: " + companion.getName().getString());
        helper.assertTrue(companion.skin().equals("player:Notch") && companion.slim(), "skin: " + companion.skin() + " slim " + companion.slim());
        helper.assertTrue(CompanionAppearance.apply(companion, "", "file:../../secret", false).isPresent(), "path skin accepted");
        helper.assertTrue(CompanionAppearance.apply(companion, "x".repeat(30), "steve", false).isPresent(), "long name accepted");
        helper.assertTrue(companion.skin().equals("player:Notch"), "refused request changed the skin");
        CompoundTag tag = new CompoundTag();
        companion.saveWithoutId(tag);
        CompanionEntity copy = CompanionGameTests.spawnCompanion(helper, new BlockPos(5, 2, 3));
        copy.load(tag);
        helper.assertTrue(copy.skin().equals("player:Notch") && copy.slim(), "skin lost through NBT: " + copy.skin());
        helper.succeed();
    }
}
