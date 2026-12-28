package io.github.hiroaaaa.ballsports.sport.baseball.item;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlockEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.DyeColor;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.List;

public final class BaseballCageBuilderItem extends Item {
	private static final int DEPTH = Practice.WALL - Practice.BACK + 1;
	private static final int CENTER_DEPTH = 1 + (Practice.WALL - Practice.BACK) / 2;
	private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
			1, DEPTH, Practice.HALF, 1, Practice.ROOF + 1, CENTER_DEPTH, 3, 1,
			48, 5.0, 2.0, 6.0, 0.80F, 1.12F, 0.72F, 1.25F);

	public BaseballCageBuilderItem(Properties properties) { super(properties.stacksTo(1)); }

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable("item.ballsports.baseball_cage.tip1").withStyle(ChatFormatting.AQUA));
		tooltip.accept(Component.translatable("item.ballsports.baseball_cage.tip2").withStyle(ChatFormatting.GRAY));
	}

	@Override
	public InteractionResult useOn(UseOnContext ctx) {
		// Delegate to use() so right-clicking a block or air behaves identically.
		return InteractionResult.PASS;
	}

	@Override
	public InteractionResult use(Level world, Player player, InteractionHand hand) {
		return StructureBuilderHelper.handleUse(
				this, world, player, hand, SPEC,
				Component.translatable("message.ballsports.hall_out_of_bounds"),
				Component.translatable("message.ballsports.card_parlor_blocked"),
				Component.translatable("baseball.ballsports.built"),
				false, null,
				StructureBuilderHelper.allowSkipExceptCore(1 - Practice.BACK + Practice.MACHINE, 2),
				(serverWorld, user, base, f, r) -> {
					BlockPos home = base.above().relative(f, 1 - Practice.BACK);
					for (int z = Practice.BACK; z <= Practice.WALL; z++) {
						for (int x = -Practice.HALF; x <= Practice.HALF; x++) {
							BlockPos floor = home.relative(f, z).relative(r, x);
							for (int y = 0; y <= Practice.ROOF; y++) {
								BlockState block = part(x, y, z, f);
								BlockPos targetPos = floor.above(y);
								if (block != null) {
									StructureBuilderHelper.setBlockIfBreakable(serverWorld, targetPos, block, Block.UPDATE_ALL);
								} else if (!serverWorld.isEmptyBlock(targetPos)) {
									StructureBuilderHelper.setBlockIfBreakable(serverWorld, targetPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
								}
							}
						}
					}
					sign(serverWorld, home.relative(f, Practice.WALL - 1).above(8), f, "HOME RUN", "← 22 m →");
					sign(serverWorld, home.relative(f, -7).above(4), f, "★ NIGHT ★", "BATTING CLUB");
					for (int side : new int[]{-1, 1}) {
						sign(serverWorld, home.relative(f, -5).relative(r, side * 3).above(2), f.getOpposite(), "W A S D", "↑ ← ↓ →");
						for (int z : new int[]{6, 14, 18})
							sign(serverWorld, home.relative(f, z).relative(r, side * 4).above(2), side > 0 ? r : r.getOpposite(), "— " + z + " m —", "◆");
					}
					BlockPos machine = home.relative(f, Practice.MACHINE).above();
					if (LoadedBlocks.entity(serverWorld, machine) instanceof BaseballPitchingMachineBlockEntity) {
						((BaseballPitchingMachineBlockEntity) LoadedBlocks.entity(serverWorld, machine)).arm(true);
					}
					return true;
				},
				null);
	}

	private static void sign(Level world, BlockPos pos, Direction wall, String top, String bottom) {
		if (!StructureBuilderHelper.setBlockIfBreakable(world, pos, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState()
				.setValue(BlockStateProperties.HORIZONTAL_FACING, wall.getOpposite()), Block.UPDATE_ALL)) return;
		if (LoadedBlocks.entity(world, pos) instanceof SignBlockEntity) {
			SignText text = new SignText().setColor(DyeColor.YELLOW).setHasGlowingText(true)
					.setMessage(1, Component.literal(top)).setMessage(2, Component.literal(bottom));
			((SignBlockEntity) LoadedBlocks.entity(world, pos)).setText(text,true);
		}
	}

	private static BlockState part(int x, int y, int z, Direction f) {
		int side = Math.abs(x), roof = Practice.roof(x);
		boolean end = z == Practice.WALL, front = z == -6, rib = (z+6)%4 == 0;
		BlockState steel = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
		BlockState red = Blocks.CONCRETE.red().defaultBlockState();
		BlockState lamp = Blocks.SHROOMLIGHT.defaultBlockState();
		if (y == 0) {
			if (z < -6) return (side == 2 ? Blocks.SEA_LANTERN : Blocks.STONE_BRICKS).defaultBlockState();
			if (z == 0 && x == 0) return Blocks.QUARTZ_BLOCK.defaultBlockState();
			if (z == 0 && side == 1) return Blocks.CONCRETE.yellow().defaultBlockState();
			if (side == 2 && Math.abs(z) <= 2 || Math.abs(z) == 2 && side <= 2)
				return side == 2 && Math.abs(z) == 2 ? red : Blocks.CONCRETE.white().defaultBlockState();
			if (z < 3) return (side <= 2 ? Blocks.DYED_TERRACOTTA.brown() : Blocks.DARK_OAK_PLANKS).defaultBlockState();
			if (side == 4 || z == Practice.MACHINE && side < 2) return Blocks.CONCRETE.white().defaultBlockState();
			return (z%6 < 3 ? Blocks.CONCRETE.green() : Blocks.WOOL.green()).defaultBlockState();
		}
		if (Practice.clearLane(x,y,z) || y > roof) return null;
		if (z < -6) {
			if (side == 4 && z == -8 && y <= 4) return y == 3 ? lamp : steel;
			if (y == 5 && side <= 4) return z == -9 && side%2 == 0 ? red : Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState();
			if (y == 4 && z == -7 && side == 1) return Blocks.SEA_LANTERN.defaultBlockState();
			return null;
		}
		if (y == roof) return rib || side == 6 || side == 0 ? steel : Blocks.STAINED_GLASS.gray().defaultBlockState();
		if (end) {
			if (side <= 1 && y >= 11 && y <= 13) return Baseball.BOARD.defaultBlockState();
			if (side <= 2 && y >= 10 && y <= 14) return (side+y)%2 == 0 ? lamp : red;
			if (side == 4 || y == 9 || y == 15) return steel;
			return (y < 5 ? Blocks.BRICKS : Blocks.CONCRETE.gray()).defaultBlockState();
		}
		if (front) {
			if (side == 2 || side == 5) return y == 3 || y == 6 ? lamp : steel;
			if (y == 4 || y == 7) return red;
			if (y <= 2 || y == 5 || y == 6) return Blocks.BRICKS.defaultBlockState();
			if (y >= roof-2 || y == 14-side) return steel;
			return (y < 10 ? Blocks.STAINED_GLASS.lightBlue() : Blocks.IRON_BARS).defaultBlockState();
		}
		if (side == 6) {
			if (rib) return y == 4 || y == 13 ? lamp : steel;
			if (y <= 2) return Blocks.BRICKS.defaultBlockState();
			if (y == 7 || y == 12 || y == 16) return y == 7 ? red : steel;
			if (z <= 2 && y <= 6) return Blocks.STAINED_GLASS.lightBlue().defaultBlockState();
			return null;
		}
		if (side == 5) {
			if (rib || y == 8 || y >= roof-1) return steel;
			if (y <= 2) return Blocks.CONCRETE.gray().defaultBlockState();
			return (z <= 2 && y <= 6 ? Blocks.GLASS : Blocks.IRON_BARS).defaultBlockState();
		}
		if (rib && y == roof-1) return side == 3 ? lamp : steel;
		if (side == 3 && Math.abs(z) <= 2 && y == 1)
			return (Math.abs(z) == 2 ? Blocks.POLISHED_BLACKSTONE : Blocks.DARK_OAK_SLAB).defaultBlockState();
		if (z == Practice.MACHINE && x == 0 && y == 1)
			return Baseball.MACHINE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,f.getOpposite());
		return null;
	}
}
