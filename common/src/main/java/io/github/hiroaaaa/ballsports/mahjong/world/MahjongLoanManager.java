package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.core.util.WagerItems;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 麻将下注贷款服务端协调器：
 * - 校验禁贷高危物品（容器/潜影盒/收纳袋/不可堆叠装备/含附魔或自定义组件 NBT 物品）；
 * - 每 5 ticks 以 O(1) 守卫检查在线欠款玩家的主背包与副手，自动扣还并发送双语提示；
 * - 分批投递超大规模赢牌溢出物品，防止瞬间生成海量掉落物实体卡顿服务器。
 */
public final class MahjongLoanManager {

    public static final String[] PRESET_LOAN_ITEM_IDS = new String[]{
        "minecraft:iron_ingot",
        "minecraft:gold_ingot",
        "minecraft:emerald",
        "minecraft:diamond"
    };

    private static final int RECLAIM_INTERVAL_TICKS = 5;
    private static final int PENDING_DELIVERY_INTERVAL_TICKS = 10;
    private static final int MAX_PENDING_STACKS_PER_BATCH = 16;

    private MahjongLoanManager() {
    }

    public static boolean isStackEligibleForLoanTemplate(ItemStack stack) {
        if (stack == null || stack.isEmpty() || stack.getMaxStackSize() <= 1) {
            return false;
        }
        Item item = stack.getItem();
        if (item == Items.AIR || item instanceof BundleItem) {
            return false;
        }
        if (item instanceof BlockItem) {
            Block block = ((BlockItem) item).getBlock();
            if (block instanceof ShulkerBoxBlock || block instanceof BaseEntityBlock) {
                return false;
            }
        }
        if (stack.isEnchanted()) {
            return false;
        }
        return stack.getComponentsPatch().isEmpty();
    }

