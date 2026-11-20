package com.mctutor.agent.combat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.mctutor.agent.combat.CombatEvaluator.Action;
import static com.mctutor.agent.combat.CombatEvaluator.Self;
import static com.mctutor.agent.combat.CombatEvaluator.Stance;
import static com.mctutor.agent.combat.CombatEvaluator.Threat;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CombatStanceTest
{
    private static Self self(Stance stance)
    {
        return new Self(20, 20, 0, 5, 8, stance);
    }

    private static Threat threat(String id, double distance, boolean targetsUs, boolean targetsOwner)
    {
        return new Threat(id.hashCode(), CombatProfiles.get(id).orElseThrow(), distance, 20, targetsUs, targetsOwner, false);
    }

    private static Action decide(Stance stance, Threat... threats)
    {
        return CombatEvaluator.decide(self(stance), List.of(threats)).action();
    }

    @Test
    void defensiveIgnoresMonstersThatAreNotAttacking()
    {
        assertEquals(Action.IGNORE, decide(Stance.DEFENSIVE, threat("minecraft:zombie", 8, false, false)));
        assertEquals(Action.ENGAGE, decide(Stance.AGGRESSIVE, threat("minecraft:zombie", 8, false, false)));
    }

    @Test
    void defensiveWaitsUntilAnAttackerIsClose()
    {
        assertEquals(Action.IGNORE, decide(Stance.DEFENSIVE, threat("minecraft:zombie", 10, true, false)));
        assertEquals(Action.ENGAGE, decide(Stance.DEFENSIVE, threat("minecraft:zombie", 5, true, false)));
    }

    @Test
    void defensiveAnswersShootersInRangeAndDefendsTheOwner()
    {
        assertEquals(Action.CLOSE_GAP, decide(Stance.DEFENSIVE, threat("minecraft:skeleton", 12, true, false)));
        assertEquals(Action.ENGAGE, decide(Stance.DEFENSIVE, threat("minecraft:zombie", 9, false, true)));
    }

    @Test
    void anythingInContactIsDealtWith()
    {
        assertEquals(Action.ENGAGE, decide(Stance.DEFENSIVE, threat("minecraft:zombie", 2, false, false)));
    }

    @Test
    void passiveBacksAwayAndFightsOnlyWhenCornered()
    {
        assertEquals(Action.KEEP_DISTANCE, decide(Stance.PASSIVE, threat("minecraft:zombie", 4, true, false)));
        assertEquals(Action.IGNORE, decide(Stance.PASSIVE, threat("minecraft:zombie", 9, false, true)));
        Self cornered = new Self(20, 20, 0, 5, 0, Stance.PASSIVE);
        assertEquals(Action.ENGAGE, CombatEvaluator.decide(cornered, List.of(threat("minecraft:zombie", 3, true, false))).action());
    }

    @Test
    void parsesStanceNames()
    {
        assertEquals(Stance.PASSIVE, Stance.parse(" Passive ").orElseThrow());
        assertEquals(true, Stance.parse("berserk").isEmpty());
    }
}
