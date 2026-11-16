package com.mctutor.agent.combat;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static com.mctutor.agent.combat.CombatProfile.AttackType;
import static com.mctutor.agent.combat.CombatProfile.Movement;
import static com.mctutor.agent.combat.CombatProfile.Tactic;

/**
 * Registry of combat profiles by entity type id. Ships vanilla baselines; mod adapters register
 * profiles for modded creatures. Unknown creatures get a conservative profile derived from their
 * attributes ({@link #unknown}), never an optimistic guess.
 */
public final class CombatProfiles
{
    private static final Map<String, CombatProfile> PROFILES = new ConcurrentHashMap<>();
    private static volatile Map<String, CombatProfile> overlay = Map.of();

    static
    {
        melee("minecraft:zombie", 3.0, 3, "slow; burns in daylight; calls nearby zombies", "smite, sunlight");
        melee("minecraft:husk", 3.0, 3, "causes hunger; does not burn", "smite");
        melee("minecraft:drowned", 3.0, 3, "may throw tridents in water", "smite");
        melee("minecraft:zombie_villager", 3.0, 3, "", "smite");
        register(new CombatProfile("minecraft:skeleton", AttackType.RANGED, 15.0, 3.0, Movement.WALK, 4, Tactic.CLOSE_GAP, 0,
                "shoots arrows; backs away from melee; burns in daylight", "smite, shields, cover"));
        register(new CombatProfile("minecraft:stray", AttackType.RANGED, 15.0, 3.0, Movement.WALK, 4, Tactic.CLOSE_GAP, 0,
                "arrows cause slowness", "smite"));
        register(new CombatProfile("minecraft:spider", AttackType.LEAP_MELEE, 2.5, 2.0, Movement.CLIMB, 3, Tactic.ENGAGE, 0,
                "climbs walls, leaps; neutral in daylight", "bane of arthropods"));
        register(new CombatProfile("minecraft:cave_spider", AttackType.LEAP_MELEE, 2.5, 2.0, Movement.CLIMB, 4, Tactic.ENGAGE, 0,
                "poisons; fits through 1-block gaps", "bane of arthropods"));
        register(new CombatProfile("minecraft:creeper", AttackType.EXPLOSIVE, 3.0, 25.0, Movement.WALK, 7, Tactic.HIT_AND_RUN, 7.0,
                "swells for 1.5s then explodes (radius ~3); destroys blocks", "knockback, ranged attacks"));
        register(new CombatProfile("minecraft:enderman", AttackType.MELEE, 2.5, 7.0, Movement.TELEPORT, 6, Tactic.AVOID, 8.0,
                "neutral unless looked at or hit; teleports", "water"));
        register(new CombatProfile("minecraft:witch", AttackType.MAGIC, 8.0, 6.0, Movement.WALK, 5, Tactic.CLOSE_GAP, 0,
                "throws harmful potions, heals itself", "fast melee"));
        register(new CombatProfile("minecraft:slime", AttackType.MELEE, 2.0, 2.0, Movement.WALK, 2, Tactic.ENGAGE, 0,
                "splits when killed", ""));
        register(new CombatProfile("minecraft:phantom", AttackType.MELEE, 2.0, 2.0, Movement.FLY, 3, Tactic.ENGAGE, 0,
                "swoops from the air", "smite"));
        register(new CombatProfile("minecraft:silverfish", AttackType.MELEE, 1.5, 1.0, Movement.WALK, 2, Tactic.ENGAGE, 0,
                "calls other silverfish", ""));
        register(new CombatProfile("minecraft:pillager", AttackType.RANGED, 12.0, 4.0, Movement.WALK, 5, Tactic.CLOSE_GAP, 0,
                "crossbow", ""));
        register(new CombatProfile("minecraft:vindicator", AttackType.MELEE, 2.5, 13.0, Movement.WALK, 7, Tactic.AVOID, 8.0,
                "axe hits very hard", ""));
        register(new CombatProfile("minecraft:blaze", AttackType.RANGED, 16.0, 5.0, Movement.FLY, 6, Tactic.AVOID, 16.0,
                "fireballs; flies", "snowballs, water"));
        register(new CombatProfile("minecraft:ghast", AttackType.EXPLOSIVE, 64.0, 6.0, Movement.FLY, 6, Tactic.AVOID, 20.0,
                "explosive fireballs from far away", "deflecting fireballs"));
        register(new CombatProfile("minecraft:wither_skeleton", AttackType.MELEE, 2.5, 8.0, Movement.WALK, 7, Tactic.AVOID, 8.0,
                "wither effect", "smite"));
        register(new CombatProfile("minecraft:warden", AttackType.MELEE, 3.0, 30.0, Movement.WALK, 10, Tactic.AVOID, 24.0,
                "blind, tracks vibrations; ranged sonic boom", "sneaking away"));
        register(new CombatProfile("minecraft:wither", AttackType.EXPLOSIVE, 30.0, 12.0, Movement.FLY, 10, Tactic.AVOID, 30.0,
                "boss", ""));
        register(new CombatProfile("minecraft:ender_dragon", AttackType.MAGIC, 30.0, 15.0, Movement.FLY, 10, Tactic.AVOID, 30.0,
                "boss", ""));
    }

    private CombatProfiles()
    {
    }

    private static void melee(String id, double damage, int threat, String mechanics, String weaknesses)
    {
        register(new CombatProfile(id, AttackType.MELEE, 2.5, damage, Movement.WALK, threat, Tactic.ENGAGE, 0, mechanics, weaknesses));
    }

    public static void register(CombatProfile profile)
    {
        PROFILES.put(profile.entityId(), profile);
    }

    /** Profiles from mod adapters; they take precedence over the built-in ones. */
    public static void setOverlay(Map<String, CombatProfile> profiles)
    {
        overlay = Map.copyOf(profiles);
    }

    public static Optional<CombatProfile> get(String entityId)
    {
        CombatProfile adapted = overlay.get(entityId);
        return Optional.ofNullable(adapted != null ? adapted : PROFILES.get(entityId));
    }

    /**
     * Conservative profile for a creature nobody described: threat from its health and attack
     * damage, rounded up, and it is avoided unless clearly weak.
     */
    public static CombatProfile unknown(String entityId, double maxHealth, double attackDamage)
    {
        return unknown(entityId, maxHealth, attackDamage, false, false);
    }

    /** As {@link #unknown(String, double, double)}, also using what its class says: ranged attacker, flyer. */
    public static CombatProfile unknown(String entityId, double maxHealth, double attackDamage, boolean ranged, boolean flying)
    {
        int threat = (int) Math.ceil(Math.max(maxHealth / 10.0, attackDamage / 1.5)) + 1;
        Tactic tactic = threat <= 3 ? (ranged ? Tactic.CLOSE_GAP : Tactic.ENGAGE) : Tactic.AVOID;
        return new CombatProfile(entityId, ranged ? AttackType.RANGED : AttackType.MELEE, ranged ? 15.0 : 3.0, attackDamage,
                flying ? Movement.FLY : Movement.WALK, threat, tactic, ranged ? 16.0 : 10.0,
                "unknown creature: no profile, judged from attributes" + (ranged ? " (ranged attacker)" : "")
                        + (flying ? " (flies)" : ""), "");
    }

    public static int size()
    {
        return PROFILES.size();
    }
}
