package com.mctutor.client.quest;

import com.mctutor.client.book.TextWrap;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

/**
 * Toasts in the advancement style: a finished quest with its icon and the quests it unlocked (a
 * taller toast with a third line), a finished lesson, or the tutorial build in progress.
 */
public final class QuestToast implements Toast
{
    private static final long SHOW_MILLIS = 5000;
    private static final int TALL = 44;

    private final Object token;
    private Component header;
    private Component line;
    private final Component extra;
    private final int headerColor;
    private ItemStack icon;
    private boolean sticky;
    private long changedAt = -1;
    private boolean done;

    private QuestToast(Object token, Component header, Component line, Component extra, int headerColor, ItemStack icon,
                       boolean sticky)
    {
        this.token = token;
        this.header = header;
        this.line = line;
        this.extra = extra;
        this.headerColor = headerColor;
        this.icon = icon;
        this.sticky = sticky;
    }

    /** "Quest complete!" with the quest's title and icon, and the titles of the quests it unlocked. */
    public static QuestToast completed(String title, String iconId, List<String> unlocked)
    {
        Component extra = unlocked.isEmpty() ? null : Component.literal("Unlocked: " + String.join(", ", unlocked));
        return new QuestToast(new Object(), Component.literal("Quest complete!"), Component.literal(title), extra, 0xFFFFFF00,
                stack(iconId), false);
    }

    /** "Lesson complete!" with the lesson's name, its chapter and its milestone's icon. */
    public static QuestToast lesson(String name, String chapterTitle, String iconId)
    {
        return new QuestToast(new Object(), Component.literal("Lesson complete!"), Component.literal(name),
                Component.literal(chapterTitle), 0xFFFF80FF, stack(iconId), false);
    }

    /** A progress toast that stays until {@link #finish} and can change its text meanwhile. */
    public static QuestToast progress(Object token, String text)
    {
        return new QuestToast(token, Component.literal("MCTutor"), Component.literal(text), null, 0xFFFFFF00,
                stack("minecraft:writable_book"), true);
    }

    public void update(String text)
    {
        line = Component.literal(text);
    }

    /** Shows {@code text} for a few seconds, then hides. */
    public void finish(String text)
    {
        line = Component.literal(text);
        sticky = false;
        done = true;
        changedAt = -1;
    }

    static ItemStack stack(String itemId)
    {
        ResourceLocation id = ResourceLocation.tryParse(itemId == null ? "" : itemId);
        var item = id == null ? null : ForgeRegistries.ITEMS.getValue(id);
        return item == null ? new ItemStack(net.minecraft.world.item.Items.BOOK) : new ItemStack(item);
    }

    @Override
    public Object getToken()
    {
        return token;
    }

    @Override
    public int height()
    {
        return extra == null ? 32 : TALL;
    }

    @Override
    public Visibility render(GuiGraphics graphics, ToastComponent toasts, long time)
    {
        if (changedAt < 0)
        {
            changedAt = time;
        }
        if (extra == null)
        {
            graphics.blit(TEXTURE, 0, 0, 0, 0, width(), height());
        }
        else
        {
            // The 32 pixel frame stretched: its top and bottom halves, the middle rows repeated between them.
            graphics.blit(TEXTURE, 0, 0, 0, 0, width(), 16);
            graphics.blit(TEXTURE, 0, 16, 0, 8, width(), height() - 32);
            graphics.blit(TEXTURE, 0, height() - 16, 0, 16, width(), 16);
        }
        var font = toasts.getMinecraft().font;
        graphics.drawString(font, header, 30, 7, headerColor, false);
        graphics.drawString(font, first(font.split(line, width() - 36)), 30, 18, 0xFFFFFFFF, false);
        if (extra != null)
        {
            graphics.drawString(font, TextWrap.ellipsize(extra.getString(), width() - 36, font::width), 30, 30, 0xFFA0A0A0, false);
        }
        graphics.renderFakeItem(icon, 8, extra == null ? 8 : 14);
        if (sticky)
        {
            return Visibility.SHOW;
        }
        return time - changedAt >= SHOW_MILLIS * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
    }

    private static FormattedCharSequence first(List<FormattedCharSequence> lines)
    {
        return lines.isEmpty() ? Component.empty().getVisualOrderText() : lines.get(0);
    }

    boolean finished()
    {
        return done;
    }
}
