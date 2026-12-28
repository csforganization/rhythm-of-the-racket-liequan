package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import com.github.tartaricacid.touhoulittlemaid.inventory.container.task.TaskConfigContainer;
import io.github.hiroaaaa.ballsports.compat.maid.billiards.MaidBilliardsBehavior;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.server.level.ServerLevel;

/**
 * 女仆乒乓球模式的配置界面容器，允许玩家在女仆 GUI 内直接点击按钮切换对战难度。
 */
public class MaidPingPongConfigContainer extends TaskConfigContainer {

	public static final MenuType<MaidPingPongConfigContainer> TYPE =
			BallSportsServices.PLATFORM.createExtendedScreenHandlerType(
					(id, inv, data) -> new MaidPingPongConfigContainer(id, inv, data.readInt())
			);

	private final DataSlot effectiveDifficulty = DataSlot.standalone();
	private final DataSlot tableOverride = DataSlot.standalone();

	public MaidPingPongConfigContainer(int id, Inventory inventory, int entityId) {
		super(TYPE, id, inventory, entityId);
		addDataSlot(this.effectiveDifficulty);
		addDataSlot(this.tableOverride);
		updateDifficulty();
	}

	public MaidPingPongDifficulty effectiveBilliardsDifficulty() {
		return MaidPingPongDifficulty.byId(this.effectiveDifficulty.get());
	}

	public boolean hasTableOverride() {
		return this.tableOverride.get() != 0;
	}

	@Override
	public void broadcastChanges() {
		updateDifficulty();
		super.broadcastChanges();
	}

	private void updateDifficulty() {
		EntityMaid maid = getMaid();
		if (maid == null || !(maid.level() instanceof ServerLevel)) {
			return;
		}
		BilliardsTableBlockEntity table = MaidBilliardsBehavior.resolveTargetTableForMaid(
				(ServerLevel) maid.level(), maid, 14.0);
		this.effectiveDifficulty.set(MaidBilliardsBehavior.effectiveDifficulty(maid, table).id);
		this.tableOverride.set(table != null && !table.isPractice() && table.getMaidDifficulty() >= 0 ? 1 : 0);
	}
}
