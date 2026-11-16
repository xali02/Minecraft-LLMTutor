package com.mctutor.agent.combat;

/**
 * Structured description of a creature for combat decisions. Pure data. Vanilla baselines live
 * in {@link CombatProfiles}; mod adapters can register more.
 *
 * @param attackRange   blocks at which it can hurt the companion
 * @param damage        typical damage per hit (half-hearts) on normal difficulty
 * @param threat        1 (harmless) .. 10 (boss); used by the evaluator to weigh enemies
 * @param safeDistance  distance to keep when the tactic says to keep away
 */
public record CombatProfile(String entityId, AttackType attack, double attackRange, double damage, Movement movement,
                            int threat, Tactic tactic, double safeDistance, String mechanics, String weaknesses)
{
    public enum AttackType
    {
        MELEE, LEAP_MELEE, RANGED, EXPLOSIVE, MAGIC, NONE
    }

    public enum Movement
    {
        WALK, CLIMB, FLY, SWIM, TELEPORT, STATIONARY
    }

    /** Baseline approach for this creature, which the evaluator may override. */
    public enum Tactic
    {
        /** Fight in melee. */
        ENGAGE,
        /** Ranged attacker: close the gap fast, strafing, then fight in melee. */
        CLOSE_GAP,
        /** Explodes: strike once, then back off beyond its blast before it detonates. */
        HIT_AND_RUN,
        /** Too dangerous or should not be provoked: keep away. */
        AVOID
    }

    public CombatProfile
    {
        threat = Math.max(1, Math.min(10, threat));
    }

    public String summary()
    {
        return entityId + ": " + attack.name().toLowerCase() + " attack, range " + attackRange + ", ~" + damage
                + " dmg, threat " + threat + "/10, tactic " + tactic.name().toLowerCase()
                + (mechanics.isEmpty() ? "" : "; " + mechanics) + (weaknesses.isEmpty() ? "" : "; weak to " + weaknesses);
    }
}
