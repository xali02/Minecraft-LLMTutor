package com.mctutor.client.engine;

import com.google.gson.JsonObject;
import com.mctutor.client.engine.tool.LlmTool;
import com.mctutor.client.engine.tool.ToolCall;
import com.mctutor.client.engine.tool.ToolRegistry;
import com.mctutor.client.engine.tool.ToolResult;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the rules that keep the loop finite and cheap. They are worth testing because breaking
 * them throws nothing: a miscounted round or a missed cache hit just makes answers slower, which
 * is invisible until a player complains.
 */
class ToolLoopTest
{
    private static final String TOOL = "lookup";

    @Test
    void answersInOneRequestWhenThereIsNothingToLookUp()
    {
        ScriptedRounds rounds = new ScriptedRounds(answer("done"));
        ToolLoop loop = new ToolLoop(rounds, new ToolRegistry(List.of()));

        ToolLoop.Result result = loop.run(opening()).join();

        assertEquals("done", result.answer());
        assertEquals(1, rounds.requests.size());
        assertTrue(rounds.offered.get(0).isEmpty());
        assertEquals(0, result.roundsUsed());
        assertTrue(result.sources().isEmpty());
    }

    @Test
    void pairsEachToolResultWithTheCallThatAskedForIt()
    {
        FakeTool tool = new FakeTool(ToolResult.ok("recipe:x", "X is made of Y"));
        ScriptedRounds rounds = new ScriptedRounds(
                wants(call("c1", "{\"item_id\":\"x\"}")),
                answer("final"));
        ToolLoop loop = new ToolLoop(rounds, new ToolRegistry(List.of(tool)));

        ToolLoop.Result result = loop.run(opening()).join();

        assertEquals("final", result.answer());
        assertEquals(1, tool.invocations);
        assertEquals(1, result.roundsUsed());
        assertEquals(List.of("recipe:x"), result.sources());

        ChatMessage replied = lastToolMessage(rounds.requests.get(1));
        assertEquals("c1", replied.toolCallId());
        assertEquals("X is made of Y", replied.content());
    }

    @Test
    void demandsAnAnswerOnceTheRoundCapIsSpent()
    {
        FakeTool tool = new FakeTool(ToolResult.notFound("nothing here"));
        ScriptedRounds rounds = new ScriptedRounds(
                wants(call("c1", "{\"i\":1}")),
                wants(call("c2", "{\"i\":2}")),
                answer("forced"));
        ToolLoop loop = loopWith(rounds, tool, budget(2, 4));

        ToolLoop.Result result = loop.run(opening()).join();

        assertEquals("forced", result.answer());
        assertEquals(3, rounds.requests.size());
        assertFalse(rounds.offered.get(0).isEmpty());
        assertFalse(rounds.offered.get(1).isEmpty());
        assertTrue(rounds.offered.get(2).isEmpty(), "the closing request must offer no tools");
        assertTrue(result.budgetExhausted());
        assertTrue(result.sources().isEmpty(), "a failed lookup is not evidence");
    }

    @Test
    void stopsOfferingToolsOnceTheDeadlineHasPassed()
    {
        FakeTool tool = new FakeTool(ToolResult.ok("s", "body"));
        ScriptedRounds rounds = new ScriptedRounds(
                wants(call("c1", "{\"i\":1}")),
                answer("forced"));
        // The first response arrives well past the deadline, which is only checked between rounds.
        rounds.delayMillis = 120;
        ToolLoop loop = loopWith(rounds, tool, new ToolBudget(Duration.ofMillis(40), 5, 4));

        ToolLoop.Result result = loop.run(opening()).join();

        assertFalse(rounds.offered.get(0).isEmpty(), "the first round is inside the budget");
        assertEquals(1, tool.invocations, "an in-flight round still gets its lookups");
        assertTrue(rounds.offered.get(1).isEmpty(), "the deadline stops any further lookups");
        assertTrue(result.budgetExhausted());
        assertEquals("forced", result.answer());
    }

    @Test
    void replaysAnIdenticalLookupInsteadOfRunningItAgain()
    {
        FakeTool tool = new FakeTool(ToolResult.ok("recipe:x", "body"));
        ScriptedRounds rounds = new ScriptedRounds(
                wants(call("c1", "{\"item_id\":\"x\"}")),
                wants(call("c2", "{\"item_id\":\"x\"}")),
                answer("final"));
        ToolLoop loop = new ToolLoop(rounds, new ToolRegistry(List.of(tool)));

        ToolLoop.Result result = loop.run(opening()).join();

        assertEquals(1, tool.invocations, "a repeated call must not reach the tool");
        assertEquals(List.of("recipe:x"), result.sources(), "and must not duplicate the source");

        String replay = lastToolMessage(rounds.requests.get(2)).content();
        assertTrue(replay.contains("already ran"), "the model should learn it is repeating itself");
        assertTrue(replay.contains("body"), "while still seeing the result");
    }

