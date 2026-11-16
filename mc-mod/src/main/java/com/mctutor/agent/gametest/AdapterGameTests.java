package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.adapter.AdapterRegistry;
import com.mctutor.agent.adapter.SmeltSkill;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.MineBlockSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.atomic.AtomicReference;

/** Mod adapters loaded at runtime change behaviour; machine adapters drive real furnaces. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AdapterGameTests
{
    private static final String TEST_ADAPTER = """
            { "mod": "minecraft", "support": "partial", "description": "test adapter",
              "combat": [ { "entity": "minecraft:zombie", "attack": "MELEE", "damage": 3, "threat": 3,
                            "tactic": "AVOID", "safe_distance": 8, "mechanics": "test: keep away" } ],
              "protected_blocks": [ "minecraft:oak_log" ] }
            """;

    private AdapterGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 600, batch = "adapter_runtime")
    public static void runtimeJsonAdapterChangesCombatAndMining(GameTestHelper helper)
    {
        AtomicReference<String> before = new AtomicReference<>();
        AtomicReference<String> after = new AtomicReference<>();
        AtomicReference<SkillResult> mined = new AtomicReference<>();
        BlockPos log = new BlockPos(10, 2, 3);
        helper.startSequence()
                .thenExecute(() -> before.set(String.valueOf(CombatGameTests.decisionAgainst(helper, EntityType.ZOMBIE))))
                .thenExecute(helper::killAllEntities)
                .thenExecute(() -> AdapterRegistry.loadRuntime("gametest/adapter", TEST_ADAPTER))
                .thenExecute(() -> after.set(String.valueOf(CombatGameTests.decisionAgainst(helper, EntityType.ZOMBIE))))
                .thenExecute(helper::killAllEntities)
                .thenExecute(() ->
                {
                    helper.setBlock(log, Blocks.OAK_LOG);
                    CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(8, 2, 3));
                    mined.set(new MineBlockSkill(helper.absolutePos(log)).start(companion.brain().context()));
                })
                .thenExecute(() -> AdapterRegistry.removeRuntime("gametest/adapter"))
                .thenExecute(() ->
                {
                    helper.assertTrue("ENGAGE".equals(before.get()), "baseline zombie decision " + before.get());
                    helper.assertTrue("KEEP_DISTANCE".equals(after.get()), "adapted zombie decision " + after.get());
                    helper.assertTrue(mined.get().reason() == FailureReason.CANNOT_HARVEST
                            && mined.get().message().contains("protected"), "mining protected log: " + mined.get());
                    helper.assertBlockPresent(Blocks.OAK_LOG, log);
                })
                .thenSucceed();
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 1600, batch = "adapter_smelt")
    public static void smeltsRawIronInNearbyFurnace(GameTestHelper helper)
    {
        BlockPos furnace = new BlockPos(10, 2, 8);
        helper.setBlock(furnace, Blocks.FURNACE);
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.RAW_IRON, 3));
        companion.backpack().addItem(new ItemStack(Items.COAL, 2));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new SmeltSkill(Items.IRON_INGOT, 3, "smelting"), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null, "still smelting");
            helper.assertTrue(done.succeeded(), "smelt failed: " + done);
            helper.assertTrue(companion.countItem(Items.IRON_INGOT) == 3, "ingots " + companion.countItem(Items.IRON_INGOT));
            helper.assertTrue(companion.countItem(Items.RAW_IRON) == 0, "raw iron left " + companion.countItem(Items.RAW_IRON));
            helper.assertTrue(companion.countItem(Items.COAL) == 1, "coal left " + companion.countItem(Items.COAL));
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 1200, batch = "adapter_place")
    public static void placesCarriedFurnaceWhenNoneNearby(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(7, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.FURNACE, 1));
        companion.backpack().addItem(new ItemStack(Items.RAW_COPPER, 1));
        companion.backpack().addItem(new ItemStack(Items.OAK_PLANKS, 2));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new SmeltSkill(Items.COPPER_INGOT, 1, "smelting"), result::set);
        helper.succeedWhen(() ->
        {
            SkillResult done = result.get();
            helper.assertTrue(done != null && done.succeeded(), "smelt: " + done);
            helper.assertTrue(companion.countItem(Items.COPPER_INGOT) == 1, "copper ingots " + companion.countItem(Items.COPPER_INGOT));
            helper.assertTrue(companion.countItem(Items.FURNACE) == 0, "furnace not placed");
        });
    }
}
