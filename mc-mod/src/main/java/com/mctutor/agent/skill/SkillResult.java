package com.mctutor.agent.skill;

import java.util.Objects;
import java.util.Optional;

/**
 * Outcome of one skill tick. {@link Status#RUNNING} means "call tick again"; the other two are
 * terminal. A success message must describe what was verified in the world, not what was tried.
 */
public record SkillResult(Status status, String message, FailureReason reason)
{
    public enum Status
    {
        RUNNING,
        SUCCESS,
        FAILED
    }

    private static final SkillResult RUNNING = new SkillResult(Status.RUNNING, "", null);

    public SkillResult
    {
        Objects.requireNonNull(status, "status");
        message = message == null ? "" : message;
        if (status == Status.FAILED && reason == null)
        {
            throw new IllegalArgumentException("a failed result needs a reason");
        }
    }

    public static SkillResult running()
    {
        return RUNNING;
    }

    public static SkillResult success(String message)
    {
        return new SkillResult(Status.SUCCESS, message, null);
    }

    public static SkillResult failure(FailureReason reason, String message)
    {
        return new SkillResult(Status.FAILED, message, reason);
    }

    public boolean isTerminal()
    {
        return status != Status.RUNNING;
    }

    public boolean succeeded()
    {
        return status == Status.SUCCESS;
    }

    public Optional<FailureReason> failureReason()
    {
        return Optional.ofNullable(reason);
    }

    @Override
    public String toString()
    {
        return status + (reason == null ? "" : "(" + reason + ")") + (message.isEmpty() ? "" : ": " + message);
    }
}
