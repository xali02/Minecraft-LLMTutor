package com.mctutor.agent.task;

import com.mctutor.agent.skill.FailureReason;
import com.mctutor.agent.skill.SkillResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * A goal decomposed into ordered steps, with its own lifecycle. This class is the pure state
 * machine (no world access) so it can be unit tested; {@link TaskManager} drives it in game.
 *
 * <pre>
 * PENDING -> RUNNING -> COMPLETED
 *              |  ^ \-> FAILED | CANCELLED
 *              v  |
 *            PAUSED / SUSPENDED (user pause, or preempted by a higher-priority task)
 *              |
 *          WAITING_FOR_PLAN (a replan was requested; resumes with new steps or fails)
 * </pre>
 */
public final class AgentTask
{
    public enum State
    {
        PENDING, RUNNING, PAUSED, SUSPENDED, WAITING_FOR_PLAN, COMPLETED, FAILED, CANCELLED;

        public boolean isFinished()
        {
            return this == COMPLETED || this == FAILED || this == CANCELLED;
        }
    }

    /** What the manager should do after a step result. */
    public enum Next
    {
        RUN_STEP, REPLAN, DONE
    }

    public static final int PRIORITY_IDLE = 0;
    public static final int PRIORITY_NORMAL = 50;
    public static final int PRIORITY_URGENT = 100;

    private static final AtomicInteger IDS = new AtomicInteger();

    private final int id = IDS.incrementAndGet();
    private final String goal;
    private final int priority;
    private final List<TaskStep> steps = new ArrayList<>();
    private final List<String> history = new ArrayList<>();
    private final ReplanHandler replanner;
    private final int maxReplans;
    private Consumer<AgentTask> onFinished = task -> { };
    private State state = State.PENDING;
    private int cursor;
    private int attempts;
    private int replans;
    private String outcome = "";
    private int prerequisites;
    private final java.util.Map<String, Integer> needCounts = new java.util.HashMap<>();
    /** A need may be inserted this often per task (a second try covers a partly met need). */
    public static final int MAX_TRIES_PER_NEED = 2;
    private boolean openEnded;

    public AgentTask(String goal, int priority, List<TaskStep> steps, ReplanHandler replanner, int maxReplans)
    {
        this.goal = Objects.requireNonNull(goal, "goal");
        this.priority = priority;
        this.steps.addAll(steps);
        this.replanner = replanner;
        this.maxReplans = maxReplans;
        if (steps.isEmpty() && replanner == null)
        {
            throw new IllegalArgumentException("a task needs steps or a planner");
        }
    }

    public static AgentTask single(String goal, int priority, TaskStep step)
    {
        return new AgentTask(goal, priority, List.of(step), null, 0);
    }

    public AgentTask onFinished(Consumer<AgentTask> callback)
    {
        // Callbacks chain, so a command reporter and the memory recorder can both listen.
        this.onFinished = this.onFinished.andThen(Objects.requireNonNull(callback));
        return this;
    }

    public int id() { return id; }
    public String goal() { return goal; }
    public int priority() { return priority; }
    public State state() { return state; }
    public String outcome() { return outcome; }
    public int cursor() { return cursor; }
    public int stepCount() { return steps.size(); }
    public int attempts() { return attempts; }
    public List<String> history() { return List.copyOf(history); }
    public Optional<ReplanHandler> replanner() { return Optional.ofNullable(replanner); }

    public Optional<TaskStep> currentStep()
    {
        return cursor < steps.size() ? Optional.of(steps.get(cursor)) : Optional.empty();
    }

    /** Starts or continues. Returns REPLAN for a planner task with no steps yet. */
    public Next begin()
    {
        requireNotFinished();
        state = State.RUNNING;
        if (steps.isEmpty())
        {
            state = State.WAITING_FOR_PLAN;
            return Next.REPLAN;
        }
        return cursor < steps.size() ? Next.RUN_STEP : finish(State.COMPLETED, "all steps done");
    }

    /** Called when a step's skill ended or the step was found already satisfied. */
    public Next stepSucceeded(String message)
    {
        requireNotFinished();
        history.add("ok   " + steps.get(cursor).describe() + " -> " + message);
        cursor++;
        attempts = 0;
        return cursor < steps.size() ? Next.RUN_STEP : finish(State.COMPLETED, message);
    }

