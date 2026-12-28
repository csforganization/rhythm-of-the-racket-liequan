package io.github.hiroaaaa.ballsports.core.util;

import java.util.Map;
import java.util.UUID;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Real stakes come from the hotbar, main inventory and offhand in every game mode. */
public final class WagerItems {
    public static final String DROP_TAG = "ballsports.wager_return";
    public static final int CHECK_HOTBAR = 109;
    public static final Identifier HOTBAR_MATCHES = BallSportsMod.id("wager_matches");

    private WagerItems() {}

    /** A stake must survive a server save without losing any of its components. */
    public static boolean canSelect(ItemStack item, HolderLookup.Provider lookup) {
        if (item.isEmpty() || item.getMaxStackSize() < 1 || !BallSportsServerConfig.isItemEnabled(item)) return false;
        if (item.getComponentsPatch().isEmpty()) return true;
        ItemStack one = item.copyWithCount(1);
        try {
            net.minecraft.resources.RegistryOps<net.minecraft.nbt.Tag> ops = lookup.createSerializationContext(NbtOps.INSTANCE);
            return ItemStack.validateStrict(one).flatMap(valid -> ItemStack.CODEC.encodeStart(ops, valid))
                    .flatMap(tag -> ItemStack.CODEC.parse(ops, tag))
                    .result().filter(copy -> ItemStack.isSameItemSameComponents(one, copy)).isPresent();
        } catch (RuntimeException invalidComponent) {
            // A third-party component without a working save codec cannot be held in escrow.
            return false;
        }
    }

    /** Keep container contents, book pages and other private components out of public block updates. */
    public static ItemStack preview(ItemStack item) {
        if (item.getComponentsPatch().isEmpty()) return item;
        ItemStack icon = new ItemStack(item.getItem());
        Component name = icon.getHoverName();
        if (item.has(DataComponents.CUSTOM_NAME)) {
            String custom = ParticipantNames.bounded(item.getHoverName().getString()).replace('\n',' ').replace('\r',' ');
            name = name.copy().append(" · ").append(custom);
        }
        if (item.isDamageableItem()) {
            name = name.copy().append(" " + (item.getMaxDamage() - item.getDamageValue()) + "/" + item.getMaxDamage());
        }
        icon.set(DataComponents.CUSTOM_NAME, Component.translatable("message.ballsports.wager.exact", name));
        return icon;
    }

    public static int count(Player player, ItemStack stake) {
        return count(player.getInventory(), stake);
    }

    public static int hotbarMask(Player player) {
        int slots = 0;
        for (int i = 0; i < 9; i++) if (!player.getInventory().getItem(i).isEmpty()) slots |= 1 << i;
        return slots;
    }

    static int matchingSlots(Inventory inventory, ItemStack stake) {
        int slots = 0;
        for (int i = 0; i < 9; i++) if (matchingCount(inventory.getItem(i), stake) > 0) slots |= 1 << i;
        return slots;
    }

    /** The public icon omits private components. Only the viewer gets their own matching slots. */
    public static void sendMatches(ServerPlayer player, ItemStack stake, int request) {
        if (stake.getComponentsPatch().isEmpty()) return;
        int slots = matchingSlots(player.getInventory(), stake);
        BallSportsServices.PLATFORM.sendToPlayer(player, HOTBAR_MATCHES, buf -> {
            buf.writeInt(request);
            buf.writeShort(slots);
        });
    }

    static int count(Inventory inventory, ItemStack stake) {
        int count = matchingCount(inventory.getItem(Inventory.SLOT_OFFHAND), stake);
        for (ItemStack stack : inventory.getNonEquipmentItems()) {
            count += matchingCount(stack, stake);
        }
        return count;
    }

    private static int matchingCount(ItemStack stack, ItemStack stake) {
        return ItemStack.isSameItemSameComponents(stake, stack) ? stack.getCount() : 0;
    }

    /** Called on the server thread immediately after checking funds and reserving escrow. */
    public static void take(ServerPlayer player, ItemStack stake, int amount) {
        take(player.getInventory(), stake, amount);
    }

    static void take(Inventory inventory, ItemStack stake, int amount) {
        for (ItemStack stack : inventory.getNonEquipmentItems()) {
            int take = Math.min(amount, matchingCount(stack, stake));
            if (take == 0) continue;
            stack.shrink(take);
            amount -= take;
            if (amount == 0) break;
        }
        if (amount > 0) {
            ItemStack offhand = inventory.getItem(Inventory.SLOT_OFFHAND);
            if (matchingCount(offhand, stake) < amount) throw new IllegalStateException("Wager inventory changed");
            offhand.shrink(amount);
        }
        inventory.setChanged();
    }

    public static void shortfall(ServerPlayer player, ItemStack stake, int required, int available) {
        player.sendSystemMessage(Component.translatable("message.ballsports.wager.shortfall",
                preview(stake).getHoverName(), required, required - available).withStyle(ChatFormatting.YELLOW));
    }

    /** Inventory.add discards any remainder for creative players. Only pass it what fits. */
    public static boolean insert(Inventory inventory, ItemStack stack) {
        if (!inventory.player.hasInfiniteMaterials()) return inventory.add(stack);
        while (!stack.isEmpty()) {
            int slot = inventory.getSlotWithRemainingSpace(stack);
            if (slot < 0) slot = inventory.getFreeSlot();
            if (slot < 0) return false;
            int room = inventory.getMaxStackSize(stack) - inventory.getItem(slot).getCount();
            if (room <= 0) return false;
            inventory.add(slot, stack.split(room));
        }
        return true;
    }

    public static void dropOverflow(ServerPlayer player, ItemStack stack) {
        ItemEntity drop = player.drop(stack, false);
        if (drop != null) {
            drop.setTarget(player.getUUID());
            drop.addTag(DROP_TAG);
            drop.setUnlimitedLifetime();
            drop.setInvulnerable(true);
        }
    }

    public static boolean canReceive(ServerPlayer player) {
        return player != null && player.isAlive() && !player.isRemoved() && !player.hasDisconnected();
    }

    public static void deliver(Level level, BlockPos pos, ItemStack stake, Map<UUID, Integer> claims) {
        if (level == null || level.getServer() == null) return;
        for (Map.Entry<UUID, Integer> claim : claims.entrySet()) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(claim.getKey());
            boolean online = canReceive(player);
            boolean overflow = false;
            for (int left = claim.getValue(); left > 0; left -= stake.getMaxStackSize()) {
                ItemStack stack = stake.copyWithCount(Math.min(left, stake.getMaxStackSize()));
                if (online) insert(player.getInventory(), stack);
                if (stack.isEmpty()) continue;
                ItemEntity drop = new ItemEntity(level, pos.getX() + .5, pos.getY() + 1.25, pos.getZ() + .5, stack);
                drop.setTarget(claim.getKey());
                drop.addTag(DROP_TAG);
                drop.setUnlimitedLifetime();
                drop.setInvulnerable(true);
                level.addFreshEntity(drop);
                overflow = true;
            }
            if (online && overflow) player.sendSystemMessage(
                    Component.translatable("message.ballsports.wager.overflow").withStyle(ChatFormatting.YELLOW));
        }
    }
}
