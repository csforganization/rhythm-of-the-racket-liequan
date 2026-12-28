package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.card.client.CardScreen;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.WagerItems;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiSettingsScreen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Feedback scoped to the open settings panel. */
public final class WagerNotice {
    private Component message;
    private long until;
    private static int nextRequest;
    private final ItemStack[] candidates = new ItemStack[9];
    private int request, revision = -1, matches, cooldown;

    static void register() {
        BallSportsServices.client().registerS2C(WagerItems.HOTBAR_MATCHES, buf -> {
            int reply = buf.readInt(), slots = buf.readUnsignedShort();
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                Screen screen = mc.gui.screen();
                WagerNotice panel = screen instanceof CardScreen ? ((CardScreen) screen).wagerNotice
                        : screen instanceof XiangqiSettingsScreen ? ((XiangqiSettingsScreen) screen).wagerNotice : null;
                if (panel != null && reply == panel.request) panel.matches = slots;
            });
        });
    }

    /** Ask once per changed offer or relevant hotbar change, never for plain items or during play. */
    public void checkSlots(Identifier channel, BlockPos pos, int version, Inventory inventory, ItemStack preview) {
        if (preview.getComponentsPatch().isEmpty()) return;
        if (cooldown > 0 && version == revision) {
            cooldown--;
            return;
        }
        boolean changed = revision != version;
        boolean hasCandidate = false;
        for (int i = 0; i < candidates.length; i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.is(preview.getItem())) stack = ItemStack.EMPTY;
            else hasCandidate = true;
            if (candidates[i] == null || !ItemStack.isSameItemSameComponents(candidates[i], stack)) {
                candidates[i] = stack.copyWithCount(1);
                changed = true;
            }
        }
        if (!changed) return;
        matches = 0;
        revision = version;
        request = ++nextRequest;
        if (!hasCandidate) return;
        cooldown = 4;
        BallSportsServices.PLATFORM.sendToServer(channel, buf -> {
            buf.writeBlockPos(pos);
            buf.writeInt(version);
            buf.writeByte(WagerItems.CHECK_HOTBAR);
            buf.writeInt(request);
        });
    }

    public boolean matches(int slot, ItemStack stack, ItemStack preview, int version) {
        if (preview.getComponentsPatch().isEmpty()) return ItemStack.isSameItemSameComponents(stack, preview);
        return version == revision && (matches & (1 << slot)) != 0
                && ItemStack.isSameItemSameComponents(candidates[slot], stack);
    }

    public void receive(Component text) {
        if (!(text.getContents() instanceof TranslatableContents)) return;
        String key = ((TranslatableContents) text.getContents()).getKey();
        if (key.equals("message.ballsports.wager.shortfall") || key.equals("message.ballsports.wager.changed")
                || key.equals("message.ballsports.wager.overflow") || key.equals("card.ballsports.unsafe")
                || key.equals("card.ballsports.deposit_failed") || key.equals("xiangqi.ballsports.deposit_failed")
                || key.startsWith("message.ballsports.mahjong.wager_err_")
                || key.equals("message.ballsports.mahjong.loan_err_forbidden_item")) {
            message = text.copy().withStyle(ChatFormatting.YELLOW);
            until = System.nanoTime() + 4_000_000_000L;
        }
    }

    public void clear() {
        message = null;
    }

    public void render(GuiGraphicsExtractor graphics, Font font, int x, int y) {
        if (message == null) return;
        if (System.nanoTime() >= until) clear();
        else tooltip(graphics, font, message, x, y);
    }

    public static void tooltip(GuiGraphicsExtractor graphics, Font font, Component text, int x, int y) {
        int room = Math.max(x, graphics.guiWidth() - x) - 24;
        graphics.setTooltipForNextFrame(font, font.split(text, Math.min(230, room)), x, y);
    }
}
