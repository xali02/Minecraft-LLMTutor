package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.building.Blueprint;
import com.mctutor.agent.building.BuildSkill;
import com.mctutor.agent.building.StructureInspector;
import com.mctutor.agent.entity.CompanionEntity;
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

/** Blueprint building and repair, verified block by block against the world. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BuildingGameTests
{
    private BuildingGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 3000, batch = "building")
    public static void buildsWoodenHouseAndVerifiesEveryBlock(GameTestHelper helper)
    {
        Blueprint house = Blueprint.woodenHouse();
        BlockPos origin = helper.absolutePos(new BlockPos(5, 2, 4));
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(2, 2, 12));
        companion.backpack().addItem(new ItemStack(Items.OAK_PLANKS, 64));
        companion.backpack().addItem(new ItemStack(Items.OAK_PLANKS, 64));
        companion.backpack().addItem(new ItemStack(Items.OAK_DOOR, 1));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new BuildSkill(house, origin, false), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "still building");
            helper.assertTrue(done.succeeded(), "build failed: " + done);
            StructureInspector.Report report = StructureInspector.inspect(helper.getLevel(), house, origin);
            helper.assertTrue(report.complete(), "inspection: " + report);
            int used = 128 - companion.countItem(Items.OAK_PLANKS);
            helper.assertTrue(used == house.materials().get(Items.OAK_PLANKS), "planks used " + used);
            helper.assertTrue(companion.countItem(Items.OAK_DOOR) == 0, "door not used");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 800, batch = "building_repair")
    public static void repairReplacesBrokenBlocks(GameTestHelper helper)
    {
        Blueprint wall = Blueprint.box(5, 1, 3, Blocks.OAK_PLANKS, false);
        BlockPos origin = helper.absolutePos(new BlockPos(5, 2, 8));
        wall.placements().forEach(p -> helper.getLevel().setBlock(origin.offset(p.offset()), p.state(), 3));
        helper.getLevel().removeBlock(origin.offset(1, 0, 0), false);
        helper.getLevel().removeBlock(origin.offset(2, 1, 0), false);
        helper.getLevel().removeBlock(origin.offset(3, 2, 0), false);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(7, 2, 11));
        companion.backpack().addItem(new ItemStack(Items.OAK_PLANKS, 10));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new BuildSkill(wall, origin, true), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null && done.succeeded(), "repair: " + done);
            helper.assertTrue(StructureInspector.inspect(helper.getLevel(), wall, origin).complete(), "wall still broken");
            helper.assertTrue(companion.countItem(Items.OAK_PLANKS) == 7, "planks left " + companion.countItem(Items.OAK_PLANKS));
        });
    }
}