    public static boolean isItemIdEligibleForLoan(String itemId) {
        if (itemId == null || itemId.isEmpty() || itemId.length() > 128 || !BallSportsServerConfig.isItemEnabled(itemId)) {
            return false;
        }
        Identifier id = Identifier.tryParse(itemId);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            return false;
        }
        Item item = BuiltInRegistries.ITEM.getValue(id);
        if (item == Items.AIR) {
            return false;
        }
        return isStackEligibleForLoanTemplate(new ItemStack(item));
    }

    public static String resolveItemDisplayName(String itemId) {
        return itemName(itemId).getString();
    }

    // Keep the translatable component until the receiving player renders the message.
    static Component itemName(String itemId) {
        Identifier id = itemId == null ? null : Identifier.tryParse(itemId);
        if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
            return BuiltInRegistries.ITEM.getValue(id).getDefaultInstance().getHoverName();
        }
        return Component.literal(itemId == null ? "" : itemId);
    }

    public static void tickServer(MinecraftServer server) {
        if (server == null) {
            return;
        }
        int tick = server.getTickCount();
        boolean checkReclaim = (tick % RECLAIM_INTERVAL_TICKS) == 0;
        boolean checkDeliver = (tick % PENDING_DELIVERY_INTERVAL_TICKS) == 0;
        if (!checkReclaim && !checkDeliver) {
            return;
        }

        MahjongLoanState state = MahjongLoanState.get(server);
        if (checkReclaim && state.hasAnyDebts()) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                reclaimFromPlayerInventory(state, player);
            }
        }
        if (checkDeliver && state.hasAnyPendingDeliveries()) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                deliverPendingBatch(state, player);
            }
        }
    }

    private static void reclaimFromPlayerInventory(MahjongLoanState state, ServerPlayer player) {
        if (!WagerItems.canReceive(player)) {
            return;
        }
        UUID uuid = player.getUUID();
        if (!state.hasAnyDebt(uuid)) {
            return;
        }

        Map<String, Integer> reclaimedTotals = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < player.getInventory().getNonEquipmentItems().size(); i++) {
            reclaimSlot(state, uuid, player.getInventory().getNonEquipmentItems().get(i), reclaimedTotals);
        }
        reclaimSlot(state, uuid, player.getOffhandItem(), reclaimedTotals);
        if (reclaimedTotals.isEmpty()) {
            return;
        }

        player.getInventory().setChanged();
        if (player.inventoryMenu != null) {
            player.inventoryMenu.broadcastChanges();
        }
        if (player.containerMenu != null && player.containerMenu != player.inventoryMenu) {
            player.containerMenu.broadcastChanges();
        }

        for (Map.Entry<String, Integer> e : reclaimedTotals.entrySet()) {
            String itemId = e.getKey();
            int taken = e.getValue().intValue();
            int remaining = state.getDebt(uuid, itemId);
            Component itemName = itemName(itemId);
            if (remaining <= 0) {
                player.sendSystemMessage(Component.translatable(
                    "message.ballsports.mahjong.loan_reclaimed_paid", itemName, taken
                ).withStyle(ChatFormatting.GREEN));
            } else {
                player.sendSystemMessage(Component.translatable(
                    "message.ballsports.mahjong.loan_reclaimed_partial", itemName, taken, remaining
                ).withStyle(ChatFormatting.YELLOW));
            }
        }
    }

    private static void reclaimSlot(MahjongLoanState state,
                                    UUID playerId,
                                    ItemStack stack,
                                    Map<String, Integer> reclaimedTotals) {
        if (!isStackEligibleForLoanTemplate(stack)) {
            return;
        }
        String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        if (state.getDebt(playerId, itemId) <= 0) {
            return;
        }
        int taken = state.reclaimDebt(playerId, itemId, stack.getCount());
        if (taken > 0) {
            stack.shrink(taken);
            Integer prev = reclaimedTotals.get(itemId);
            reclaimedTotals.put(itemId, Integer.valueOf((prev == null ? 0 : prev.intValue()) + taken));
        }
    }

    private static void deliverPendingBatch(MahjongLoanState state, ServerPlayer player) {
        if (!WagerItems.canReceive(player)) {
            return;
        }
        UUID uuid = player.getUUID();
        List<WageringItemEntry> pending = state.getPendingDeliveries(uuid);
        if (pending.isEmpty()) {
            return;
        }

        int stacksLeft = MAX_PENDING_STACKS_PER_BATCH;
        boolean deliveredAny = false;
        for (int i = 0; i < pending.size() && stacksLeft > 0; i++) {
            WageringItemEntry entry = pending.get(i);
            Identifier id = Identifier.tryParse(entry.getItemId());
            if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
                state.consumePendingDelivery(uuid, entry.getItemId(), entry.getCount());
                continue;
            }
            Item item = BuiltInRegistries.ITEM.getValue(id);
            if (item == Items.AIR) {
                state.consumePendingDelivery(uuid, entry.getItemId(), entry.getCount());
                continue;
            }
            int maxStack = Math.max(1, item.getDefaultMaxStackSize());
            int remainingForItem = entry.getCount();
            int consumed = 0;
            while (remainingForItem > 0 && stacksLeft > 0) {
                int take = Math.min(remainingForItem, maxStack);
                ItemStack chunk = new ItemStack(item, take);
                WagerItems.insert(player.getInventory(), chunk);
                // Keep undelivered batches in the ledger while the inventory is full.
                int inserted = take - chunk.getCount();
                consumed += inserted;
                remainingForItem -= inserted;
                stacksLeft--;
                if (!chunk.isEmpty()) break;
            }
            if (consumed > 0) {
                deliveredAny = true;
                state.consumePendingDelivery(uuid, entry.getItemId(), consumed);
            }
        }
        if (deliveredAny) {
            player.getInventory().setChanged();
            if (player.inventoryMenu != null) {
                player.inventoryMenu.broadcastChanges();
            }
        }
    }
}
