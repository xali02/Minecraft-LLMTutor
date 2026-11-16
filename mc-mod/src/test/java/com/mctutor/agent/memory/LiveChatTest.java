package com.mctutor.agent.memory;

import com.mctutor.client.engine.DeepSeekClient;
import com.mctutor.client.engine.EngineConfig;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Opt-in: runs only with {@code MCTUTOR_LIVE_API_KEY} set; checks the real model follows the chat contract. */
class LiveChatTest
{
    @Test
    void liveModelRepliesExtractsMemoryAndProposesAGoal()
    {
        String key = System.getenv("MCTUTOR_LIVE_API_KEY");
        assumeTrue(key != null && !key.isBlank(), "MCTUTOR_LIVE_API_KEY not set; skipping live call");
        EngineConfig defaults = EngineConfig.defaults();
        DeepSeekClient client = new DeepSeekClient(new EngineConfig(key, defaults.baseUrl(), defaults.model(), Duration.ofSeconds(60)));
        CompanionMemory memory = new CompanionMemory();
        memory.setPlace("home", new CompanionMemory.Place("minecraft:overworld", 100, 70, -20, "the user's home"));
        var messages = ChatProtocol.build("Alex", "Steve", List.of("gather_blocks", "craft_item", "follow_owner", "return_to_owner"),
                memory, "companion at 10 64 10 in minecraft:overworld, health 20/20; carrying nothing; current task: idle",
                "Hi Alex! I'm Steve and my favourite colour is green. Could you chop 10 oak logs for me?");
        String raw = client.complete(messages, List.of()).join().answer().orElse("");
        ChatProtocol.Reply reply = ChatProtocol.parse(raw);
        System.out.println("LIVE CHAT reply=" + reply.reply() + " goal=" + reply.goal() + " remember=" + reply.remember());
        assertFalse(reply.reply().isBlank(), "empty reply: " + raw);
        assertNotNull(reply.goal(), "no goal for a clear request: " + raw);
        assertTrue(reply.goal().toLowerCase().contains("oak"), "goal: " + reply.goal());
        assertTrue(reply.remember().stream().anyMatch(f -> f.text().toLowerCase().contains("green")), "no colour memory: " + raw);
    }
}
