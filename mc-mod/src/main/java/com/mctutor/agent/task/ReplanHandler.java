package com.mctutor.agent.task;

import com.mctutor.agent.AgentContext;

import java.util.concurrent.CompletableFuture;

/**
 * Produces new steps for a task after a failure (or its first plan). May complete on any thread;
 * the {@link TaskManager} applies the result on the server thread.
 */
public interface ReplanHandler
{
    /** A new plan: steps to run, or {@code done} with a reason when the goal needs nothing more. */
    record Plan(java.util.List<TaskStep> steps, boolean done, String note)
    {
        public static Plan of(java.util.List<TaskStep> steps, String note)
        {
            return new Plan(steps, false, note);
        }

        public static Plan finished(String note)
        {
            return new Plan(java.util.List.of(), true, note);
        }
    }

    /**
     * @param context  read on the server thread before this call returns; do not keep using it
     *                 from other threads
     * @param feedback why a new plan is needed (empty for the first plan)
     */
    CompletableFuture<Plan> replan(AgentTask task, AgentContext context, String feedback);
}
