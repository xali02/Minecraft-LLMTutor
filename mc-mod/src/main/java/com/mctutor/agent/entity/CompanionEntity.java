package com.mctutor.agent.entity;

import com.mctutor.agent.AgentBrain;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.FluidTags;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.Optional;
import java.util.UUID;

/**
 * The AI companion NPC. A server-authoritative {@link PathfinderMob}: it moves with vanilla
 * ground navigation, can be attacked, and keeps a 27-slot backpack plus vanilla equipment slots.
 * Behaviour is driven by the agent runtime ({@code com.mctutor.agent}), not by vanilla goals.
 */
public class CompanionEntity extends PathfinderMob
{
    public static final int BACKPACK_SIZE = 27;
    private static final String TAG_INVENTORY = "Backpack";
    private static final String TAG_OWNER = "Owner";
    private static final String TAG_SKIN = "Skin";
    private static final String TAG_SLIM = "Slim";
    private static final net.minecraft.network.syncher.EntityDataAccessor<String> DATA_SKIN =
            net.minecraft.network.syncher.SynchedEntityData.defineId(CompanionEntity.class, net.minecraft.network.syncher.EntityDataSerializers.STRING);
    private static final net.minecraft.network.syncher.EntityDataAccessor<Boolean> DATA_SLIM =
            net.minecraft.network.syncher.SynchedEntityData.defineId(CompanionEntity.class, net.minecraft.network.syncher.EntityDataSerializers.BOOLEAN);

    private final SimpleContainer backpack = new SimpleContainer(BACKPACK_SIZE);
    private UUID ownerId;
    private AgentBrain brain;

    public CompanionEntity(EntityType<? extends CompanionEntity> type, Level level)
    {
        super(type, level);
        setCanPickUpLoot(true);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation ground)
        {
            ground.setCanOpenDoors(true);
            ground.setCanFloat(true);
        }
    }

    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level)
    {
        return new com.mctutor.agent.navigation.CompanionNavigation(this, level);
    }

    @Override
    protected void defineSynchedData()
    {
        super.defineSynchedData();
        entityData.define(DATA_SKIN, "steve");
        entityData.define(DATA_SLIM, false);
    }

    /** Skin id: a default skin name, {@code file:<name>} or {@code player:<Name>} (resolved on the client). */
    public String skin()
    {
        return entityData.get(DATA_SKIN);
    }

    public boolean slim()
    {
        return entityData.get(DATA_SLIM);
    }

    public void setAppearance(String skin, boolean slim)
    {
        entityData.set(DATA_SKIN, skin);
        entityData.set(DATA_SLIM, slim);
    }

    public static AttributeSupplier.Builder createAttributes()
    {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 48.0);
    }

    /** Server-side agent state; created lazily so the client never builds one. */
    public AgentBrain brain()
    {
        if (brain == null)
        {
            if (level().isClientSide)
            {
                throw new IllegalStateException("the agent brain only exists on the server");
            }
            brain = new AgentBrain(this);
        }
        return brain;
    }

    @Override
    protected void customServerAiStep()
    {
        super.customServerAiStep();
        if (isInWater() && getFluidHeight(FluidTags.WATER) > getFluidJumpThreshold())
        {
            getJumpControl().jump();
        }
        brain().tick();
    }

    @Override
    public boolean hurt(DamageSource source, float amount)
    {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide)
        {
            brain().context().observer().invalidateEntities();
            brain().threats().onHurt();
        }
        return hurt;
    }

    public SimpleContainer backpack()
    {
        return backpack;
    }

    public Optional<UUID> ownerId()
    {
        return Optional.ofNullable(ownerId);
    }

    public void setOwner(Player player)
    {
        this.ownerId = player.getUUID();
    }

    public Optional<Player> owner()
    {
        if (ownerId == null)
        {
            return Optional.empty();
        }
        return Optional.ofNullable(level().getPlayerByUUID(ownerId));
    }

    /** Counts an item across the backpack and both hands. */
    public int countItem(Item item)
    {
        int total = backpack.countItem(item);
        for (InteractionHand hand : InteractionHand.values())
        {
            ItemStack held = getItemInHand(hand);
            if (held.is(item))
            {
                total += held.getCount();
            }
        }
        return total;
    }

    /** Completely empty backpack slots. */
    public int freeSlots()
    {
        int free = 0;
        for (int i = 0; i < backpack.getContainerSize(); i++)
        {
            if (backpack.getItem(i).isEmpty())
            {
                free++;
            }
        }
        return free;
    }

    @Override
    public boolean wantsToPickUp(ItemStack stack)
    {
        return backpack.canAddItem(stack);
    }

    /** Puts picked-up loot into the backpack instead of replacing equipment like vanilla mobs. */
    @Override
    protected void pickUpItem(ItemEntity itemEntity)
    {
        ItemStack stack = itemEntity.getItem();
        int before = stack.getCount();
        ItemStack remainder = backpack.addItem(stack.copy());
        int taken = before - remainder.getCount();
        if (taken <= 0)
        {
            return;
        }
        onItemPickup(itemEntity);
        take(itemEntity, taken);
        if (remainder.isEmpty())
        {
            itemEntity.discard();
        }
        else
        {
            itemEntity.setItem(remainder);
        }
    }

    @Override
    public boolean removeWhenFarAway(double distance)
    {
        return false;
    }

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit)
    {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        for (int i = 0; i < backpack.getContainerSize(); i++)
        {
            ItemStack stack = backpack.removeItemNoUpdate(i);
            if (!stack.isEmpty())
            {
                spawnAtLocation(stack);
            }
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag)
    {
        super.addAdditionalSaveData(tag);
        tag.put(TAG_INVENTORY, backpack.createTag());
        if (ownerId != null)
        {
            tag.putUUID(TAG_OWNER, ownerId);
        }
        tag.putString(TAG_SKIN, skin());
        tag.putBoolean(TAG_SLIM, slim());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag)
    {
        super.readAdditionalSaveData(tag);
        backpack.fromTag(tag.getList(TAG_INVENTORY, 10));
        ownerId = tag.hasUUID(TAG_OWNER) ? tag.getUUID(TAG_OWNER) : null;
        if (tag.contains(TAG_SKIN))
        {
            setAppearance(tag.getString(TAG_SKIN), tag.getBoolean(TAG_SLIM));
        }
    }

    /** Sends a chat line to the owner (if online), prefixed with the companion's name. */
    public void say(String message)
    {
        owner().ifPresent(player -> player.sendSystemMessage(
                Component.literal("<" + getName().getString() + "> " + message)));
    }

    public ServerLevel serverLevel()
    {
        return (ServerLevel) level();
    }

    public ItemStack mainHand()
    {
        return getItemBySlot(EquipmentSlot.MAINHAND);
    }
}
