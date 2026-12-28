package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlock;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.gui.Font;
import io.github.hiroaaaa.ballsports.core.client.render.SportsGeometry;
import io.github.hiroaaaa.ballsports.core.client.render.SportsBlockRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.language.I18n;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import com.mojang.math.Axis;
import net.minecraft.world.phys.Vec3;

/**
 * 记分牌 3D 世界内实时数字渲染：直接在牌面正反两侧绘制当前局比分、大比分与发球标记。
 */
public class ScoreboardBlockEntityRenderer extends SportsBlockRenderer<ScoreboardBlockEntity> {

	private final Font textRenderer;
	private final java.util.Map<ScoreboardBlockEntity, AxisSample> axes = new java.util.WeakHashMap<>();

	static final class AxisSample {
		long tick;
		int delay;
		boolean badminton;
		Vec3 axis;

		boolean due(long now, boolean mode, BlockPos pos) {
			boolean first = delay == 0;
			if (first) {
				delay = 1 + (pos.hashCode() & 7);
			} else {
				if (badminton == mode && now >= tick && now - tick < delay) return false;
				delay = 20;
			}
			tick = now;
			badminton = mode;
			return !first;
		}
	}

	public ScoreboardBlockEntityRenderer(BlockEntityRendererProvider.Context ctx) {
		this.textRenderer = ctx.font();
	}

	@Override
	public void render(ScoreboardBlockEntity entity, float tickDelta, PoseStack matrices,
					   SportsGeometry vertexConsumers, int light, int overlay) {
		Direction facing = entity.getBlockState().hasProperty(ScoreboardBlock.FACING)
				? entity.getBlockState().getValue(ScoreboardBlock.FACING)
				: Direction.NORTH;

		float baseYaw = switchFacingYaw(facing);
		Vec3 eye = net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera().position();
		double side = (eye.x - entity.getBlockPos().getX() - 0.5) * facing.getStepX()
				+ (eye.z - entity.getBlockPos().getZ() - 0.5) * facing.getStepZ();
		renderFace(entity, matrices, vertexConsumers, light, side >= 0 ? baseYaw : baseYaw + 180.0F);
	}

	private void renderFace(ScoreboardBlockEntity entity, PoseStack matrices,
							SportsGeometry vertexConsumers, int light, float yawDeg) {
		matrices.pushPose();
		matrices.translate(0.5F, 0.50F, 0.5F);
		matrices.mulPose(Axis.YP.rotationDegrees(yawDeg));
		// 牌面厚度 z ∈ [5/16, 11/16]，向外偏 0.20F 保证贴在板前不 Z-fighting
		matrices.translate(0.0F, 0.0F, -0.20F);
		float scale = 0.0155F;
		matrices.scale(-scale, -scale, scale);

		// #2 按物理站位对齐记分牌左右两侧：换边（sideSignA 翻转）或从记分牌背面观看时，得分与发球箭头自动对应实际左右侧球台
		boolean aOnRight = isParticipantAOnRight(entity, yawDeg);
		int leftScore = aOnRight ? entity.getScoreB() : entity.getScoreA();
		int rightScore = aOnRight ? entity.getScoreA() : entity.getScoreB();
		int leftGames = aOnRight ? entity.getGamesB() : entity.getGamesA();
		int rightGames = aOnRight ? entity.getGamesA() : entity.getGamesB();

		boolean distant = io.github.hiroaaaa.ballsports.core.client.RenderDetail.distant(entity.getBlockPos());
		if (!distant) {
			String titleStr = entity.getDisplayName().getString();
			matrices.pushPose();
			matrices.translate(0.0F, -19.5F, 0.0F);
			matrices.scale(0.58F, 0.58F, 1.0F);
			int xTitle = -this.textRenderer.width(titleStr) / 2;
			vertexConsumers.text(titleStr, xTitle, 0, entity.isBadmintonMode() ? 0xFF7DD3FC : 0xFFFDE68A, matrices.last().pose(), 0, light);
			matrices.popPose();
		}
		String mainScore = entity.isBilliardsMode() ? leftGames + " : " + rightGames : leftScore + " : " + rightScore;
		if (!distant && entity.isNoRulesMode() && (entity.getTeamACount() > 2 || entity.getTeamBCount() > 2)) {
			int leftCount = aOnRight ? entity.getTeamBCount() : entity.getTeamACount();
			int rightCount = aOnRight ? entity.getTeamACount() : entity.getTeamBCount();
			String rosterLine = I18n.get("gui.ballsports.scoreboard.roster_line", leftCount, rightCount);
			matrices.pushPose();
			matrices.translate(0.0F, -13.5F, 0.0F);
			matrices.scale(0.74F, 0.74F, 1.0F);
			int xRoster = -this.textRenderer.width(rosterLine) / 2;
			vertexConsumers.text(rosterLine, xRoster, 0, 0xFFCCCCCC, matrices.last().pose(), 0, light);
			matrices.popPose();
		}
		int xMain = -this.textRenderer.width(mainScore) / 2;
		vertexConsumers.text(mainScore, xMain, -5, 0xFFFFFF, matrices.last().pose(), 0, light);

		if (distant) {
			matrices.popPose();
			return;
		}
		String gameLine = entity.isBilliardsMode()
				? I18n.get("gui.ballsports.scoreboard.billiards_race", (entity.getBestOf() + 1) / 2)
				: "(" + leftGames + " - " + rightGames + ")";
		int xGame = -this.textRenderer.width(gameLine) / 2;
		vertexConsumers.text(gameLine, xGame, 5, 0xFFD700, matrices.last().pose(), 0, light);

		if (entity.getPhase() == ScoreboardBlockEntity.PHASE_INTERMISSION) {
			String sw = I18n.get("gui.ballsports.scoreboard.intermission_short",
					entity.getIntermissionSecondsRemaining());
			int xSw = -this.textRenderer.width(sw) / 2;
			vertexConsumers.text(sw, xSw, 14, 0x38BDF8, matrices.last().pose(), 0, light);
		} else if (entity.getPhase() == ScoreboardBlockEntity.PHASE_PLAYING) {
			boolean serverIsA = (entity.getCurrentServerIndex() == 0);
			boolean serverIsRight = (serverIsA == aOnRight);
			String srv = entity.isBilliardsMode()
					? I18n.get("gui.ballsports.scoreboard.billiards_turn", entity.getBilliardsShooter().getString())
					: I18n.get(serverIsRight
					? "gui.ballsports.scoreboard.serve_right"
					: "gui.ballsports.scoreboard.serve_left");
			int xSrv = -this.textRenderer.width(srv) / 2;
			vertexConsumers.text(srv, xSrv, 14, 0x55FF55, matrices.last().pose(), 0, light);
		}
		matrices.popPose();
	}

