package io.github.hiroaaaa.ballsports.sport.badminton.item;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.sport.badminton.block.BadmintonCourtBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Standard 13x25 badminton court builder using the unified Card &amp; Board Game Room interaction pattern.
 */
public class BadmintonCourtItem extends BlockItem {

	private static final int HALF_WIDTH = BadmintonCourtBlock.WIDTH / 2;
	private static final int DEPTH = BadmintonCourtBlock.LENGTH;
	private static final int CENTER_DEPTH = BadmintonCourtBlock.CENTER_U + 1;
	private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
			1, DEPTH, HALF_WIDTH, 1, 3, CENTER_DEPTH, 2, 1,
			36, 4.5, 1.0, 4.5, 0.75F, 1.15F, 0.70F, 1.28F);

	public BadmintonCourtItem(Block block, Properties settings) {
		super(block, settings);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable("item.ballsports.badminton_court.tip1").withStyle(ChatFormatting.AQUA));
		tooltip.accept(Component.translatable("item.ballsports.badminton_court.tip2").withStyle(ChatFormatting.GRAY));
		super.appendHoverText(stack, context, display, tooltip, type);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		// Delegate to use() so right-clicking a block or air behaves identically.
		return InteractionResult.PASS;
	}

	@Override
	public InteractionResult use(Level world, Player player, InteractionHand hand) {
		return StructureBuilderHelper.handleUse(
				this, world, player, hand, SPEC,
				Component.translatable("message.ballsports.badminton_court.out_of_bounds"),
				Component.translatable("message.ballsports.card_parlor_blocked"),
				Component.translatable("message.ballsports.badminton_court.placed"),
				false, null,
				StructureBuilderHelper.allowSkipExceptCore(CENTER_DEPTH, 1),
				(serverWorld, user, base, forward, right) -> {
					boolean alongX = forward.getAxis() == Direction.Axis.X;
					BlockPos corePos = base.relative(forward, CENTER_DEPTH).above();
					BlockPos origin = BadmintonCourtBlock.originFromCenter(corePos, alongX);
					for (int d = 1; d <= DEPTH; d++) {
						for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
							for (int y = 2; y <= 3; y++) {
								StructureBuilderHelper.setBlockIfBreakable(
										serverWorld,
										StructureBuilderHelper.offset(base, forward, right, d, w, y),
										net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
										Block.UPDATE_ALL);
							}
						}
					}
					BadmintonCourtBlock.placeWholeCourt(serverWorld, corePos, alongX, Block.UPDATE_ALL);
					int sizeX = alongX ? BadmintonCourtBlock.LENGTH : BadmintonCourtBlock.WIDTH;
					int sizeZ = alongX ? BadmintonCourtBlock.WIDTH : BadmintonCourtBlock.LENGTH;
					if (user.getX() >= origin.getX() - 0.35 && user.getX() <= origin.getX() + sizeX + 0.35
							&& user.getZ() >= origin.getZ() - 0.35 && user.getZ() <= origin.getZ() + sizeZ + 0.35
							&& user.getY() >= origin.getY() - 0.15 && user.getY() < origin.getY() + 1.0) {
						user.teleportTo(user.getX(), origin.getY() + 1.02, user.getZ());
					}
					return true;
				},
				"place_table");
	}
}
