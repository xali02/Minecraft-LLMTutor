package com.mctutor.client.quest;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/** Toasts in the advancement style: a finished quest, or the tutorial build in progress. */
public final class QuestToast implements Toast
{
    private static final long SHOW_MILLIS = 5000;

    private final Object token;
    private Component header;
    private Component line;
    private ItemStack icon;
    private boolean sticky;
    private long changedAt = -1;
    private boolean done;

    private QuestToast(Object token, Component header, Component line, ItemStack icon, boolean sticky)
    {
        this.token = token;
        this.header = header;
        this.line = line;
        this.icon = icon;
        this.sticky = sticky;
    }

    /** "Quest complete" with the quest's title and icon. */
    public static QuestToast completed(String title, String iconId)
    {
        return new QuestToast(new Object(), Component.literal("Quest complete!"), Component.literal(title), stack(iconId), false);
    }

    /** A progress toast that stays until {@link #finish} and can change its text meanwhile. */
    public static QuestToast progress(Object token, String text)
    {
        return new QuestToast(token, Component.literal("MCTutor"), Component.literal(text), stack("minecraft:writable_book"), true);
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
    public Visibility render(GuiGraphics graphics, ToastComponent toasts, long time)
    {
        if (changedAt < 0)
        {
            changedAt = time;
        }
        graphics.blit(TEXTURE, 0, 0, 0, 0, width(), height());
        var font = toasts.getMinecraft().font;
        graphics.drawString(font, header, 30, 7, 0xFFFFFF00, false);
        var lines = font.split(line, width() - 36);
        graphics.drawString(font, lines.isEmpty() ? Component.empty().getVisualOrderText() : lines.get(0), 30, 18, 0xFFFFFFFF, false);
        graphics.renderFakeItem(icon, 8, 8);
        if (sticky)
        {
            return Visibility.SHOW;
        }
        return time - changedAt >= SHOW_MILLIS * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
    }

    boolean finished()
    {
        return done;
    }
}
