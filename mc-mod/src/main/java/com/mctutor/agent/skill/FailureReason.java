package com.mctutor.agent.skill;

/** Why a skill ended without succeeding. Reported to the planner and the LLM verbatim. */
public enum FailureReason
{
    TIMEOUT,
    NO_PATH,
    UNREACHABLE,
    HAZARD,
    INVALID_TARGET,
    NOT_FOUND,
    WRONG_TOOL,
    CANNOT_HARVEST,
    INVENTORY_FULL,
    MISSING_MATERIALS,
    VERIFICATION_FAILED,
    INTERRUPTED,
    DANGER,
    UNSUPPORTED
}
