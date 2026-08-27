package com.mctutor.client.knowledge;

import com.mojang.logging.LogUtils;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.advancements.FrameType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/**
 * Dumps the client advancement <em>tree</em> (definitions), not completion progress.
 * Recipe-book unlocks under {@code recipes/} are omitted — they are not progression.
 *
 * <p>1.20.1 has {@code AdvancementList} + {@code Advancement}, not the later
 * {@code AdvancementTree} / {@code AdvancementNode} types.
 */
public final class AdvancementTreeExporter
{
    private static final Logger LOGGER = LogUtils.getLogger();

    private AdvancementTreeExporter()
    {
    }

    /**
     * @return advancement nodes sorted by id; empty when not connected
     */
    public static List<AdvancementNode> export()
    {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener connection = mc.getConnection();
        if (connection == null)
        {
            return List.of();
        }

        Collection<Advancement> all = connection.getAdvancements().getAdvancements().getAllAdvancements();
        List<AdvancementNode> records = new ArrayList<>();
        for (Advancement advancement : all)
        {
            ResourceLocation id = advancement.getId();
            if (id == null || isRecipeUnlock(id))
            {
                continue;
            }
            try
            {
                records.add(toNode(advancement));
            }
            catch (RuntimeException error)
            {
                LOGGER.debug("Skipping advancement {}: {}", id, error.toString());
            }
        }

        records.sort(Comparator.comparing(AdvancementNode::id));
        return List.copyOf(records);
    }

    private static AdvancementNode toNode(Advancement advancement)
    {
        Advancement parent = advancement.getParent();
        String parentId = parent == null ? null : parent.getId().toString();

        List<String> children = new ArrayList<>();
        for (Advancement child : advancement.getChildren())
        {
            ResourceLocation childId = child.getId();
            if (childId == null || isRecipeUnlock(childId))
            {
                continue;
            }
            children.add(childId.toString());
        }
        children.sort(Comparator.naturalOrder());

        DisplayInfo display = advancement.getDisplay();
        String title = null;
        String description = null;
        String frame = null;
        if (display != null)
        {
            title = display.getTitle().getString();
            description = display.getDescription().getString();
            FrameType frameType = display.getFrame();
            if (frameType != null)
            {
                frame = frameType.getName();
            }
        }

        return new AdvancementNode(
                advancement.getId().toString(),
                parentId,
                children,
                title,
                description,
                frame);
    }

    /** Same datapack convention as {@code AdvancementCollector}: recipe-book noise. */
    private static boolean isRecipeUnlock(ResourceLocation id)
    {
        return id.getPath().startsWith("recipes/");
    }
}
