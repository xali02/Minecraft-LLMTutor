package com.mctutor.client.engine;

import com.mctutor.client.engine.tool.LlmTool;
import com.mctutor.client.engine.tool.ToolCall;
import com.mctutor.client.engine.tool.ToolRegistry;
import com.mctutor.client.engine.tool.ToolResult;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Lets the model decide what knowledge it needs, runs the lookups, feeds the results back, and
 * stops on a fixed budget.
 *
 * <p>Rather than guessing up front which knowledge a question needs, the loop advertises the
 * registered tools and repeats until the model answers or the budget runs out. The last request
 * is always made with no tools at all, so an answer comes back even from a model that would
 * otherwise keep asking for more.
 *
 * <p>Every state change happens inside a {@link CompletableFuture} callback, strictly one after
 * another, so the plain collections below need no synchronisation. Those callbacks run on HTTP
 * worker threads, which also means {@link Progress} is called off the client main thread and
 * callers must hop back themselves.
 */
public final class ToolLoop
{
    /**
     * One request to the model. Narrow on purpose: it is the only thing the loop needs from the
     * transport, so tests can drive the whole loop with canned turns instead of a live endpoint.
     */
    @FunctionalInterface
    public interface Rounds
    {
        CompletableFuture<LlmTurn> complete(List<ChatMessage> messages, List<LlmTool> tools);
    }

    /**
     * Told when lookups are about to run, so the player sees the wait is doing something.
     *
     * <p>Receives the calls themselves rather than pre-worded text: what to say, and in which
     * language, is the caller's decision.
     */
    @FunctionalInterface
    public interface Progress
    {
        Progress NONE = (round, calls) -> { };

        void onToolRound(int round, List<ToolCall> calls);
    }

    /**
     * @param answer           the model's final text
     * @param sources          citation ids of the lookups that produced knowledge, in call order
     * @param roundsUsed       how many rounds of lookups actually happened
     * @param budgetExhausted  whether the answer came from a model that had run out of budget
     */
    public record Result(String answer, List<String> sources, int roundsUsed,
                         boolean budgetExhausted)
    {
        public Result
        {
            sources = sources == null ? List.of() : List.copyOf(sources);
        }
    }

    private final Rounds rounds;
    private final ToolRegistry registry;
    private final ToolBudget budget;
    private final Progress progress;

    public ToolLoop(Rounds rounds, ToolRegistry registry, ToolBudget budget, Progress progress)
    {
        this.rounds = Objects.requireNonNull(rounds, "rounds");
        this.registry = Objects.requireNonNull(registry, "registry");
        this.budget = Objects.requireNonNull(budget, "budget");
        this.progress = Objects.requireNonNull(progress, "progress");
    }

    public ToolLoop(Rounds rounds, ToolRegistry registry)
    {
        this(rounds, registry, ToolBudget.DEFAULT, Progress.NONE);
    }

    /**
     * @param messages the opening conversation, typically system plus user
     */
    public CompletableFuture<Result> run(List<ChatMessage> messages)
    {
        Objects.requireNonNull(messages, "messages");
        if (messages.isEmpty())
        {
            return CompletableFuture.failedFuture(
                    new DeepSeekException("messages must not be empty"));
        }
        return nextRound(new State(messages, budget.wallClock()));
    }

    private CompletableFuture<Result> nextRound(State state)
    {
        boolean offerTools = !registry.isEmpty()
                && state.round < budget.maxRounds()
                && !state.pastDeadline();

        List<LlmTool> tools = offerTools ? registry.tools() : List.of();
        return rounds.complete(List.copyOf(state.history), tools)
                .thenCompose(turn -> handleTurn(state, turn, offerTools));
    }

    private CompletableFuture<Result> handleTurn(State state, LlmTurn turn, boolean toolsOffered)
    {
        // Without tools on offer the model cannot legitimately request any. Ignoring a request
        // that arrives anyway is what guarantees the loop terminates.
        if (!turn.wantsTools() || !toolsOffered)
        {
            return finish(state, turn);
        }

        state.round++;
        state.history.add(ChatMessage.toolRequest(turn.content(), turn.toolCalls()));
        progress.onToolRound(state.round, turn.toolCalls());

        // The API rejects an assistant turn whose tool calls are not all answered, so calls past
        // the per-round cap get a refusal rather than silence; it also teaches the model the rule.
        int executed = 0;
        for (ToolCall call : turn.toolCalls())
        {
            String content;
            if (executed < budget.maxCallsPerRound())
            {
                content = resolve(state, call).content();
                executed++;
            }
            else
            {
                content = "Not run: at most " + budget.maxCallsPerRound()
                        + " lookups happen per round. Ask again next round if you still need it.";
            }
            state.history.add(ChatMessage.toolResult(call.id(), content));
        }
        return nextRound(state);
    }

    /**
     * Runs a call, or replays an identical earlier one. Repeating a lookup is a common way for a
     * model to stall, and replaying costs no round while the added note nudges it to move on.
     */
    private ToolResult resolve(State state, ToolCall call)
    {
        String key = call.name() + '|' + call.rawArguments();
        ToolResult cached = state.cache.get(key);
        if (cached != null)
        {
            return new ToolResult(
                    cached.status(),
                    "This exact lookup already ran earlier in this conversation and the result "
                            + "has not changed:\n" + cached.content(),
                    cached.source());
        }

        ToolResult result = registry.execute(call);
        state.cache.put(key, result);
        if (result.isEvidence())
        {
            state.sources.add(result.source());
        }
        return result;
    }

    private CompletableFuture<Result> finish(State state, LlmTurn turn)
    {
        return turn.answer()
                .map(answer -> CompletableFuture.completedFuture(new Result(
                        answer,
                        new ArrayList<>(state.sources),
                        state.round,
                        state.round >= budget.maxRounds() || state.pastDeadline())))
                .orElseGet(() -> CompletableFuture.failedFuture(
                        new DeepSeekException("DeepSeek returned an empty answer")));
    }

    /** Everything that changes as the loop advances, kept together so methods stay short. */
    private static final class State
    {
        private final List<ChatMessage> history;
        private final Map<String, ToolResult> cache = new HashMap<>();
        private final Set<String> sources = new LinkedHashSet<>();
        private final long deadlineNanos;
        private int round;

        private State(List<ChatMessage> messages, Duration wallClock)
        {
            this.history = new ArrayList<>(messages);
            this.deadlineNanos = System.nanoTime() + wallClock.toNanos();
        }

        private boolean pastDeadline()
        {
            return System.nanoTime() - deadlineNanos >= 0;
        }
    }
}
