package com.mctutor.agent.combat;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Decides how to respond to nearby threats from a snapshot of the situation. Pure function, so
 * every rule is unit tested. It rejects obviously dangerous plans: low health means retreat,
 * being outmatched means retreat, explosive enemies are never stood next to, and creatures with
 * an AVOID profile are not engaged unless there is no way out.
 */
public final class CombatEvaluator
{
    /** Below this fraction of max health the companion retreats instead of fighting. */
    public static final double RETREAT_HEALTH_FRACTION = 0.3;
    /** Enemies further than this are ignored unless they target us or the owner. */
    public static final double ENGAGE_RADIUS = 12.0;

    public enum Action
    {
        IGNORE, ENGAGE, CLOSE_GAP, HIT_AND_RUN, KEEP_DISTANCE, RETREAT
    }

    /** One observed enemy. {@code primed} is true for a swelling creeper or similar. */
    public record Threat(int entityId, CombatProfile profile, double distance, double health, boolean targetsUs,
                         boolean targetsOwner, boolean primed)
    {
    }

    /** Enemies targeting us are fought (defensive stance) only once this close. */
    public static final double DEFEND_RADIUS = 6.0;
    /** Anything this close is dealt with in every stance. */
    public static final double CONTACT_RADIUS = 2.5;

    /** How readily the companion fights. */
    public enum Stance
    {
        /** Never starts a fight: backs away from attackers, fights only when cornered. */
        PASSIVE("backs away from attackers; fights only when cornered"),
        /** Fights what attacks it or the owner once it comes close; ignores the rest. */
        DEFENSIVE("fights enemies that attack it or you and come close; ignores the rest"),
        /** Fights every hostile creature within reach. */
        AGGRESSIVE("fights every hostile creature nearby");

        private final String meaning;

        Stance(String meaning)
        {
            this.meaning = meaning;
        }

        public String meaning()
        {
            return meaning;
        }

        public static Optional<Stance> parse(String text)
        {
            if (text == null)
            {
                return Optional.empty();
            }
            for (Stance stance : values())
            {
                if (stance.name().equalsIgnoreCase(text.trim()))
                {
                    return Optional.of(stance);
                }
            }
            return Optional.empty();
        }
    }

    /** The companion's own state. {@code escapeRoutes} is the number of safe directions to flee. */
    public record Self(double health, double maxHealth, double armor, double weaponDamage, int escapeRoutes, Stance stance)
    {
        /** Aggressive stance: every hostile in range is a target. */
        public Self(double health, double maxHealth, double armor, double weaponDamage, int escapeRoutes)
        {
            this(health, maxHealth, armor, weaponDamage, escapeRoutes, Stance.AGGRESSIVE);
        }
    }

    public record Decision(Action action, Optional<Threat> target, String reason, double risk)
    {
        @Override
        public String toString()
        {
            return action + target.map(t -> " " + t.profile().entityId() + "@" + Math.round(t.distance())).orElse("")
                    + " (risk " + String.format("%.1f", risk) + "): " + reason;
        }
    }

    private CombatEvaluator()
    {
    }

