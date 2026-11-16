package com.mctutor.agent.combat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static com.mctutor.agent.combat.CombatEvaluator.Action;
import static com.mctutor.agent.combat.CombatEvaluator.Self;
import static com.mctutor.agent.combat.CombatEvaluator.Threat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatEvaluatorTest
{
    private static final Self HEALTHY_WITH_SWORD = new Self(20, 20, 0, 5, 8);

    private static Threat threat(String id, double distance)
    {
        return new Threat(id.hashCode(), CombatProfiles.get(id).orElseThrow(), distance, 20, true, false, false);
    }

    private static Action decide(Self self, Threat... threats)
    {
        return CombatEvaluator.decide(self, List.of(threats)).action();
    }

    @Test
    void differentiatesTheFourBaselineMobs()
    {
        assertEquals(Action.ENGAGE, decide(HEALTHY_WITH_SWORD, threat("minecraft:zombie", 4)));
        assertEquals(Action.CLOSE_GAP, decide(HEALTHY_WITH_SWORD, threat("minecraft:skeleton", 10)));
        assertEquals(Action.ENGAGE, decide(HEALTHY_WITH_SWORD, threat("minecraft:spider", 4)));
        assertEquals(Action.HIT_AND_RUN, decide(HEALTHY_WITH_SWORD, threat("minecraft:creeper", 5)));
    }

    @Test
    void retreatsFromASwellingCreeperEvenWhenStrong()
    {
        Threat swelling = new Threat(1, CombatProfiles.get("minecraft:creeper").orElseThrow(), 3, 20, true, false, true);
        CombatEvaluator.Decision decision = CombatEvaluator.decide(HEALTHY_WITH_SWORD, List.of(swelling));
        assertEquals(Action.RETREAT, decision.action());
        assertTrue(decision.reason().contains("detonate"));
    }

    @Test
    void retreatsAtCriticallyLowHealth()
    {
        Self hurt = new Self(5, 20, 0, 5, 8);
        CombatEvaluator.Decision decision = CombatEvaluator.decide(hurt, List.of(threat("minecraft:zombie", 3)));
        assertEquals(Action.RETREAT, decision.action());
        assertTrue(decision.reason().contains("health"));
    }

    @Test
    void refusesToFightAGroupItCannotBeat()
    {
        Self unarmed = new Self(20, 20, 0, 0, 8);
        CombatEvaluator.Decision decision = CombatEvaluator.decide(unarmed, List.of(
                threat("minecraft:zombie", 2), threat("minecraft:zombie", 3), threat("minecraft:skeleton", 5),
                threat("minecraft:spider", 3)));
        assertEquals(Action.RETREAT, decision.action());
        assertTrue(decision.reason().contains("outmatched"));
    }

    @Test
    void fightsBackWhenCornered()
    {
        Self cornered = new Self(5, 20, 0, 5, 0);
        assertEquals(Action.ENGAGE, decide(cornered, threat("minecraft:zombie", 2)));
        Self corneredByEnderman = new Self(20, 20, 0, 5, 0);
        assertEquals(Action.ENGAGE, decide(corneredByEnderman, threat("minecraft:enderman", 2)));
    }

    @Test
    void avoidsDangerousProfilesAndIgnoresDistantPassiveOnes()
    {
        assertEquals(Action.KEEP_DISTANCE, decide(HEALTHY_WITH_SWORD, threat("minecraft:warden", 6)));
        Threat farNeutralEnderman = new Threat(2, CombatProfiles.get("minecraft:enderman").orElseThrow(), 11, 40, false, false, false);
        assertEquals(Action.IGNORE, decide(HEALTHY_WITH_SWORD, farNeutralEnderman));
        assertEquals(Action.IGNORE, CombatEvaluator.decide(HEALTHY_WITH_SWORD, List.of()).action());
    }

    @Test
    void prioritisesEnemiesAttackingTheOwner()
    {
        Threat onUs = new Threat(1, CombatProfiles.get("minecraft:zombie").orElseThrow(), 2, 20, true, false, false);
        Threat onOwner = new Threat(2, CombatProfiles.get("minecraft:spider").orElseThrow(), 8, 16, false, true, false);
        CombatEvaluator.Decision decision = CombatEvaluator.decide(HEALTHY_WITH_SWORD, List.of(onUs, onOwner));
        assertEquals(2, decision.target().orElseThrow().entityId());
    }

    @Test
    void unknownCreaturesGetConservativeProfiles()
    {
        CombatProfile strong = CombatProfiles.unknown("somemod:golem", 100, 15);
        assertEquals(CombatProfile.Tactic.AVOID, strong.tactic());
        CombatProfile weak = CombatProfiles.unknown("somemod:rat", 8, 1);
        assertEquals(CombatProfile.Tactic.ENGAGE, weak.tactic());
    }
}
