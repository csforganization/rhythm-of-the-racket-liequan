package io.github.hiroaaaa.ballsports.sport.billiards.item;

import net.minecraft.world.item.component.TooltipDisplay;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.util.HallPlacement;
import io.github.hiroaaaa.ballsports.core.util.StructureBuilderHelper;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.billiards.block.BilliardsTableBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Quick-builder scroll generating a 17x13x7 indoor Billiards Hall with timber trusses,
 * overhead table lanterns, lounge seating, cue barrels, and generous clearance for 5x3 or 7x5 Snooker tables.
 */
public class BilliardsHallBuilderItem extends Item {

	public static final int WIDTH = 17;
	public static final int DEPTH = 13;
	public static final int HEIGHT = 7;
	private static final int HALF_WIDTH = 8;
	private static final int CENTER_DEPTH = 7;
	private static final StructureBuilderHelper.Spec SPEC = new StructureBuilderHelper.Spec(
			1, DEPTH, HALF_WIDTH, -1, HEIGHT, CENTER_DEPTH, 2, 1,
			40, 4.5, 1.5, 4.0, 0.75F, 1.12F, 0.70F, 1.25F);

	public BilliardsHallBuilderItem(Properties settings) {
		super(settings);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
		tooltip.accept(Component.translatable("item.ballsports.billiards_hall_builder.tip1").withStyle(ChatFormatting.AQUA));
		tooltip.accept(Component.translatable("item.ballsports.billiards_hall_builder.tip2").withStyle(ChatFormatting.GRAY));
	}

	@Override
	public InteractionResult use(Level world, Player user, InteractionHand hand) {
		return StructureBuilderHelper.handleUse(
				this, world, user, hand, SPEC,
				Component.translatable("message.ballsports.billiards_hall_out_of_bounds"),
				Component.translatable("message.ballsports.card_parlor_blocked"),
				Component.translatable("message.ballsports.billiards_hall_built"),
				false, null, StructureBuilderHelper.allowSkipExceptCore(CENTER_DEPTH, 1),
				(serverWorld, player, base, forward, right) -> {
					buildHall(serverWorld, base, forward, right);
					return true;
				},
				null);
	}