    public static Decision decide(Self self, List<Threat> threats)
    {
        List<Threat> relevant = threats.stream()
                .filter(t -> t.distance() <= ENGAGE_RADIUS || t.targetsUs() || t.targetsOwner())
                .filter(t -> t.profile().tactic() != CombatProfile.Tactic.AVOID || t.targetsUs() || t.distance() < t.profile().safeDistance())
                .filter(t -> provoked(self.stance(), t))
                .toList();
        if (relevant.isEmpty())
        {
            return new Decision(Action.IGNORE, Optional.empty(), threats.isEmpty() || self.stance() == Stance.AGGRESSIVE
                    ? "no relevant threats" : "nothing is attacking (" + self.stance().name().toLowerCase() + " stance)", 0);
        }
        double risk = risk(self, relevant);
        double power = power(self);
        boolean canFlee = self.escapeRoutes() > 0;

        Optional<Threat> primed = relevant.stream().filter(Threat::primed)
                .filter(t -> t.distance() < t.profile().safeDistance()).findFirst();
        if (primed.isPresent())
        {
            return new Decision(Action.RETREAT, primed, "explosive enemy is about to detonate", risk);
        }
        if (self.health() <= self.maxHealth() * RETREAT_HEALTH_FRACTION && canFlee)
        {
            return new Decision(Action.RETREAT, nearest(relevant), "health critically low ("
                    + Math.round(self.health()) + "/" + Math.round(self.maxHealth()) + ")", risk);
        }
        if (risk > power && canFlee)
        {
            return new Decision(Action.RETREAT, nearest(relevant), "outmatched: risk " + Math.round(risk)
                    + " exceeds strength " + Math.round(power) + " against " + relevant.size() + " enemies", risk);
        }
        Threat target = pickTarget(relevant);
        if (self.stance() == Stance.PASSIVE)
        {
            return canFlee
                    ? new Decision(Action.KEEP_DISTANCE, Optional.of(target), "passive stance: backing away from "
                            + target.profile().entityId(), risk)
                    : new Decision(Action.ENGAGE, Optional.of(target), "passive stance but cornered: fighting back", risk);
        }
        CombatProfile.Tactic tactic = target.profile().tactic();
        if (tactic == CombatProfile.Tactic.AVOID)
        {
            return canFlee
                    ? new Decision(Action.KEEP_DISTANCE, Optional.of(target), "profile says avoid " + target.profile().entityId(), risk)
                    : new Decision(Action.ENGAGE, Optional.of(target), "cornered by an avoid-profile enemy: fighting back", risk);
        }
        return switch (tactic)
        {
            case CLOSE_GAP -> new Decision(Action.CLOSE_GAP, Optional.of(target), "ranged attacker: close in and strafe", risk);
            case HIT_AND_RUN -> new Decision(Action.HIT_AND_RUN, Optional.of(target), "explosive: strike once, back off beyond "
                    + target.profile().safeDistance() + " blocks", risk);
            default -> new Decision(Action.ENGAGE, Optional.of(target), "melee enemy within reach of our strength", risk);
        };
    }

    /**
     * Whether a threat calls for a response in this stance. Aggressive: any. Defensive: it attacks
     * the owner, attacks us from close by (or from range when it shoots), or is in contact, or is
     * about to explode. Passive: it attacks us from close by, is in contact, or is about to explode.
     */
    static boolean provoked(Stance stance, Threat t)
    {
        if (stance == Stance.AGGRESSIVE || t.distance() <= CONTACT_RADIUS || t.primed())
        {
            return true;
        }
        boolean shooter = t.profile().attack() == CombatProfile.AttackType.RANGED
                || t.profile().attack() == CombatProfile.AttackType.MAGIC;
        boolean attacking = t.targetsUs() && (t.distance() <= DEFEND_RADIUS || shooter && t.distance() <= t.profile().attackRange());
        return stance == Stance.DEFENSIVE ? attacking || t.targetsOwner() : attacking;
    }

    /** Enemies attacking the owner or us come first, then the most dangerous per distance. */
    static Threat pickTarget(List<Threat> threats)
    {
        return threats.stream().max(Comparator
                .comparingInt((Threat t) -> t.targetsOwner() ? 2 : t.targetsUs() ? 1 : 0)
                .thenComparingDouble(t -> t.profile().threat() / Math.max(1.0, t.distance()))).orElseThrow();
    }

    static Optional<Threat> nearest(List<Threat> threats)
    {
        return threats.stream().min(Comparator.comparingDouble(Threat::distance));
    }

    /** Sum of threat weighted by closeness: an enemy at the door counts fully, one 12 blocks away a third. */
    static double risk(Self self, List<Threat> threats)
    {
        double total = 0;
        for (Threat t : threats)
        {
            double closeness = 1.0 - Math.min(t.distance(), ENGAGE_RADIUS) / (ENGAGE_RADIUS * 1.5);
            total += t.profile().threat() * 2.0 * closeness;
        }
        return total;
    }

    /** Rough fighting strength: health, armor and weapon damage on a comparable scale. */
    static double power(Self self)
    {
        return self.health() * 0.6 + self.armor() * 0.5 + self.weaponDamage() * 1.5;
    }
}
