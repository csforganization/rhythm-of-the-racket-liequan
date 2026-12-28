package io.github.hiroaaaa.ballsports.mahjong.world;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;

/**
 * 麻将下注暂存容器（5 个下注物品槽 + 玩家背包/快捷栏）：
 * - 玩家将待下注物品放入 0..4 槽位后点击「确认下注/跟注」才正式扣入牌桌托管奖池；
 * - 未确认即关闭界面（ESC/超时/断线/拆桌）时，暂存槽内物品安全退回玩家背包。
 */
public class MahjongWageringScreenHandler extends AbstractContainerMenu {

    public static final int WAGER_SLOT_COUNT = 5;
    public static final int PANEL_WIDTH = 266;
    public static final int PANEL_HEIGHT = 238;
    private static final int PLAYER_INV_START = WAGER_SLOT_COUNT;
    private static final int PLAYER_HOTBAR_START = PLAYER_INV_START + 27;
    private static final int TOTAL_SLOTS = PLAYER_HOTBAR_START + 9;

    public static MenuType<MahjongWageringScreenHandler> TYPE;

    public static void register() {
        Registrar.screenHandlerType(
            "mahjong_wagering",
            () -> BallSportsServices.PLATFORM.createExtendedScreenHandlerType(
                (syncId, inv, buf) -> new MahjongWageringScreenHandler(syncId, inv, buf.readBlockPos())
            ),
            v -> TYPE = v
        );
    }

    private final BlockPos tablePos;
    private final SimpleContainer wagerInput = new SimpleContainer(WAGER_SLOT_COUNT);

    public MahjongWageringScreenHandler(int syncId, Inventory playerInv, BlockPos tablePos) {
        super(TYPE, syncId);
        this.tablePos = tablePos != null ? tablePos : BlockPos.ZERO;

        int wagerStartX = PANEL_WIDTH / 2 - WAGER_SLOT_COUNT * 9 + 1;
        int wagerY = 65;
        for (int i = 0; i < WAGER_SLOT_COUNT; i++) {
            this.addSlot(new Slot(this.wagerInput, i, wagerStartX + i * 18, wagerY));
        }

        int invX = PANEL_WIDTH / 2 - 80;
        int invY = PANEL_HEIGHT - 79;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInv, col + row * 9 + 9, invX + col * 18, invY + row * 18));
            }
        }
        int hotbarY = invY + 58;
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInv, col, invX + col * 18, hotbarY));
        }
    }

    public BlockPos getTablePos() {
        return tablePos;
    }

    public List<ItemStack> peekNonEmptyStacks() {
        List<ItemStack> out = new ArrayList<ItemStack>();
        for (int i = 0; i < WAGER_SLOT_COUNT; i++) {
            ItemStack st = this.wagerInput.getItem(i);
            if (!st.isEmpty()) {
                out.add(st.copy());
            }
        }
        return out;
    }

    public List<ItemStack> extractAllNonEmptyStacks() {
        List<ItemStack> out = new ArrayList<ItemStack>();
        for (int i = 0; i < WAGER_SLOT_COUNT; i++) {
            ItemStack st = this.wagerInput.getItem(i);
            if (!st.isEmpty()) {
                out.add(st.copy());
                this.wagerInput.setItem(i, ItemStack.EMPTY);
            }
        }
        this.wagerInput.setChanged();
        this.broadcastChanges();
        return out;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        ItemStack copied = ItemStack.EMPTY;
        Slot slot = this.slots.get(slotIndex);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack slotStack = slot.getItem();
        copied = slotStack.copy();

        if (slotIndex < PLAYER_INV_START) {
            if (!this.moveItemStackTo(slotStack, PLAYER_INV_START, TOTAL_SLOTS, true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!this.moveItemStackTo(slotStack, 0, WAGER_SLOT_COUNT, false)) {
                if (slotIndex < PLAYER_HOTBAR_START) {
                    if (!this.moveItemStackTo(slotStack, PLAYER_HOTBAR_START, TOTAL_SLOTS, false)) {
                        return ItemStack.EMPTY;
                    }
                } else if (!this.moveItemStackTo(slotStack, PLAYER_INV_START, PLAYER_HOTBAR_START, false)) {
                    return ItemStack.EMPTY;
                }
            }
        }

        if (slotStack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        if (slotStack.getCount() == copied.getCount()) {
            return ItemStack.EMPTY;
        }
        slot.onTake(player, slotStack);
        return copied;
    }

    @Override
    public boolean stillValid(Player player) {
        if (player == null || player.level() == null) {
            return false;
        }
        if (!player.level().hasChunkAt(this.tablePos) || !player.level().getBlockState(this.tablePos).is(ModBlocks.MAHJONG_TABLE)) {
            return false;
        }
        BlockEntity be = player.level().getBlockEntity(this.tablePos);
        if (!(be instanceof MahjongTableBlockEntity)) {
            return false;
        }
        return player.distanceToSqr(
            this.tablePos.getX() + 0.5D,
            this.tablePos.getY() + 0.5D,
            this.tablePos.getZ() + 0.5D
        ) <= 144.0D;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (player != null && !player.level().isClientSide()) {
            List<ItemStack> returned = new ArrayList<ItemStack>();
            for (int i = 0; i < WAGER_SLOT_COUNT; i++) {
                ItemStack st = this.wagerInput.getItem(i);
                if (!st.isEmpty()) {
                    returned.add(st.copy());
                    this.wagerInput.setItem(i, ItemStack.EMPTY);
                }
            }
            if (!returned.isEmpty()) {
                this.wagerInput.setChanged();
                if (player instanceof ServerPlayer) {
                    MahjongTableBlockEntity.giveOrDropItems(
                        player.level(), (ServerPlayer) player, returned, this.tablePos);
                } else {
                    for (int i = 0; i < returned.size(); i++) {
                        player.drop(returned.get(i), false);
                    }
                }
            }
        }
    }
}
