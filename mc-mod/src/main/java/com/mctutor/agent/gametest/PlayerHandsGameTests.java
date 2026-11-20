package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.entity.CompanionTravel;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.block.UseBlockSkill;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityTravelToDimensionEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** The companion's player identity: right-clicks through a fake player, and travel with its owner across dimensions. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerHandsGameTests
{
    private PlayerHandsGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 300, batch = "player_hands")
    public static void useBlockFlipsLever(GameTestHelper helper)
    {
        BlockPos lever = new BlockPos(11, 2, 8);
        helper.setBlock(lever, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR));
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(6, 2, 8));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new UseBlockSkill(helper.absolutePos(lever), null), result::set);
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(result.get() != null && result.get().succeeded(), "use_block not done: " + result.get());
            helper.assertTrue(helper.getBlockState(lever).getValue(LeverBlock.POWERED), "lever is not powered");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 300, batch = "player_hands")
    public static void useBlockWithItemFeedsComposterAndReturnsTheRest(GameTestHelper helper)
    {
        BlockPos composter = new BlockPos(10, 2, 8);
        helper.setBlock(composter, Blocks.COMPOSTER);
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(8, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.WHEAT_SEEDS, 10));
        AtomicReference<SkillResult> result = new AtomicReference<>();
        companion.brain().runSkill(new UseBlockSkill(helper.absolutePos(composter), Items.WHEAT_SEEDS), result::set);
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(result.get() != null && result.get().succeeded(), "use_block not done: " + result.get());
            // The composter took one seed from the fake player's hand; the other nine came back to the companion.
            helper.assertTrue(companion.countItem(Items.WHEAT_SEEDS) == 9, "companion holds " + companion.countItem(Items.WHEAT_SEEDS) + " seeds");
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, timeoutTicks = 200, batch = "player_hands")
    public static void companionFollowsOwnerIntoAnotherDimension(GameTestHelper helper)
    {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        helper.assertTrue(nether != null, "no nether level");
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(8, 2, 8));
        companion.backpack().addItem(new ItemStack(Items.COBBLESTONE, 5));
        FakePlayer owner = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "travel_owner"));
        Vec3 here = TestSpawns.feetAt(helper, new BlockPos(9, 2, 8));
        owner.moveTo(here.x, here.y, here.z);
        companion.setOwner(owner);
        UUID id = companion.getUUID();
        helper.assertTrue(CompanionTravel.travelsWith(companion, owner), "an idle companion next to its owner should travel");

        // A player keeps the chunks around it loaded; the fake owner does not, so load the arrival chunk first.
        nether.setChunkForced(0, 0, true);
        helper.runAfterDelay(20, () ->
        {
            // What a portal does: the travel event in the old level, then the player is in the new level.
            CompanionTravel.onTravel(new EntityTravelToDimensionEvent(owner, Level.NETHER));
            owner.setServerLevel(nether);
            owner.moveTo(0.5, 100, 0.5);
            CompanionTravel.onChangedDimension(new PlayerEvent.PlayerChangedDimensionEvent(owner, Level.OVERWORLD, Level.NETHER));
        });

        helper.runAfterDelay(50, () ->
        {
            var arrived = nether.getEntity(id);
            if (!(arrived instanceof CompanionEntity))
            {
                var all = nether.getEntitiesOfClass(CompanionEntity.class, new net.minecraft.world.phys.AABB(-16, 60, -16, 16, 140, 16));
                helper.assertTrue(!all.isEmpty(), "companion is not in the nether");
                arrived = all.stream().filter(c -> c.getUUID().equals(id)).findFirst().orElse(null);
                helper.assertTrue(arrived != null, "a companion arrived with another id: " + all.get(0).getUUID() + " vs " + id);
            }
            CompanionEntity there = (CompanionEntity) arrived;
            helper.assertTrue(there.countItem(Items.COBBLESTONE) == 5, "backpack did not travel: " + there.countItem(Items.COBBLESTONE));
            helper.assertTrue(Math.abs(there.getX() - 0.5) < 2 && Math.abs(there.getZ() - 0.5) < 2, "companion is not at the owner: " + there.position());
            helper.assertTrue(there.brain().tasks().active().map(t -> t.goal().startsWith("follow")).orElse(false),
                    "companion is not following after the trip");
            helper.assertTrue(helper.getLevel().getEntity(id) == null, "companion is still in the overworld");
            there.discard();
            nether.setChunkForced(0, 0, false);
            helper.succeed();
        });
    }

    @GameTest(template = CompanionGameTests.ARENA, batch = "player_hands")
    public static void busyCompanionFarAwayStaysBehind(GameTestHelper helper)
    {
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(2, 2, 2));
        FakePlayer owner = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "stay_owner"));
        Vec3 far = TestSpawns.feetAt(helper, new BlockPos(2, 2, 2)).add(CompanionTravel.TRAVEL_RADIUS + 20, 0, 0);
        owner.moveTo(far.x, far.y, far.z);
        companion.setOwner(owner);
        TestSpawns.succeedAndRemove(helper, () -> helper.assertFalse(CompanionTravel.travelsWith(companion, owner),
                "an idle companion far from its owner should stay"));
    }
}
