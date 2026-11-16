package com.mctutor.agent.llm;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanValidatorTest
{
    static final List<SkillSpec> CATALOG = List.of(
            new SkillSpec("gather_blocks", "mine blocks", List.of(
                    SkillSpec.Param.id("block", SkillSpec.Type.BLOCK_ID, true, ""),
                    SkillSpec.Param.integer("count", 1, 64, true, ""),
                    SkillSpec.Param.integer("radius", 4, 32, false, ""))),
            new SkillSpec("return_to_owner", "come back", List.of()),
            new SkillSpec("equip", "hold item", List.of(SkillSpec.Param.id("item", SkillSpec.Type.ITEM_ID, true, ""))));

    static final PlanValidator.IdResolver IDS = new PlanValidator.IdResolver()
    {
        final Set<String> blocks = Set.of("minecraft:oak_log", "minecraft:iron_ore");
        final Set<String> items = Set.of("minecraft:stone_pickaxe");

        @Override public boolean isBlock(String id) { return blocks.contains(id); }
        @Override public boolean isItem(String id) { return items.contains(id); }
        @Override public boolean isEntity(String id) { return false; }
    };

    private final PlanValidator validator = new PlanValidator(CATALOG, IDS);

    @Test
    void acceptsValidPlanAndNormalizesIds()
    {
        PlanValidator.Result result = validator.validate("""
                ```json
                {"thought": "get logs then come back", "steps": [
                  {"skill": "gather_blocks", "args": {"block": "oak_log", "count": 10}},
                  {"skill": "return_to_owner", "args": {}}]}
                ```""");
        assertTrue(result.isValid(), () -> result.errors().toString());
        assertEquals(2, result.steps().size());
        assertEquals("minecraft:oak_log", result.steps().get(0).stringArg("block"));
        assertEquals(10, result.steps().get(0).intArg("count", -1));
        assertEquals("get logs then come back", result.thought());
    }

    @Test
    void rejectsUnknownSkill()
    {
        PlanValidator.Result result = validator.validate("{\"steps\": [{\"skill\": \"teleport_home\", \"args\": {}}]}");
        assertFalse(result.isValid());
        assertTrue(result.errors().get(0).contains("unknown skill \"teleport_home\""));
        assertTrue(result.steps().isEmpty());
    }

    @Test
    void rejectsBadParameters()
    {
        PlanValidator.Result result = validator.validate("""
                {"steps": [
                  {"skill": "gather_blocks", "args": {"block": "minecraft:unobtainium", "count": 500, "speed": 3}},
                  {"skill": "gather_blocks", "args": {"count": "ten"}},
                  {"skill": "equip", "args": {"item": "minecraft:stone_pickaxe"}}]}""");
        assertFalse(result.isValid());
        List<String> errors = result.errors();
        assertTrue(errors.stream().anyMatch(e -> e.contains("unknown argument \"speed\"")), errors::toString);
        assertTrue(errors.stream().anyMatch(e -> e.contains("not a known block id")), errors::toString);
        assertTrue(errors.stream().anyMatch(e -> e.contains("500 is outside 1..64")), errors::toString);
        assertTrue(errors.stream().anyMatch(e -> e.contains("missing argument \"block\"")), errors::toString);
        assertTrue(errors.stream().anyMatch(e -> e.contains("must be an integer")), errors::toString);
        assertTrue(result.steps().isEmpty(), "no step of an invalid plan may be executed");
    }

    @Test
    void rejectsNonJsonAndTooManySteps()
    {
        assertFalse(validator.validate("I will go mine some iron!").isValid());
        StringBuilder many = new StringBuilder("{\"steps\": [");
        for (int i = 0; i < PlanValidator.MAX_STEPS + 1; i++)
        {
            many.append(i == 0 ? "" : ",").append("{\"skill\": \"return_to_owner\"}");
        }
        PlanValidator.Result result = validator.validate(many.append("]}").toString());
        assertFalse(result.isValid());
        assertTrue(result.errors().get(0).contains("at most"));
    }

    @Test
    void doneWithoutStepsIsValidButNotWithSteps()
    {
        assertTrue(validator.validate("{\"thought\": \"already have 10 logs\", \"done\": true}").isValid());
        assertFalse(validator.validate("{\"done\": true, \"steps\": [{\"skill\": \"return_to_owner\"}]}").isValid());
        assertFalse(validator.validate("{\"steps\": []}").isValid());
    }

    @Test
    void promptListsEverySkill()
    {
        String prompt = PlannerPrompt.systemPrompt(CATALOG, "");
        CATALOG.forEach(spec -> assertTrue(prompt.contains(spec.name())));
        assertTrue(prompt.contains("count: int 1..64"));
    }
}
