package io.github.hiroaaaa.ballsports.sport.pingpong.block;


import io.github.hiroaaaa.ballsports.core.util.GameData;
import net.minecraft.world.level.storage.ValueInput;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/**
 * 巨型乒乓球台无 Tick 中心登记方块实体：区块加载或存档恢复后自动把 19×31 球台坐标登记到全局几何表。
 */
public class GiantTableBlockEntity extends BlockEntity {

	public GiantTableBlockEntity(BlockPos pos, BlockState state) {
		super(ModBlocks.GIANT_TABLE_BLOCK_ENTITY, pos, state);
	}

	@Override
	public void setLevel(Level world) {
		super.setLevel(world);
		registerSelf();
	}

	@Override
	public void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		CompoundTag nbt = GameData.read(input);
		registerSelf();
	}

	@Override
	public void setRemoved() {
		if (this.level != null) {
			TableGeometry.unregisterGiantTable(this.level, this.worldPosition);
		}
		super.setRemoved();
	}

	private void registerSelf() {
		if (this.level == null || this.isRemoved()) {
			return;
		}
		BlockState state = this.getBlockState();
		boolean alongX = !state.hasProperty(GiantPingPongTableBlock.ALONG_X)
				|| state.getValue(GiantPingPongTableBlock.ALONG_X);
		TableGeometry.registerGiantTable(this.level, GiantPingPongTableBlock.createSpec(this.worldPosition, alongX));
	}
}
