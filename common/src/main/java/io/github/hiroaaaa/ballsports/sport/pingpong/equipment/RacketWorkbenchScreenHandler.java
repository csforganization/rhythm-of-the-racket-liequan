package io.github.hiroaaaa.ballsports.sport.pingpong.equipment;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;

/**
 * Container menu for {@code ballsports:racket_workbench}:
 * Slot 0 = Base (Blade / Starter Paddle / Custom Paddle),
 * Slot 1 = Forehand Red Rubber, Slot 2 = Backhand Black Rubber,
 * Slot 3 = Assembled Custom Paddle Output.
 */
public class RacketWorkbenchScreenHandler extends AbstractContainerMenu {

	public static final int BASE_SLOT = 0;
	public static final int FOREHAND_SLOT = 1;
	public static final int BACKHAND_SLOT = 2;
	public static final int OUTPUT_SLOT = 3;
	private static final int PLAYER_INV_START = 4;
	private static final int PLAYER_HOTBAR_START = 31;
	private static final int TOTAL_SLOTS = 40;

	public static MenuType<RacketWorkbenchScreenHandler> TYPE;

	public static void register() {
		Registrar.screenHandlerType(
				"racket_workbench",
				() -> BallSportsServices.PLATFORM.createExtendedScreenHandlerType(
						(syncId, inv, buf) -> {
							buf.readBlockPos();
							return new RacketWorkbenchScreenHandler(syncId, inv, ContainerLevelAccess.NULL);
						}
				),
				v -> TYPE = v);
	}

	private final ContainerLevelAccess context;
	private final SimpleContainer input = new SimpleContainer(3) {
		@Override
		public void setChanged() {
			super.setChanged();
			RacketWorkbenchScreenHandler.this.slotsChanged(this);
		}
	};
	private final ResultContainer output = new ResultContainer();

	public RacketWorkbenchScreenHandler(int syncId, Inventory playerInv, ContainerLevelAccess context) {
		super(TYPE, syncId);
		this.context = context != null ? context : ContainerLevelAccess.NULL;

		this.addSlot(new Slot(this.input, BASE_SLOT, 22, 48) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return RacketWorkbenchAssembler.isValidBaseItem(stack);
			}

			@Override
			public int getMaxStackSize() {
				return 1;
			}
		});

		this.addSlot(new Slot(this.input, FOREHAND_SLOT, 58, 26) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return RacketWorkbenchAssembler.isValidRubberItem(stack);
			}
		});

		this.addSlot(new Slot(this.input, BACKHAND_SLOT, 58, 70) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return RacketWorkbenchAssembler.isValidRubberItem(stack);
			}
		});

		this.addSlot(new Slot(this.output, 0, 104, 48) {
			@Override
			public boolean mayPlace(ItemStack stack) {
				return false;
			}

			@Override
			public void onTake(Player player, ItemStack stack) {
				RacketWorkbenchScreenHandler.this.handleTakeResult(player, stack);
				super.onTake(player, stack);
			}
		});

		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				this.addSlot(new Slot(playerInv, col + row * 9 + 9, 47 + col * 18, 110 + row * 18));
			}
		}

		for (int col = 0; col < 9; col++) {
			this.addSlot(new Slot(playerInv, col, 47 + col * 18, 168));
		}
	}

	private void handleTakeResult(Player player, ItemStack taken) {
		RacketWorkbenchAssembler.AssemblyPlan plan = getPreviewPlan();
		if (plan != null) {
			if (plan.consumeBase()) {
				this.input.removeItem(BASE_SLOT, 1);
			}
			if (plan.consumeForehand()) {
				this.input.removeItem(FOREHAND_SLOT, 1);
			}
			if (plan.consumeBackhand()) {
				this.input.removeItem(BACKHAND_SLOT, 1);
			}
			this.input.setChanged();
			this.context.execute((world, pos) -> world.playSound(
					null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.85F, 1.1F));
		}
		updateResult();
	}

	@Override
	public void slotsChanged(Container inventory) {
		super.slotsChanged(inventory);
		if (inventory == this.input) {
			updateResult();
		}
	}

	private void updateResult() {
		RacketWorkbenchAssembler.AssemblyPlan plan = getPreviewPlan();
		ItemStack next = RacketWorkbenchAssembler.createResultStack(plan);
		this.output.setItem(0, next);
		this.broadcastChanges();
	}

	public RacketWorkbenchAssembler.AssemblyPlan getPreviewPlan() {
		return RacketWorkbenchAssembler.evaluateStacks(
				this.input.getItem(BASE_SLOT),
				this.input.getItem(FOREHAND_SLOT),
				this.input.getItem(BACKHAND_SLOT));
	}

	public ItemStack getBaseStack() {
		return this.input.getItem(BASE_SLOT);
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

		if (slotIndex == OUTPUT_SLOT) {
			if (!this.moveItemStackTo(slotStack, PLAYER_INV_START, TOTAL_SLOTS, true)) {
				return ItemStack.EMPTY;
			}
			slot.onQuickCraft(slotStack, copied);
		} else if (slotIndex < PLAYER_INV_START) {
			if (!this.moveItemStackTo(slotStack, PLAYER_INV_START, TOTAL_SLOTS, false)) {
				return ItemStack.EMPTY;
			}
		} else if (RacketWorkbenchAssembler.isValidBaseItem(slotStack)) {
			if (!this.moveItemStackTo(slotStack, BASE_SLOT, BASE_SLOT + 1, false)) {
				return ItemStack.EMPTY;
			}
		} else if (RacketWorkbenchAssembler.isValidRubberItem(slotStack)) {
			if (!this.moveItemStackTo(slotStack, FOREHAND_SLOT, BACKHAND_SLOT + 1, false)) {
				return ItemStack.EMPTY;
			}
		} else if (slotIndex < PLAYER_HOTBAR_START) {
			if (!this.moveItemStackTo(slotStack, PLAYER_HOTBAR_START, TOTAL_SLOTS, false)) {
				return ItemStack.EMPTY;
			}
		} else if (!this.moveItemStackTo(slotStack, PLAYER_INV_START, PLAYER_HOTBAR_START, false)) {
			return ItemStack.EMPTY;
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
		return stillValid(this.context, player, ModBlocks.RACKET_WORKBENCH);
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		this.context.execute((world, pos) -> this.clearContainer(player, this.input));
	}
}
