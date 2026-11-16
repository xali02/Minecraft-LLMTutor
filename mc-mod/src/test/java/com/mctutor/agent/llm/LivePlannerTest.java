package com.mctutor.agent.llm;

import com.mctutor.client.engine.ChatMessage;
import com.mctutor.client.engine.DeepSeekClient;
import com.mctutor.client.engine.EngineConfig;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Opt-in check against the real LLM endpoint: runs only when the {@code MCTUTOR_LIVE_API_KEY}
 * environment variable is set, and asserts the reply passes the same validator the game uses.
 */
class LivePlannerTest
{
    @Test
    void liveModelProducesAValidPlan()
    {
        String key = System.getenv("MCTUTOR_LIVE_API_KEY");
        assumeTrue(key != null && !key.isBlank(), "MCTUTOR_LIVE_API_KEY not set; skipping live call");
        EngineConfig defaults = EngineConfig.defaults();
        DeepSeekClient client = new DeepSeekClient(new EngineConfig(key, defaults.baseUrl(), defaults.model(), Duration.ofSeconds(60)));
        List<ChatMessage> messages = PlannerPrompt.build(PlanValidatorTest.CATALOG, "", "Collect 10 oak logs and bring them to me",
                "companion at 10, 64, 10 in minecraft:overworld, health 20/20; owner at 12, 64, 9 (2 blocks away)\n"
                        + "holding nothing; backpack 27/27 slots free", List.of(), "");
        String reply = client.complete(messages, List.of()).join().answer().orElse("");
        PlanValidator.Result result = new PlanValidator(PlanValidatorTest.CATALOG, PlanValidatorTest.IDS).validate(reply);
        System.out.println("LIVE PLAN thought=" + result.thought() + " steps=" + result.steps() + " errors=" + result.errors());
        assertTrue(result.isValid(), () -> "live plan invalid: " + result.errors() + "\nreply: " + reply);
        assertTrue(result.steps().stream().anyMatch(step -> step.skill().equals("gather_blocks")
                && "minecraft:oak_log".equals(step.stringArg("block"))), "plan does not gather oak logs: " + result.steps());
    }
}
