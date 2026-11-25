package com.mctutor.quest;

import com.mctutor.client.knowledge.RecipeExporter;
import com.mctutor.client.knowledge.TagExporter;
import com.mctutor.knowledge.guide.ModGuides;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraftforge.common.Tags;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * Reads {@link PackInputs} from the running game. Works on either side: the client passes its
 * synced level, dimension list and advancement tree; GameTests pass the server's. Must run on
 * the thread that owns the level, since it reads the recipe manager and registries.
 */
public final class LivePackInputs
{
    /** A monster this tough counts as a boss even without the {@code forge:bosses} tag. */
    static final double BOSS_HEALTH = 150;

    private LivePackInputs()
    {
    }

    public static PackInputs collect(Level level, Collection<ResourceKey<Level>> dimensions,
                                     Collection<Advancement> advancements)
    {
        List<String> dims = dimensions.stream().map(k -> k.location().toString()).sorted().toList();
        return new PackInputs(mods(), items(), RecipeExporter.export(level), TagExporter.export(),
                advancements(advancements), dims, bosses(), skipped());
    }

    public static List<PackInputs.ModInfo> mods()
    {
        List<PackInputs.ModInfo> out = new ArrayList<>();
        for (IModInfo mod : ModList.get().getMods())
        {
            List<String> deps = mod.getDependencies().stream().filter(IModInfo.ModVersion::isMandatory)
                    .map(IModInfo.ModVersion::getModId).filter(id -> !id.equals(mod.getModId())).distinct().toList();
            out.add(new PackInputs.ModInfo(mod.getModId(), mod.getDisplayName(), mod.getVersion().toString(), deps));
        }
        out.sort(Comparator.comparing(PackInputs.ModInfo::id));
        return out;
    }

    /** The bundled and user mod guides, searched within one mod. */
    public static GuideHowTo.Search guides()
    {
        return new GuideHowTo.Search()
        {
            @Override
            public List<com.mctutor.knowledge.guide.GuideSection> search(String modId, String query, int limit)
            {
                return ModGuides.library().search(query, limit, mod -> mod.equals(modId));
            }

            @Override
            public List<com.mctutor.knowledge.guide.GuideSection> all(String modId)
            {
                return ModGuides.library().sections(modId);
            }
        };
    }

    /** Progression tutorials from the mod guide folders. */
    public static com.mctutor.knowledge.guide.Tutorial.Source tutorials()
    {
        return modId -> ModGuides.library().tutorial(modId);
    }

    public static Set<String> skipped()
    {
        return ModGuides.library().skipped().keySet();
    }

    static List<PackInputs.ItemInfo> items()
    {
        List<PackInputs.ItemInfo> out = new ArrayList<>();
        for (var entry : ForgeRegistries.ITEMS.getEntries())
        {
            ResourceLocation id = entry.getKey().location();
            Item item = entry.getValue();
            boolean machine = item instanceof BlockItem block && block.getBlock() instanceof EntityBlock;
            String name;
            try
            {
                name = new ItemStack(item).getHoverName().getString();
            }
            catch (RuntimeException error)
            {
                name = id.getPath();
            }
            out.add(new PackInputs.ItemInfo(id.toString(), id.getNamespace(), name, machine));
        }
        out.sort(Comparator.comparing(PackInputs.ItemInfo::id));
        return out;
    }

    static List<PackInputs.EntityInfo> bosses()
    {
        List<PackInputs.EntityInfo> out = new ArrayList<>();
        for (var entry : ForgeRegistries.ENTITY_TYPES.getEntries())
        {
            EntityType<?> type = entry.getValue();
            if (type.is(Tags.EntityTypes.BOSSES) || (type.getCategory() == MobCategory.MONSTER && health(type) >= BOSS_HEALTH))
            {
                out.add(new PackInputs.EntityInfo(entry.getKey().location().toString(), type.getDescription().getString()));
            }
        }
        out.sort(Comparator.comparing(PackInputs.EntityInfo::id));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static double health(EntityType<?> type)
    {
        try
        {
            EntityType<? extends LivingEntity> living = (EntityType<? extends LivingEntity>) type;
            return DefaultAttributes.hasSupplier(living)
                    ? DefaultAttributes.getSupplier(living).getBaseValue(Attributes.MAX_HEALTH) : 0;
        }
        catch (RuntimeException error)
        {
            return 0;
        }
    }

    public static List<PackInputs.AdvancementInfo> advancements(Collection<Advancement> all)
    {
        List<PackInputs.AdvancementInfo> out = new ArrayList<>();
        for (Advancement advancement : all)
        {
            ResourceLocation id = advancement.getId();
            if (id == null || id.getPath().startsWith("recipes/"))
            {
                continue;
            }
            DisplayInfo display = advancement.getDisplay();
            String parent = advancement.getParent() == null ? null : advancement.getParent().getId().toString();
            if (display == null || display.isHidden())
            {
                out.add(new PackInputs.AdvancementInfo(id.toString(), parent, null, null, null, null));
                continue;
            }
            ResourceLocation icon = ForgeRegistries.ITEMS.getKey(display.getIcon().getItem());
            out.add(new PackInputs.AdvancementInfo(id.toString(), parent, display.getTitle().getString(),
                    display.getDescription().getString(), icon == null ? null : icon.toString(),
                    display.getFrame().getName()));
        }
        out.sort(Comparator.comparing(PackInputs.AdvancementInfo::id));
        return out;
    }
}
