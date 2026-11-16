package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.adapter.AdapterRegistry;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.knowledge.ModKnowledgeBase;
import com.mctutor.agent.llm.PlannerKnowledge;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** The retrieval index is built from the live registries and recipes and reaches the planner prompt. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KnowledgeGameTests
{
    private KnowledgeGameTests()
    {
    }

    @GameTest(template = CompanionGameTests.ARENA, batch = "knowledge")
    public static void plannerKnowledgeRetrievesDocumentsForTheGoal(GameTestHelper helper)
    {
        CompanionEntity companion = CompanionGameTests.spawnCompanion(helper, new BlockPos(3, 2, 3));
        String facts = PlannerKnowledge.forGoal("smelt raw iron into iron ingots", companion.brain().context());
        helper.assertTrue(facts.contains("[kb] minecraft:iron_ingot") || facts.contains("[kb] minecraft:raw_iron"),
                "no retrieved iron documents in:\n" + facts);
        helper.assertTrue(facts.contains("smelt_item"), "retrieved facts do not say how to smelt:\n" + facts);
        helper.assertTrue(ModKnowledgeBase.size(helper.getLevel()) > 2000, "index too small: " + ModKnowledgeBase.size(helper.getLevel()));
        helper.succeed();
    }

    @GameTest(template = CompanionGameTests.ARENA, batch = "knowledge_adapter")
    public static void adapterNotesBecomeRetrievable(GameTestHelper helper)
    {
        AdapterRegistry.loadRuntime("gametest/notes", """
                { "mod": "minecraft", "notes": [ "zyxwv test fact: amethyst shards grow on budding amethyst" ] }
                """);
        var hits = ModKnowledgeBase.search(helper.getLevel(), "zyxwv amethyst", 3);
        AdapterRegistry.removeRuntime("gametest/notes");
        helper.assertTrue(!hits.isEmpty() && hits.get(0).doc().text().contains("zyxwv"), "note not retrieved: " + hits);
        helper.succeed();
    }
}