    /**
     * Records a failed attempt. Interruptions do not count. After the step's attempt budget is
     * spent the task asks for a replan (if it has a planner and replans left) or fails.
     */
    public Next stepFailed(SkillResult result)
    {
        requireNotFinished();
        if (result.reason() == FailureReason.INTERRUPTED)
        {
            return Next.RUN_STEP;
        }
        TaskStep step = steps.get(cursor);
        attempts++;
        history.add("fail " + step.describe() + " (attempt " + attempts + ") -> " + result);
        boolean permanent = result.reason() == FailureReason.WRONG_TOOL || result.reason() == FailureReason.NOT_FOUND
                || result.reason() == FailureReason.HAZARD || result.reason() == FailureReason.UNSUPPORTED
                || result.reason() == FailureReason.MISSING_MATERIALS || result.reason() == FailureReason.INVALID_TARGET;
        if (!permanent && attempts < step.maxAttempts())
        {
            return Next.RUN_STEP;
        }
        if (replanner != null && replans < maxReplans)
        {
            replans++;
            state = State.WAITING_FOR_PLAN;
            return Next.REPLAN;
        }
        return finish(State.FAILED, step.describe() + " failed: " + result);
    }

    /** Prerequisite steps one task may insert in total, so a dependency chain cannot grow without end. */
    public static final int MAX_PREREQUISITES = 12;

    /**
     * Inserts steps that obtain what the current step lacks (a tool, materials, fuel), to run
     * before it is tried again. Each need is identified by a key and inserted at most
     * {@link #MAX_TRIES_PER_NEED} times, so a need that keeps failing ends the task. Returns RUN_STEP when
     * the steps were inserted, or empty when they were refused.
     */
    public Optional<Next> insertPrerequisites(List<Prerequisite> needs)
    {
        requireNotFinished();
        if (needs.isEmpty() || prerequisites + needs.size() > MAX_PREREQUISITES
                || needs.stream().anyMatch(need -> needCounts.getOrDefault(need.key(), 0) >= MAX_TRIES_PER_NEED))
        {
            return Optional.empty();
        }
        List<TaskStep> inserted = new ArrayList<>();
        for (Prerequisite need : needs)
        {
            needCounts.merge(need.key(), 1, Integer::sum);
            inserted.add(need.step());
        }
        steps.addAll(cursor, inserted);
        prerequisites += needs.size();
        attempts = 0;
        history.add("need " + String.join(", ", needs.stream().map(Prerequisite::key).toList()) + " -> "
                + inserted.size() + " step(s) first");
        return Optional.of(Next.RUN_STEP);
    }

    /** Marks a task that never ends by itself (following): an equal-priority request replaces it instead of queueing. */
    public AgentTask openEnded()
    {
        this.openEnded = true;
        return this;
    }

    public boolean isOpenEnded()
    {
        return openEnded;
    }

    /** Replaces the remaining steps with a new plan (from the replanner). */
    public Next applyPlan(List<TaskStep> newSteps)
    {
        requireNotFinished();
        if (newSteps.isEmpty())
        {
            return finish(State.FAILED, "planner returned no steps");
        }
        steps.subList(cursor, steps.size()).clear();
        steps.addAll(newSteps);
        attempts = 0;
        history.add("plan " + newSteps.size() + " new step(s)");
        state = State.RUNNING;
        return Next.RUN_STEP;
    }

    public Next planFailed(String why)
    {
        return finish(State.FAILED, "replanning failed: " + why);
    }

    /** A planner may declare the goal achieved without more steps. */
    public Next declareDone(String why)
    {
        return finish(State.COMPLETED, why);
    }

    public void pause()
    {
        if (state == State.RUNNING || state == State.SUSPENDED)
        {
            state = State.PAUSED;
        }
    }

    public void suspend()
    {
        if (state == State.RUNNING)
        {
            state = State.SUSPENDED;
        }
    }

    /** Continues a paused or suspended task. Returns false when it was in neither state. */
    public boolean resume()
    {
        if (state == State.PAUSED || state == State.SUSPENDED)
        {
            state = State.RUNNING;
            return true;
        }
        return false;
    }

    public boolean isRunnable()
    {
        return state == State.RUNNING;
    }

    public void cancel(String why)
    {
        if (!state.isFinished())
        {
            finish(State.CANCELLED, why);
        }
    }

    private Next finish(State end, String why)
    {
        state = end;
        outcome = why;
        onFinished.accept(this);
        return Next.DONE;
    }

    private void requireNotFinished()
    {
        if (state.isFinished())
        {
            throw new IllegalStateException("task " + id + " already " + state);
        }
    }

    public String describe()
    {
        String step = currentStep().map(TaskStep::describe).orElse("-");
        return "#" + id + " \"" + goal + "\" [" + state + "] step " + Math.min(cursor + 1, Math.max(1, steps.size()))
                + "/" + steps.size() + ": " + step + (outcome.isEmpty() ? "" : " | " + outcome);
    }
}
