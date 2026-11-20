package com.mctutor.agent.combat;

import com.mctutor.agent.AgentContext;
import com.mctutor.agent.entity.CompanionEntity;
import com.mctutor.agent.skill.movement.SimpleMovementSkills;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Builds the evaluator's input from live entities, and resolves profiles for real creatures. */
public final class CombatSnapshot
{
    private static final int[][] DIRECTIONS = {{1, 0}, {1, 1}, {0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}};

    private CombatSnapshot()
    {
    }

    public static CombatProfile profileOf(LivingEntity entity)
    {
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        String id = key == null ? entity.getType().toString() : key.toString();
        return CombatProfiles.get(id).orElseGet(() -> CombatProfiles.unknown(id, entity.getMaxHealth(),
                entity.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? entity.getAttributeValue(Attributes.ATTACK_DAMAGE) : 2.0,
                entity instanceof net.minecraft.world.entity.monster.RangedAttackMob,
                entity instanceof net.minecraft.world.entity.FlyingMob || entity.isNoGravity()));
    }

    public static List<CombatEvaluator.Threat> threats(AgentContext context)
    {
        CompanionEntity companion = context.companion();
        Optional<Player> owner = companion.owner();
        List<CombatEvaluator.Threat> out = new ArrayList<>();
        for (LivingEntity hostile : context.observer().nearbyHostiles())
        {
            LivingEntity target = hostile instanceof Mob mob ? mob.getTarget() : null;
            boolean primed = hostile instanceof Creeper creeper && creeper.getSwellDir() > 0;
            out.add(new CombatEvaluator.Threat(hostile.getId(), profileOf(hostile), hostile.distanceTo(companion),
                    hostile.getHealth(), target == companion, owner.isPresent() && target == owner.get(), primed));
        }
        return out;
    }

    public static CombatEvaluator.Self self(AgentContext context)
    {
        CompanionEntity companion = context.companion();
        return new CombatEvaluator.Self(companion.getHealth(), companion.getMaxHealth(), companion.getArmorValue(),
                weaponDamage(companion.getItemBySlot(EquipmentSlot.MAINHAND)), escapeRoutes(context), stance(companion));
    }

    /** Attack damage bonus of a main-hand item (0 for non-weapons). */
    public static double weaponDamage(ItemStack stack)
    {
        return stack.getAttributeModifiers(EquipmentSlot.MAINHAND).get(Attributes.ATTACK_DAMAGE).stream()
                .mapToDouble(modifier -> modifier.getAmount()).sum();
    }

    static int escapeRoutes(AgentContext context)
    {
        int routes = 0;
        BlockPos here = context.companion().blockPosition();
        for (int[] dir : DIRECTIONS)
        {
            BlockPos probe = here.offset(dir[0] * 6, 0, dir[1] * 6);
            if (SimpleMovementSkills.findSafeSpot(context, probe, 2).isPresent())
            {
                routes++;
            }
        }
        return routes;
    }

    public static CombatEvaluator.Decision evaluate(AgentContext context)
    {
        return evaluate(context, java.util.Set.of());
    }

    /** As {@link #evaluate(AgentContext)}, leaving out entities the fight has given up on. */
    public static CombatEvaluator.Decision evaluate(AgentContext context, java.util.Set<Integer> ignored)
    {
        List<CombatEvaluator.Threat> threats = new ArrayList<>(threats(context));
        threats.removeIf(t -> ignored.contains(t.entityId()));
        return CombatEvaluator.decide(self(context), threats);
    }

    /** The stance kept in the companion's memory (defensive unless the player changed it). */
    public static CombatEvaluator.Stance stance(CompanionEntity companion)
    {
        return CombatEvaluator.Stance.parse(com.mctutor.agent.memory.MemoryStore.of(companion).stance())
                .orElse(CombatEvaluator.Stance.DEFENSIVE);
    }
}