    @Test
    void answersEveryCallItReplaysEvenBeyondThePerRoundCap()
    {
        FakeTool tool = new FakeTool(ToolResult.ok("s", "body"));
        ScriptedRounds rounds = new ScriptedRounds(
                wants(call("c1", "{\"i\":1}"), call("c2", "{\"i\":2}"), call("c3", "{\"i\":3}")),
                answer("final"));
        ToolLoop loop = loopWith(rounds, tool, budget(3, 2));

        loop.run(opening()).join();

        assertEquals(2, tool.invocations, "only the cap actually runs");

        // The API rejects an assistant turn whose tool calls are not all answered, so the calls
        // over the cap must still come back with something.
        List<ChatMessage> toolMessages = rounds.requests.get(1).stream()
                .filter(message -> ChatMessage.ROLE_TOOL.equals(message.role()))
                .toList();
        assertEquals(List.of("c1", "c2", "c3"),
                toolMessages.stream().map(ChatMessage::toolCallId).toList());
        assertTrue(toolMessages.get(2).content().contains("Not run"));
    }

    @Test
    void ignoresToolCallsThatWereNeverOffered()
    {
        ScriptedRounds rounds = new ScriptedRounds(
                new LlmTurn("partial", List.of(call("c1", "{}"))));
        ToolLoop loop = new ToolLoop(rounds, new ToolRegistry(List.of()));

        ToolLoop.Result result = loop.run(opening()).join();

        assertEquals("partial", result.answer(), "the content is used rather than looping");
        assertEquals(1, rounds.requests.size());
    }

    @Test
    void reportsAnUnknownToolBackToTheModel()
    {
        FakeTool tool = new FakeTool(ToolResult.ok("s", "body"));
        ScriptedRounds rounds = new ScriptedRounds(
                wants(new ToolCall("c1", "no_such_tool", "{}")),
                answer("final"));
        ToolLoop loop = new ToolLoop(rounds, new ToolRegistry(List.of(tool)));

        ToolLoop.Result result = loop.run(opening()).join();

        assertEquals(0, tool.invocations);
        assertTrue(result.sources().isEmpty());
        String reply = lastToolMessage(rounds.requests.get(1)).content();
        assertTrue(reply.contains("no_such_tool"));
        assertTrue(reply.contains(TOOL), "the reply should name the tools that do exist");
    }

    private static ToolLoop loopWith(ScriptedRounds rounds, LlmTool tool, ToolBudget budget)
    {
        return new ToolLoop(rounds, new ToolRegistry(List.of(tool)), budget, ToolLoop.Progress.NONE);
    }

    private static ToolBudget budget(int maxRounds, int maxCallsPerRound)
    {
        return new ToolBudget(Duration.ofSeconds(30), maxRounds, maxCallsPerRound);
    }

    private static List<ChatMessage> opening()
    {
        return List.of(ChatMessage.system("rules"), ChatMessage.user("question"));
    }

    private static LlmTurn answer(String text)
    {
        return new LlmTurn(text, List.of());
    }

    private static LlmTurn wants(ToolCall... calls)
    {
        return new LlmTurn(null, List.of(calls));
    }

    private static ToolCall call(String id, String arguments)
    {
        return new ToolCall(id, TOOL, arguments);
    }

    private static ChatMessage lastToolMessage(List<ChatMessage> messages)
    {
        for (int i = messages.size() - 1; i >= 0; i--)
        {
            if (ChatMessage.ROLE_TOOL.equals(messages.get(i).role()))
            {
                return messages.get(i);
            }
        }
        throw new AssertionError("no tool message in " + messages);
    }

    /** Replays a fixed sequence of model turns and records what each round was sent. */
    private static final class ScriptedRounds implements ToolLoop.Rounds
    {
        private final Deque<LlmTurn> script;
        private final List<List<ChatMessage>> requests = new ArrayList<>();
        private final List<List<LlmTool>> offered = new ArrayList<>();
        private long delayMillis;

        private ScriptedRounds(LlmTurn... turns)
        {
            this.script = new ArrayDeque<>(List.of(turns));
        }

        @Override
        public CompletableFuture<LlmTurn> complete(List<ChatMessage> messages, List<LlmTool> tools)
        {
            requests.add(List.copyOf(messages));
            offered.add(List.copyOf(tools));
            sleep();

            LlmTurn next = script.poll();
            if (next == null)
            {
                return CompletableFuture.failedFuture(
                        new AssertionError("the loop asked for an unscripted round"));
            }
            return CompletableFuture.completedFuture(next);
        }

        private void sleep()
        {
            if (delayMillis <= 0)
            {
                return;
            }
            try
            {
                Thread.sleep(delayMillis);
            }
            catch (InterruptedException error)
            {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static final class FakeTool implements LlmTool
    {
        private final ToolResult result;
        private int invocations;

        private FakeTool(ToolResult result)
        {
            this.result = result;
        }

        @Override
        public String name()
        {
            return TOOL;
        }

        @Override
        public String description()
        {
            return "a test tool";
        }

        @Override
        public JsonObject parametersSchema()
        {
            return new JsonObject();
        }

        @Override
        public ToolResult execute(JsonObject arguments)
        {
            invocations++;
            return result;
        }
    }
}
