package io.github.hiroaaaa.ballsports.compat.maid;

import cn.sh1rocu.touhoulittlemaid.util.transfer.ItemUtil;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.init.InitSounds;
import com.github.tartaricacid.touhoulittlemaid.inventory.container.AbstractMaidContainer;
import com.github.tartaricacid.touhoulittlemaid.util.ItemsUtil;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.nio.ByteBuffer;
import java.util.function.Predicate;

final class LiequanMaidBridge implements MaidLoaderBridge {
    @Override public SoundEvent idleSound() { return InitSounds.MAID_IDLE; }

    @Override public boolean hasPingPongBallInInv(EntityMaid maid) { return hasItemInInv(maid, ModItems.PINGPONG_BALL); }
    @Override public boolean hasShuttlecockInInv(EntityMaid maid) { return hasItemInInv(maid, ModItems.SHUTTLECOCK); }
    @Override public boolean consumePingPongBallInInv(EntityMaid maid) { return !consumePingPongBallStackInInv(maid).isEmpty(); }
    @Override public boolean consumeShuttlecockInInv(EntityMaid maid) { return !consumeShuttlecockStackInInv(maid).isEmpty(); }

    @Override public ItemStack consumePingPongBallStackInInv(EntityMaid maid) {
        return find(maid, stack -> stack.is(ModItems.PINGPONG_BALL), true);
    }

    @Override public ItemStack consumeShuttlecockStackInInv(EntityMaid maid) {
        return find(maid, stack -> stack.is(ModItems.SHUTTLECOCK), true);
    }

    @Override public boolean hasItemInInv(EntityMaid maid, Item item) {
        return maid != null && item != null && !find(maid, stack -> stack.is(item), false).isEmpty();
    }

    @Override public ItemStack findVolleyBall(EntityMaid maid, Predicate<ItemStack> filter, boolean take) {
        return find(maid, stack -> stack.is(ModItems.VOLLEYBALL) && filter.test(stack), take);
    }

    private ItemStack find(EntityMaid maid, Predicate<ItemStack> filter, boolean take) {
        var inventory = maid.getAvailableInv(false);
        int slot = ItemsUtil.findStackSlot(inventory, filter, 1);
        if (slot < 0) return ItemStack.EMPTY;
        return take ? ItemsUtil.extractItem(inventory, slot, 1, false, null) : ItemUtil.getStack(inventory, slot);
    }

    @Override public boolean storeVolleyBall(EntityMaid maid, ItemStack stack) {
        try (Transaction tx = Transaction.openOuter()) {
            if (!ItemsUtil.insertItemStacked(maid.getAvailableBackpackInv(), stack, false, tx).isEmpty()) return false;
            tx.commit();
            return true;
        }
    }

    // Hands are counted and reclaimed separately by MaidPingPongCompat.
    @Override public int countMatchingInInv(EntityMaid maid, Predicate<ItemStack> matches) {
        var bag = maid.getAvailableBackpackInv();
        int count = 0;
        for (int i = 0; i < bag.getSlotCount(); i++) {
            ItemStack stack = ItemUtil.getStack(bag, i);
            if (matches.test(stack)) count += stack.getCount();
        }
        return count;
    }

    @Override public int reclaimMatchingInInv(EntityMaid maid, Predicate<ItemStack> matches, int keep) {
        var bag = maid.getAvailableBackpackInv();
        int removed = 0;
        for (int i = 0; i < bag.getSlotCount(); i++) {
            ItemStack stack = ItemUtil.getStack(bag, i);
            if (stack.isEmpty() || !matches.test(stack)) continue;
            int retained = Math.min(stack.getCount(), Math.max(0, keep));
            keep -= retained;
            int excess = stack.getCount() - retained;
            if (excess > 0) removed += ItemsUtil.extractItem(bag, i, excess, false, null).getCount();
        }
        return removed;
    }

    @Override public MenuProvider createTaskConfigProvider(EntityMaid maid) {
        return new ExtendedMenuProvider<byte[]>() {
            @Override public byte[] getScreenOpeningData(ServerPlayer viewer) {
                return ByteBuffer.allocate(Integer.BYTES).putInt(maid.getId()).array();
            }
            @Override public Component getDisplayName() {
                return Component.translatable("gui.ballsports.maid.difficulty.title");
            }
            @Override public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
                return AbstractMaidContainer.canInteract(player, maid)
                        ? new MaidPingPongConfigContainer(id, inventory, maid.getId()) : null;
            }
            @Override public boolean shouldCloseCurrentScreen() { return false; }
        };
    }
}
