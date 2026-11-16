package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.adapter.ModCapabilities;
import com.mctutor.agent.crafting.CraftItemSkill;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.knowledge.ModKnowledgeBase;
import com.mctutor.agent.llm.PlannerKnowledge;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.BlockMatcher;
import com.mctutor.agent.skill.block.GatherBlocksSkill;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestGenerator;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestFunction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Tests against a real third-party mod, generated only when that mod is installed (they do not
 * exist, rather than pass, without it). Covers Scenario E with no adapter written for the mod:
 * the mod is profiled from its registries, its content is retrievable for the planner, and the
 * companion crafts and harvests the mod's items through the generic skills.
 */
@GameTestHolder(MCTutorMod.MOD_ID)
public final class InstalledModGameTests
{
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FD = "farmersdelight";

    private InstalledModGameTests()
    {
    }

    @GameTestGenerator
    public static List<TestFunction> generate()
    {
        List<TestFunction> tests = new ArrayList<>();
        if (ModList.get().isLoaded(FD))
        {
            tests.add(test("fd_profile", "unknownmodisprofiledandretrievable", 100, InstalledModGameTests::profiledAndRetrievable));
            tests.add(test("fd_craft", "craftsmoddedknifefromvanillaparts", 400, InstalledModGameTests::craftsModdedKnife));
            tests.add(test("fd_harvest", "harvestsmoddedcrop", 1200, InstalledModGameTests::harvestsModdedCrop));
        }
        return tests;
    }

    private static TestFunction test(String batch, String name, int ticks, Consumer<GameTestHelper> body)
    {
        return new TestFunction(batch, MCTutorMod.MOD_ID + "." + name, MCTutorMod.MOD_ID + ":" + CompanionGameTests.ARENA,
                Rotation.NONE, ticks, 0L, true, body);
    }

    private static Item item(String id)
    {
        return ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
    }

    private static void profiledAndRetrievable(GameTestHelper helper)
    {
        ModCapabilities.Profile profile = ModCapabilities.of(helper.getLevel(), FD);
        LOGGER.info("Auto profile: {}", profile.summary());
        helper.assertTrue(profile.support().equals("auto"), "expected no adapter, got " + profile.support());
        helper.assertTrue(profile.items() > 50 && !profile.food().isEmpty(), "profile too thin: " + profile.summary());
        helper.assertTrue(profile.unsupportedRecipeTypes().contains("farmersdelight:cooking"),
                "cooking pot recipes should be flagged as needing an adapter: " + profile.unsupportedRecipeTypes());
        var hits = ModKnowledgeBase.search(helper.getLevel(), "tomato", 3);
        helper.assertTrue(!hits.isEmpty() && hits.get(0).doc().id().startsWith(FD + ":"), "tomato not retrieved: " + hits);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 3));
        String facts = PlannerKnowledge.forGoal("make me a flint knife", companion.brain().context());
        LOGGER.info("Planner knowledge for a modded goal:\n{}", facts);
        helper.assertTrue(facts.contains("farmersdelight:flint_knife") && facts.contains("craft_item"),
                "planner was not told how to make the knife:\n" + facts);
        helper.succeed();
    }

    private static void craftsModdedKnife(GameTestHelper helper)
    {
        Item knife = item(FD + ":flint_knife");
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 3));
        companion.backpack().addItem(new ItemStack(Items.FLINT));
        companion.backpack().addItem(new ItemStack(Items.STICK));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new CraftItemSkill(knife, 1), result::set);
        helper.succeedWhen(() ->
        {
            helper.assertTrue(result.get() != null && result.get().succeeded(), "craft: " + result.get());
            helper.assertTrue(companion.countItem(knife) == 1, "knives " + companion.countItem(knife));
            helper.assertTrue(companion.countItem(Items.FLINT) == 0, "flint not used");
        });
    }

    private static void harvestsModdedCrop(GameTestHelper helper)
    {
        Block cabbages = ForgeRegistries.BLOCKS.getValue(new ResourceLocation(FD, "cabbages"));
        helper.assertTrue(cabbages instanceof CropBlock, "cabbages is not a crop block: " + cabbages);
        CropBlock crop = (CropBlock) cabbages;
        // Spaced out and lit: crops need light 8+ to survive the block updates that mining causes.
        for (int x = 8; x <= 12; x += 2)
        {
            helper.setBlock(new BlockPos(x, 1, 8), Blocks.FARMLAND);
            helper.setBlock(new BlockPos(x, 2, 8), crop.getStateForAge(crop.getMaxAge()));
            helper.setBlock(new BlockPos(x, 1, 10), Blocks.GLOWSTONE);
            helper.setBlock(new BlockPos(x, 2, 10), Blocks.GLOWSTONE);
        }
        Item cabbage = item(FD + ":cabbage");
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 8));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new GatherBlocksSkill(BlockMatcher.of(cabbages), 3, 16), result::set);
        helper.succeedWhen(() ->
        {
            helper.assertTrue(result.get() != null && result.get().succeeded(), "harvest: " + result.get() + "; blocks now: "
                    + helper.getBlockState(new BlockPos(8, 1, 8)).getBlock() + "/" + helper.getBlockState(new BlockPos(10, 2, 8)) + "/"
                    + helper.getBlockState(new BlockPos(12, 2, 8)));
            helper.assertTrue(companion.countItem(cabbage) >= 3, "cabbages collected " + companion.countItem(cabbage));
        });
    }
}