	private boolean isParticipantAOnRight(ScoreboardBlockEntity entity, float yawDeg) {
		if (entity.getLevel() == null || entity.isBilliardsMode()) {
			return false;
		}
		long tick = entity.getLevel().getGameTime();
		AxisSample sample = axes.get(entity);
		// Spread the first neighbourhood scans across ticks while chunk meshes are uploading.
		if (sample == null) {
			sample = new AxisSample();
			axes.put(entity, sample);
		}
		if (sample.due(tick, entity.isBadmintonMode(), entity.getBlockPos())) {
			sample.axis = findAxis(entity);
		}
		Vec3 uAxis = sample.axis;
		if (uAxis == null) {
			return false;
		}

		double rad = Math.toRadians(yawDeg);
		double dot = entity.getSideSignA() * (-uAxis.x * Math.cos(rad) + uAxis.z * Math.sin(rad));
		if (Math.abs(dot) > 0.25) {
			return dot > 0.0;
		}
		// 若记分牌垂直于长轴摆放，默认 A 在红方左侧
		return false;
	}

	private static Vec3 findAxis(ScoreboardBlockEntity entity) {
		Vec3 uAxis = null;
		if (entity.isBadmintonMode()) {
			BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(
					entity.getLevel(), Vec3.atCenterOf(entity.getBlockPos()));
			if (court != null) {
				uAxis = court.uAxis();
			}
		}
		if (uAxis == null) {
			TableGeometry.TableSpec spec = TableGeometry.findTableSpec(entity.getLevel(), Vec3.atCenterOf(entity.getBlockPos()));
			if (spec != null) {
				uAxis = spec.alongX ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 0.0, 1.0);
			}
		}
		if (uAxis == null && !entity.isBadmintonMode()) {
			BadmintonCourtGeometry.CourtSpec court = BadmintonCourtGeometry.findCourtSpec(
					entity.getLevel(), Vec3.atCenterOf(entity.getBlockPos()));
			if (court != null) {
				uAxis = court.uAxis();
			}
		}
		return uAxis;
	}

	private static float switchFacingYaw(Direction facing) {
		switch (facing) {
			case SOUTH:
				return 180.0F;
			case WEST:
				return 90.0F;
			case EAST:
				return 270.0F;
			case NORTH:
			default:
				return 0.0F;
		}
	}
}
