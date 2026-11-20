package com.mctutor.agent.gametest;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.knowledge.guide.GuideSection;
import com.mctutor.agent.knowledge.guide.ModGuides;
import com.mctutor.agent.llm.PlannerKnowledge;
import com.mctutor.agent.memory.ChatService;
import com.mctutor.client.engine.ChatMessage;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The bundled mod guides reach the model: a question about an installed mod puts that mod's
 * guide passage into the companion's chat prompt and the planner's facts.
 */
@GameTestHolder(MCTutorMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GuideGameTests
{
    private GuideGameTests()
    {
    }

    /** The prompt tests need a guided mod installed (see mc-mod/dev-mods), so they are generated only then. */
    @net.minecraft.gametest.framework.GameTestGenerator
    public static List<net.minecraft.gametest.framework.TestFunction> generate()
    {
        boolean guided = ModGuides.library().mods().stream().anyMatch(ModGuides::installed);
        if (!guided)
        {
            return List.of();
        }
        return List.of(test("modquestionputsguideintochatprompt", GuideGameTests::modQuestionPutsGuideIntoChatPrompt),
                test("modgoalputsguideintoplannerfacts", GuideGameTests::modGoalPutsGuideIntoPlannerFacts));
    }

    private static net.minecraft.gametest.framework.TestFunction test(String name, java.util.function.Consumer<GameTestHelper> body)
    {
        return new net.minecraft.gametest.framework.TestFunction("guides", MCTutorMod.MOD_ID + "." + name,
                MCTutorMod.MOD_ID + ":" + CompanionGameTests.ARENA, net.minecraft.world.level.block.Rotation.NONE, 100, 0L, true, body);
    }

    /** The first installed mod that has a guide, with one of its sections. */
    private static GuideSection anyInstalledGuide(GameTestHelper helper)
    {
        for (String mod : ModGuides.library().mods())
        {
            if (ModGuides.installed(mod))
            {
                List<GuideSection> sections = ModGuides.library().sections(mod);
                // A headed section, so the question can name its subject.
                for (GuideSection section : sections)
                {
                    if (!section.heading().isEmpty())
                    {
                        return section;
                    }
                }
            }
        }
        throw new AssertionError("no installed mod has a bundled guide; guides for " + ModGuides.library().mods());
    }

    private static String questionAbout(GuideSection section)
    {
        return "how does the " + section.heading().replaceAll("\\(.*?\\)", "").trim() + " from " + section.modId() + " work?";
    }

    private static void modQuestionPutsGuideIntoChatPrompt(GameTestHelper helper)
    {
        GuideSection section = anyInstalledGuide(helper);
        String question = questionAbout(section);
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(3, 2, 3));
        AtomicReference<List<ChatMessage>> sent = new AtomicReference<>();
        ChatService.setModel(messages ->
        {
            sent.set(messages);
            return CompletableFuture.completedFuture("{\"reply\": \"Here is how.\", \"goal\": null, \"remember\": [], \"forget\": []}");
        });
        ChatService.handle(companion, "Steve", helper.absolutePos(new BlockPos(4, 2, 4)), question)
                .whenComplete((reply, error) -> ChatService.setModel(null));
        TestSpawns.succeedAndRemove(helper, () ->
        {
            helper.assertTrue(sent.get() != null, "the model was not called");
            String user = sent.get().get(sent.get().size() - 1).content();
            helper.assertTrue(user.contains("Mod guides"), "no guide block in the chat prompt for '" + question + "'");
            helper.assertTrue(user.contains("[guide " + section.modId() + ":"), "no " + section.modId() + " passage for '" + question + "':\n" + user);
        });
    }

    private static void modGoalPutsGuideIntoPlannerFacts(GameTestHelper helper)
    {
        GuideSection section = anyInstalledGuide(helper);
        CompanionEntity companion = TestSpawns.companion(helper, new BlockPos(3, 2, 3));
        String facts = PlannerKnowledge.forGoal("set up a " + section.heading().replaceAll("\\(.*?\\)", "").trim()
                + " (" + section.modId() + ")", companion.brain().context());
        TestSpawns.succeedAndRemove(helper, () ->
                helper.assertTrue(facts.contains("[guide " + section.modId() + ":"), "planner facts lack the guide:\n" + facts));
    }

    @GameTest(template = CompanionGameTests.ARENA, batch = "guides")
    public static void everyLoadedModHasAGuideOrIsSkipped(GameTestHelper helper)
    {
        List<String> missing = ModGuides.missing();
        helper.assertTrue(missing.isEmpty(), "loaded mods without a guide or skipped.txt entry: " + missing);
        helper.succeed();
    }
}
