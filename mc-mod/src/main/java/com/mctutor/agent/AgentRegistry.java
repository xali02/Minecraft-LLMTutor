package com.mctutor.agent;

import com.mctutor.MCTutorMod;
import com.mctutor.agent.entity.CompanionEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/** Registers the companion entity type and its attributes on the mod event bus. */
public final class AgentRegistry
{
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, MCTutorMod.MOD_ID);

    public static final RegistryObject<EntityType<CompanionEntity>> COMPANION = ENTITIES.register("companion",
            () -> EntityType.Builder.<CompanionEntity>of(CompanionEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F)
                    .clientTrackingRange(10)
                    .build(MCTutorMod.MOD_ID + ":companion"));

    private AgentRegistry()
    {
    }

    public static void register(IEventBus modBus)
    {
        ENTITIES.register(modBus);
        modBus.addListener(AgentRegistry::onAttributes);
    }

    private static void onAttributes(EntityAttributeCreationEvent event)
    {
        event.put(COMPANION.get(), CompanionEntity.createAttributes().build());
    }
}
