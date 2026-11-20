package com.mctutor.agent.task;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.skill.Skill;
import com.mctutor.agent.skill.SkillResult;
import com.mctutor.agent.skill.SkillRunner;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Runs tasks for one companion. One task is active; a higher-priority submission suspends it on a
 * stack and it resumes (re-creating its current step's skill) when the interrupting task ends.
 * An equal-priority submission replaces the active task; a lower one waits in a queue.
 * Replans run asynchronously and are applied here on the server thread.
 */
public final class TaskManager
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private final AgentContext context;
    private final SkillRunner runner;
    private final Deque<AgentTask> suspended = new ArrayDeque<>();
    private final Deque<AgentTask> queued = new ArrayDeque<>();
    private final Queue<Runnable> mainThreadWork = new ConcurrentLinkedQueue<>();
    private AgentTask active;

    public TaskManager(AgentContext context, SkillRunner runner)
    {
        this.context = context;
        this.runner = runner;
    }

    public Optional<AgentTask> active()
    {
        return Optional.ofNullable(active);
    }

    public List<AgentTask> suspended()
    {
        return List.copyOf(suspended);
    }

    public List<AgentTask> queued()
    {
        return List.copyOf(queued);
    }

    private java.util.function.Consumer<AgentTask> finishedListener = t -> { };

    /** Called once for every task that finishes, after its own callbacks. */
    public void setFinishedListener(java.util.function.Consumer<AgentTask> listener)
    {
        this.finishedListener = java.util.Objects.requireNonNull(listener);
    }

    private Prerequisite.Resolver prerequisites = Prerequisite.Resolver.NONE;

    /** How missing tools and materials are turned into extra steps (the game installs {@code Prerequisites}). */
    public void setPrerequisiteResolver(Prerequisite.Resolver resolver)
    {
        this.prerequisites = java.util.Objects.requireNonNull(resolver);
    }

    /**
     * Submits a task. At equal priority it waits in the queue behind the active task, unless the
     * active task is open-ended (following), which it replaces.
     */
    public void submit(AgentTask task)
    {
        submit(task, false);
    }

    /** As {@link #submit(AgentTask)}; {@code replace} makes an equal-priority task cancel the active one. */
    public void submit(AgentTask task, boolean replace)
    {
        task.onFinished(done -> finishedListener.accept(done));
        LOGGER.info("Companion {} task submitted: {}", context.companion().getId(), task.describe());
        if (active == null)
        {
            activate(task);
        }
        else if (task.priority() == active.priority() && !replace && !active.isOpenEnded())
        {
            queued.add(task);
        }
        else if (task.priority() > active.priority())
        {
            AgentTask preempted = active;
            preempted.suspend();
            active = null;
            runner.interrupt(context, "preempted by task #" + task.id());
            suspended.push(preempted);
            activate(task);
        }
        else if (task.priority() == active.priority())
        {
            AgentTask replaced = active;
            active = null;
            runner.interrupt(context, "replaced by task #" + task.id());
            replaced.cancel("replaced by \"" + task.goal() + "\"");
            activate(task);
        }
        else
        {
            queued.add(task);
        }
    }

    private void activate(AgentTask task)
    {
        active = task;
        AgentTask.Next next = AgentTask.Next.RUN_STEP;
        if (task.state() == AgentTask.State.PENDING)
        {
            next = task.begin();
        }
        else
        {
            task.resume();
        }
        handle(task, next, "");
    }

    public void tick()
    {
        Runnable work;
        while ((work = mainThreadWork.poll()) != null)
        {
            work.run();
        }
        if (active == null || active.state().isFinished())
        {
            active = null;
            AgentTask next = !suspended.isEmpty() ? suspended.pop() : queued.poll();
            if (next == null)
            {
                return;
            }
            LOGGER.info("Companion {} resuming {}", context.companion().getId(), next.describe());
            activate(next);
            if (active == null)
            {
                return;
            }
        }
        if (active.isRunnable() && !runner.isBusy())
        {
            startCurrentStep(active);
        }
    }

    private void startCurrentStep(AgentTask task)
    {
        TaskStep step = task.currentStep().orElse(null);
        if (step == null)
        {
            handle(task, task.begin(), "");
            return;
        }
        if (step.isSatisfied(context))
        {
            handle(task, task.stepSucceeded("already satisfied"), "");
            return;
        }
        Skill skill = step.createSkill(context);
        runner.run(context, skill, result -> onSkillDone(task, step, skill, result));
    }

    private void onSkillDone(AgentTask task, TaskStep step, Skill skill, SkillResult result)
    {
        step.onSkillEnded(skill, result);
        if (task.state() != AgentTask.State.RUNNING || task.currentStep().orElse(null) != step)
        {
            return;
        }
        if (!result.succeeded() && result.reason() != com.mctutor.agent.skill.FailureReason.INTERRUPTED && step.retryable())
        {
            List<Prerequisite> needs = prerequisites.resolve(context, skill, result);
            Optional<AgentTask.Next> expanded = needs.isEmpty() ? Optional.empty() : task.insertPrerequisites(needs);
            if (expanded.isPresent())
            {
                LOGGER.info("Companion {} task #{} needs {} first", context.companion().getId(), task.id(),
                        needs.stream().map(Prerequisite::key).toList());
                context.companion().say("First I need " + String.join(", ", needs.stream().map(n -> n.step().describe()).toList())
                        + " (" + result.message() + ")");
                handle(task, expanded.get(), "");
                return;
            }
        }
        AgentTask.Next next = result.succeeded() ? task.stepSucceeded(result.message()) : task.stepFailed(result);
        handle(task, next, result.succeeded() ? "" : step.describe() + " failed: " + result);
    }

    private void handle(AgentTask task, AgentTask.Next next, String feedback)
    {
        switch (next)
        {
            case DONE ->
            {
                LOGGER.info("Companion {} task finished: {}", context.companion().getId(), task.describe());
                if (task == active)
                {
                    active = null;
                }
            }
            case REPLAN -> requestPlan(task, feedback);
            case RUN_STEP ->
            {
                // started on the next tick when the runner is idle
            }
        }
    }

    private void requestPlan(AgentTask task, String feedback)
    {
        ReplanHandler handler = task.replanner().orElse(null);
        if (handler == null)
        {
            handle(task, task.planFailed("no planner"), "");
            return;
        }
        LOGGER.info("Companion {} requesting plan for #{}: {}", context.companion().getId(), task.id(), feedback);
        handler.replan(task, context, feedback).whenComplete((plan, error) -> mainThreadWork.add(() ->
        {
            if (task.state() != AgentTask.State.WAITING_FOR_PLAN)
            {
                return;
            }
            AgentTask.Next next;
            if (error != null)
            {
                next = task.planFailed(rootMessage(error));
            }
            else if (plan.done())
            {
                next = task.declareDone(plan.note());
            }
            else
            {
                next = task.applyPlan(plan.steps());
            }
            handle(task, next, "");
        }));
    }

    private static String rootMessage(Throwable error)
    {
        Throwable cause = error;
        while (cause.getCause() != null)
        {
            cause = cause.getCause();
        }
        return cause.getMessage() == null ? cause.toString() : cause.getMessage();
    }

    public boolean pause()
    {
        if (active == null || !active.isRunnable() && active.state() != AgentTask.State.WAITING_FOR_PLAN)
        {
            return false;
        }
        active.pause();
        runner.interrupt(context, "paused");
        context.companion().getNavigation().stop();
        return true;
    }

    public boolean resume()
    {
        return active != null && active.resume();
    }

    /** Cancels the active task; suspended tasks then resume. */
    public boolean cancel(String why)
    {
        if (active == null)
        {
            return false;
        }
        AgentTask task = active;
        active = null;
        runner.interrupt(context, "cancelled");
        task.cancel(why);
        context.companion().getNavigation().stop();
        return true;
    }

    public void cancelAll(String why)
    {
        cancel(why);
        new ArrayList<>(suspended).forEach(task -> task.cancel(why));
        new ArrayList<>(queued).forEach(task -> task.cancel(why));
        suspended.clear();
        queued.clear();
    }

    public String describe()
    {
        StringBuilder out = new StringBuilder(active == null ? "idle" : active.describe());
        suspended.forEach(task -> out.append("\n  suspended: ").append(task.describe()));
        queued.forEach(task -> out.append("\n  queued: ").append(task.describe()));
        runner.lastResult().ifPresent(result -> out.append("\n  last skill: ").append(runner.lastSkill())
                .append(" -> ").append(result));
        return out.toString();
    }
}
