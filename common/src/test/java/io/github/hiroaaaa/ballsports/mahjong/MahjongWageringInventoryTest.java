package io.github.hiroaaaa.ballsports.mahjong;

import io.github.hiroaaaa.ballsports.core.TestRegistries;
import io.github.hiroaaaa.ballsports.mahjong.core.wagering.WageringItemEntry;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongLoanState;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongWageringScreenHandler;
import java.util.Collections;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MahjongWageringInventoryTest {
    @BeforeAll
    static void prepare() {
        TestRegistries.prepare();
    }

    @Test
    void allSlotFramesFitSmallestGuiAndDoNotOverlap() {
        Inventory inventory = new Inventory(null, new EntityEquipment());
        MahjongWageringScreenHandler menu = new MahjongWageringScreenHandler(1, inventory, BlockPos.ZERO);
        int width = MahjongWageringScreenHandler.PANEL_WIDTH;
        int height = MahjongWageringScreenHandler.PANEL_HEIGHT;
        assertTrue(width <= 320 && height <= 240);
        assertEquals(41, menu.slots.size());
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            assertTrue(slot.x >= 1 && slot.x + 17 <= width);
            assertTrue(slot.y >= 1 && slot.y + 17 <= height);
            if (i < MahjongWageringScreenHandler.WAGER_SLOT_COUNT) {
                assertTrue(slot.y >= 64 && slot.y + 17 <= 84);
            } else {
                assertTrue(slot.y >= 158);
                assertEquals((i - 5 + 9) % 36, slot.getContainerSlot());
            }
            for (int j = 0; j < i; j++) {
                Slot prev = menu.slots.get(j);
                assertTrue(Math.abs(slot.x - prev.x) >= 18 || Math.abs(slot.y - prev.y) >= 18);
            }
        }
    }

    @Test
    void partialPendingRefundSurvivesSaveAndIsSeparateFromOtherPlayersAndLoans() {
        MahjongLoanState state = new MahjongLoanState();
        UUID owner = new UUID(1, 1);
        UUID peer = new UUID(2, 2);
        String id = "minecraft:emerald";
        state.addPendingDelivery(owner, id, 50000);
        state.addPendingDelivery(owner, id, 7);
        state.addPendingDelivery(peer, id, 3);
        state.addDebt(peer, id, 2);
        state.consumePendingDelivery(owner, id, 0);
        state.consumePendingDelivery(owner, id, 63);
        Tag saved = MahjongLoanState.TYPE.codec().encodeStart(NbtOps.INSTANCE, state).getOrThrow();
        MahjongLoanState loaded = MahjongLoanState.TYPE.codec().parse(NbtOps.INSTANCE, saved).getOrThrow();
        assertEquals(Collections.singletonList(new WageringItemEntry(id, 49944)), loaded.getPendingDeliveries(owner));
        loaded.consumePendingDelivery(owner, id, 49944);
        assertTrue(loaded.getPendingDeliveries(owner).isEmpty());
        assertEquals(Collections.singletonList(new WageringItemEntry(id, 3)), loaded.getPendingDeliveries(peer));
        assertEquals(2, loaded.getDebt(peer, id));
        loaded.consumePendingDelivery(peer, id, 3);
        assertFalse(loaded.hasAnyPendingDeliveries());
    }
}