	private static void buildHall(ServerLevel world, BlockPos base, Direction forward, Direction right) {
		HallPlacement placement = new HallPlacement(world, Block.UPDATE_ALL);
		BlockState darkOakLogV = Blocks.DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
		BlockState darkOakLogF = Blocks.DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, forward.getAxis());
		BlockState darkOakLogR = Blocks.DARK_OAK_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, right.getAxis());
		BlockState windowPane = Blocks.STAINED_GLASS_PANE.lightGray().defaultBlockState();
		BlockState stoneBricks = Blocks.STONE_BRICKS.defaultBlockState();
		BlockState darkPlanks = Blocks.DARK_OAK_PLANKS.defaultBlockState();
		BlockState sprucePlanks = Blocks.SPRUCE_PLANKS.defaultBlockState();

		// 1. Foundation, floor, central 9x7 framed carpet, and interior clear volume
		for (int d = 1; d <= DEPTH; d++) {
			for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
				placement.set(offset(base, forward, right, d, w, -1), stoneBricks);

				BlockState floorState;
				boolean isWallBase = (d == DEPTH || Math.abs(w) == HALF_WIDTH || (d == 2 && w != -1 && w != 0));
				if (d == 1 || isWallBase) {
					floorState = stoneBricks;
				} else if (d == 2) {
					floorState = Blocks.POLISHED_ANDESITE.defaultBlockState();
				} else if (d >= 5 && d <= 9 && Math.abs(w) <= 3) {
					floorState = Blocks.WOOL.green().defaultBlockState();
				} else if (d >= 4 && d <= 10 && Math.abs(w) <= 4) {
					floorState = Blocks.WOOL.red().defaultBlockState();
				} else {
					floorState = sprucePlanks;
				}
				placement.set(offset(base, forward, right, d, w, 0), floorState);

				for (int y = 1; y <= HEIGHT; y++) {
					placement.set(offset(base, forward, right, d, w, y), Blocks.AIR.defaultBlockState());
				}
			}
		}

		// 2. Front porch pillars, beam, and lanterns (d = 1)
		for (int y = 1; y <= 3; y++) {
			placement.set(offset(base, forward, right, 1, -HALF_WIDTH, y), darkOakLogV);
			placement.set(offset(base, forward, right, 1, HALF_WIDTH, y), darkOakLogV);
		}
		for (int w = -(HALF_WIDTH - 1); w <= HALF_WIDTH - 1; w++) {
			placement.set(offset(base, forward, right, 1, w, 4), darkOakLogR);
		}
		BlockState hangingLantern = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
		placement.set(offset(base, forward, right, 1, -2, 3), hangingLantern);
		placement.set(offset(base, forward, right, 1, 1, 3), hangingLantern);

		// 3. Front entrance wall (d = 2)
		for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
			boolean isPillar = Math.abs(w) == HALF_WIDTH || Math.abs(w) == 4 || w == -2 || w == 1;
			boolean isDoor = (w == -1 || w == 0);
			if (isDoor) {
				DoorHingeSide hinge = (w == -1) ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT;
				placement.set(offset(base, forward, right, 2, w, 1), Blocks.OAK_DOOR.defaultBlockState()
						.setValue(DoorBlock.FACING, forward)
						.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER)
						.setValue(DoorBlock.HINGE, hinge));
				placement.set(offset(base, forward, right, 2, w, 2), Blocks.OAK_DOOR.defaultBlockState()
						.setValue(DoorBlock.FACING, forward)
						.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER)
						.setValue(DoorBlock.HINGE, hinge));
				placement.set(offset(base, forward, right, 2, w, 3), darkPlanks);
			} else if (isPillar) {
				for (int y = 1; y <= 3; y++) {
					placement.set(offset(base, forward, right, 2, w, y), darkOakLogV);
				}
			} else {
				placement.set(offset(base, forward, right, 2, w, 1), darkPlanks);
				placement.set(offset(base, forward, right, 2, w, 2), windowPane);
				placement.set(offset(base, forward, right, 2, w, 3), windowPane);
			}
		}

		// 4. Side walls (|w| = 8, d = 3..13)
		for (int d = 3; d <= DEPTH; d++) {
			boolean isSidePillar = (d == 5 || d == 9 || d == DEPTH);
			for (int side = -1; side <= 1; side += 2) {
				int w = side * HALF_WIDTH;
				if (isSidePillar) {
					for (int y = 1; y <= 3; y++) {
						placement.set(offset(base, forward, right, d, w, y), darkOakLogV);
					}
				} else {
					placement.set(offset(base, forward, right, d, w, 1), darkPlanks);
					placement.set(offset(base, forward, right, d, w, 2), windowPane);
					placement.set(offset(base, forward, right, d, w, 3), darkOakLogF);
				}
			}
		}

		// 5. Back wall (d = 13, w = -7..7)
		for (int w = -(HALF_WIDTH - 1); w <= HALF_WIDTH - 1; w++) {
			boolean isBackPillar = (Math.abs(w) == 4);
			if (isBackPillar) {
				for (int y = 1; y <= 3; y++) {
					placement.set(offset(base, forward, right, DEPTH, w, y), darkOakLogV);
				}
			} else if (Math.abs(w) <= 1) {
				placement.set(offset(base, forward, right, DEPTH, w, 1), darkPlanks);
				placement.set(offset(base, forward, right, DEPTH, w, 2), Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState()
						.setValue(RotatedPillarBlock.AXIS, right.getAxis()));
				placement.set(offset(base, forward, right, DEPTH, w, 3), darkOakLogR);
			} else {
				placement.set(offset(base, forward, right, DEPTH, w, 1), darkPlanks);
				placement.set(offset(base, forward, right, DEPTH, w, 2), windowPane);
				placement.set(offset(base, forward, right, DEPTH, w, 3), windowPane);
			}
		}

		// 6. Gabled roof (d = 1..13, w = -8..8, y = 4..7)
		for (int d = 1; d <= DEPTH; d++) {
			boolean isGableWall = (d == 2 || d == DEPTH);
			for (int w = -HALF_WIDTH; w <= HALF_WIDTH; w++) {
				int aw = Math.abs(w);
				if (isGableWall && aw <= 7) {
					placement.set(offset(base, forward, right, d, w, 4), (aw <= 6) ? sprucePlanks : darkOakLogR);
					if (aw <= 5) {
						placement.set(offset(base, forward, right, d, w, 5), sprucePlanks);
					}
					if (aw <= 2) {
						placement.set(offset(base, forward, right, d, w, 6), sprucePlanks);
					}
				}

				Direction stairFacing = (w < 0) ? right : right.getOpposite();
				if (aw == 8) {
					placement.set(offset(base, forward, right, d, w, 4),
							Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, stairFacing));
				} else if (aw == 7) {
					placement.set(offset(base, forward, right, d, w, 5),
							Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
				} else if (aw == 6) {
					placement.set(offset(base, forward, right, d, w, 5),
							Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, stairFacing));
				} else if (aw == 5) {
					placement.set(offset(base, forward, right, d, w, 6),
							Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
				} else if (aw == 4) {
					placement.set(offset(base, forward, right, d, w, 6),
							Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
				} else if (aw == 3) {
					placement.set(offset(base, forward, right, d, w, 6),
							Blocks.DARK_OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, stairFacing));
				} else if (aw == 2 || aw == 1) {
					placement.set(offset(base, forward, right, d, w, 7),
							Blocks.DARK_OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
				} else {
					placement.set(offset(base, forward, right, d, 0, 7),
							Blocks.DEEPSLATE_TILE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP));
				}
			}
		}

		// 7. Timber trusses & 3 overhead table lanterns + 4 corner lanterns
		int[] beamDepths = new int[]{4, CENTER_DEPTH, 10};
		for (int i = 0; i < beamDepths.length; i++) {
			int beamD = beamDepths[i];
			for (int bw = -6; bw <= 6; bw++) {
				placement.set(offset(base, forward, right, beamD, bw, 5), darkOakLogR);
			}
		}
		for (int tw = -3; tw <= 3; tw += 3) {
			placement.set(offset(base, forward, right, CENTER_DEPTH, tw, 4), hangingLantern);
		}
		for (int ld = 4; ld <= 10; ld += 6) {
			for (int lw = -5; lw <= 5; lw += 10) {
				placement.set(offset(base, forward, right, ld, lw, 4), hangingLantern);
			}
		}

		// 8. Corner furnishings tucked cleanly along back corners leaving ample walk space
		BlockState barrelUp = Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP);
		placement.set(offset(base, forward, right, 12, -7, 1), Blocks.BOOKSHELF.defaultBlockState());
		placement.set(offset(base, forward, right, 12, -7, 2), Blocks.BOOKSHELF.defaultBlockState());
		placement.set(offset(base, forward, right, 12, -7, 3), Blocks.POTTED_BAMBOO.defaultBlockState());
		placement.set(offset(base, forward, right, 12, -6, 1), barrelUp);
		placement.set(offset(base, forward, right, 12, -6, 2), Blocks.FLOWER_POT.defaultBlockState());

		placement.set(offset(base, forward, right, 12, 7, 1), Blocks.BOOKSHELF.defaultBlockState());
		placement.set(offset(base, forward, right, 12, 7, 2), Blocks.BOOKSHELF.defaultBlockState());
		placement.set(offset(base, forward, right, 12, 7, 3), Blocks.POTTED_RED_TULIP.defaultBlockState());
		placement.set(offset(base, forward, right, 12, 6, 1), barrelUp);
		placement.set(offset(base, forward, right, 12, 6, 2), Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, false));

		// Side spectator benches along walls (|w| = 7)
		for (int bd = 6; bd <= 8; bd++) {
			placement.set(offset(base, forward, right, bd, -7, 1),
					Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, right.getOpposite()));
			placement.set(offset(base, forward, right, bd, 7, 1),
					Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, right));
		}

		// 9. Central Billiards Table (long axis aligned along hall width)
		if (ModBlocks.BILLIARDS_TABLE != null) {
			BlockPos tableCenter = offset(base, forward, right, CENTER_DEPTH, 0, 1);
			BlockState tableState = ModBlocks.BILLIARDS_TABLE.defaultBlockState()
					.setValue(BilliardsTableBlock.FACING, right);
			placement.set(tableCenter, tableState);
			BilliardsTableBlock.placeSurroundingParts(world, tableCenter, tableState);
		}

		BlockPos boardStand = offset(base, forward, right, CENTER_DEPTH + 2, HALF_WIDTH - 1, 1);
		placement.set(boardStand, darkPlanks);
		BlockPos boardPos = boardStand.above();
		placement.set(boardPos, ModBlocks.SCOREBOARD.defaultBlockState()
				.setValue(ScoreboardBlock.FACING, right.getOpposite()));
		BlockEntity board = LoadedBlocks.entity(world, boardPos);
		if (board instanceof ScoreboardBlockEntity) {
			((ScoreboardBlockEntity) board).configureForBilliards();
		}
		placement.finish();
	}

	private static BlockPos offset(BlockPos base, Direction forward, Direction right,
								   int forwardSteps, int rightSteps, int upSteps) {
		return base.relative(forward, forwardSteps).relative(right, rightSteps).above(upSteps);
	}
}
