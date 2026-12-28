package io.github.hiroaaaa.ballsports.core.match;

import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.registry.Registrar;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.core.BlockPos;

/**
 * 记分牌界面容器：仅传递方块坐标，实时状态直接由客户端 BlockEntity 读取与更新。
 */
public class ScoreboardScreenHandler extends AbstractContainerMenu {

	public static MenuType<ScoreboardScreenHandler> TYPE;

	public static void register() {
		Registrar.screenHandlerType(
				"scoreboard",
				() -> BallSportsServices.PLATFORM.createExtendedScreenHandlerType(
						(syncId, inv, buf) -> new ScoreboardScreenHandler(syncId, inv, buf.readBlockPos())
				),
				v -> TYPE = v);
	}

	private final BlockPos boardPos;

	public ScoreboardScreenHandler(int syncId, Inventory inv, BlockPos boardPos) {
		super(TYPE, syncId);
		this.boardPos = boardPos;
	}

	public BlockPos getBoardPos() {
		return this.boardPos;
	}

	public ScoreboardBlockEntity getBoard(Player player) {
		if (player == null || player.level() == null) {
			return null;
		}
		if (!player.level().hasChunkAt(this.boardPos)) return null;
		BlockEntity be = player.level().getBlockEntity(this.boardPos);
		return be instanceof ScoreboardBlockEntity ? (ScoreboardBlockEntity) be : null;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int slot) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		return player.distanceToSqr(this.boardPos.getX() + 0.5, this.boardPos.getY() + 0.5, this.boardPos.getZ() + 0.5) <= 144.0;
	}
}
