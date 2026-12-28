package io.github.hiroaaaa.ballsports.core.util;

import io.github.hiroaaaa.ballsports.core.TestRegistries;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WagerItemsTest {
    @BeforeAll
    static void prepare() {
        TestRegistries.prepare();
        // Shared tests run without freezing the item registry or loading a server datapack.
        if (!Items.NETHER_STAR.builtInRegistryHolder().areComponentsBound()) {
            Items.NETHER_STAR.builtInRegistryHolder().bindComponents(DataComponents.COMMON_ITEM_COMPONENTS);
        }
        if (!Items.DIAMOND_PICKAXE.builtInRegistryHolder().areComponentsBound()) {
            Items.DIAMOND_PICKAXE.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
                    .addAll(DataComponents.COMMON_ITEM_COMPONENTS)
                    .set(DataComponents.MAX_STACK_SIZE, 1)
                    .set(DataComponents.MAX_DAMAGE, 1561)
                    .set(DataComponents.DAMAGE, 0).build());
        }
    }

    @Test
    void exactComponentsAndOffhandAreCountedOnce() {
        Inventory inventory = new Inventory(null, new EntityEquipment());
        ItemStack stake = new ItemStack(Items.NETHER_STAR);
        assertTrue(WagerItems.canSelect(stake, RegistryAccess.EMPTY));
        assertFalse(WagerItems.canSelect(ItemStack.EMPTY, RegistryAccess.EMPTY));
        ItemStack named = stake.copyWithCount(9);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Prize"));
        inventory.setItem(0, stake.copyWithCount(2));
        inventory.setItem(4, named);
        inventory.setItem(25, stake.copyWithCount(3));
        inventory.setItem(Inventory.SLOT_OFFHAND, stake.copyWithCount(2));
        assertEquals(7, WagerItems.count(inventory, stake));
        WagerItems.take(inventory, stake, 6);
        assertEquals(1, WagerItems.count(inventory, stake));
        assertEquals(1, inventory.getItem(Inventory.SLOT_OFFHAND).getCount());
        assertEquals(9, WagerItems.count(inventory, named));
        assertEquals(9, named.getCount());
    }

    @Test
    void previewRetainsPublicIdentityWithoutExposingPrivateDataOrMutatingTheStake() {
        ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
        tool.setDamageValue(100);
        tool.set(DataComponents.CUSTOM_NAME, Component.literal("Pick\nof the day"));
        CompoundTag privateData = new CompoundTag();
        privateData.putString("owner", "private_value");
        tool.set(DataComponents.CUSTOM_DATA, CustomData.of(privateData));
        ItemStack before = tool.copy();
        ItemStack preview = WagerItems.preview(tool);
        assertSame(tool.getItem(), preview.getItem());
        assertFalse(preview.has(DataComponents.CUSTOM_DATA));
        TranslatableContents label = assertInstanceOf(TranslatableContents.class, preview.getHoverName().getContents());
        assertEquals("message.ballsports.wager.exact", label.getKey());
        String name = label.getArgument(0).getString();
        assertFalse(name.contains("private_value"));
        assertFalse(name.contains("\n"));
        assertTrue(name.contains("Pick of the day"));
        assertTrue(name.contains("1461/1561"));
        assertTrue(ItemStack.isSameItemSameComponents(before, tool));
    }

    @Test
    void onlyExactHotbarMatchesAreHighlightedEvenWhenIconsLookIdentical() {
        Inventory inventory = new Inventory(null, new EntityEquipment());
        ItemStack item = new ItemStack(Items.NETHER_STAR);
        item.set(DataComponents.CUSTOM_NAME, Component.literal("Prize"));
        ItemStack other = item.copy();
        CompoundTag data = new CompoundTag();
        data.putString("private", "different");
        other.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        assertTrue(ItemStack.isSameItemSameComponents(WagerItems.preview(item), WagerItems.preview(other)));
        inventory.setItem(0, item.copyWithCount(4));
        inventory.setItem(1, other);
        inventory.setItem(8, item.copy());
        inventory.setItem(9, item.copy());
        inventory.setItem(Inventory.SLOT_OFFHAND, item.copy());
        assertEquals(257, WagerItems.matchingSlots(inventory, item));
        assertEquals(2, WagerItems.matchingSlots(inventory, other));
        assertEquals(7, WagerItems.count(inventory, item));
        assertFalse(WagerItems.canReceive(null));
    }

    @Test
    void aDamagedItemIsNotInterchangeableWithAnotherOfTheSameType() {
        Inventory inventory = new Inventory(null, new EntityEquipment());
        ItemStack tool = new ItemStack(Items.DIAMOND_PICKAXE);
        tool.setDamageValue(50);
        ItemStack other = tool.copy();
        other.setDamageValue(51);
        inventory.setItem(2, other);
        inventory.setItem(3, tool.copy());
        assertEquals(1, WagerItems.count(inventory, tool));
        assertEquals(1 << 3, WagerItems.matchingSlots(inventory, tool));
        WagerItems.take(inventory, tool, 1);
        assertTrue(inventory.getItem(3).isEmpty());
        assertEquals(51, inventory.getItem(2).getDamageValue());
        assertEquals(50, tool.getDamageValue());
    }
}
