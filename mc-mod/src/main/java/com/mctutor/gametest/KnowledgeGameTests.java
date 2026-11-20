package com.mctutor.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.knowledge.guide.ModGuides;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Checks over the bundled mod guides against the mods actually loaded in the test server. */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KnowledgeGameTests
{
    /** An empty floor; the knowledge checks do not touch the world. */
    public static final String FLOOR = "arena";

    private KnowledgeGameTests()
    {
    }

    @GameTest(template = FLOOR, batch = "guides")
    public static void everyLoadedModHasAGuideOrIsSkipped(GameTestHelper helper)
    {
        List<String> missing = ModGuides.missing();
        helper.assertTrue(missing.isEmpty(), "loaded mods without a guide or skipped.txt entry: " + missing);
        helper.succeed();
    }
}
