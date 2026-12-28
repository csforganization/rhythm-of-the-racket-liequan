package io.github.hiroaaaa.ballsports.sport.pingpong.physics;


import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongTableBlock;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.sport.pingpong.block.PingPongTableBlock;
import io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongContact;
import io.github.hiroaaaa.ballsports.sport.pingpong.physics.PingPongPhysics;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import net.minecraft.util.RandomSource;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 球台几何：找台、算「该站哪边、往哪打」。
 *
 * 击球点由「球台朝向 + 玩家站位侧」决定而非随玩家视线转动，确保球台两端的击球点各自落在对应半区。
 *
 * 这里只做纯几何计算，不碰实体、不发包，方便服务端权威使用，也方便单测。
 */
public final class TableGeometry {

	/** 击球点相对眼睛的高度偏移（格）：正手比眼睛略低，球心大约在这个高度 */
	private static final double PADDLE_HEIGHT = 0.45;
	/** 击球点朝球台方向的前伸距离（格） */
	private static final double FORWARD = 0.55;
	/** 击球点左右偏移（格）：正手在外侧、反手在内侧 */
	private static final double SIDE_OUT = 0.38;

	// ---- 引拍圆弧 ----
	/** 正手引拍圆弧半径（格）：以肘关节为圆心 */
	private static final double FOREHAND_ARC_RADIUS = 0.45;
	/** 正手引拍时肘部整体后移量（格） */
	private static final double ELBOW_BACK = 0.25;
	/** 反手引拍圆弧半径（格）：幅度明显小于正手 */
	private static final double BACKHAND_ARC_RADIUS = 0.28;
	/** 反手引拍时整体后移量（格） */
	private static final double BACKHAND_BACK = 0.12;

	/** 「台内」判定距离（格）：眼到最近台缘的水平距离小于它就算站在台内（球改小后略放宽，方便够到近网短球） */
	private static final double IN_TABLE_DISTANCE = 1.35;
	/** 球台半长（沿长边，格）：5 格长的台子 */
	public static final double TABLE_HALF_ALONG = 2.5;
	/** 球台半宽（沿短边，格）：3 格宽的台子 */
	public static final double TABLE_HALF_ACROSS = 1.5;
	/** 自动模式正反手判定相对中线的右手侧偏移（格）：略微右移使胸前中线与偏左来球落入反手，同时避免正手转换卡死 */
	public static final double AUTO_HAND_SHIFT = 0.14;

	/** 球台统一几何规格（支持 3×5 标准台与 19×31 巨型球台，避免百名女仆与求解器硬编码 2.5×1.5）。 */
	public static final class TableSpec {
		public final boolean isGiant;
		public final BlockPos anchor;
		public final Vec3 center;
		public final boolean alongX;
		public final double halfAlong;
		public final double halfAcross;
		public final double topY;
		public final double netHeight;

		public TableSpec(boolean isGiant, BlockPos anchor, Vec3 center, boolean alongX,
						 double halfAlong, double halfAcross, double topY, double netHeight) {
			this.isGiant = isGiant;
			this.anchor = anchor;
			this.center = center;
			this.alongX = alongX;
			this.halfAlong = halfAlong;
			this.halfAcross = halfAcross;
			this.topY = topY;
			this.netHeight = netHeight;
		}

		public PingPongPhysics.PhysicsScale physicsScale() {
			return this.isGiant ? PingPongPhysics.PhysicsScale.GIANT : PingPongPhysics.PhysicsScale.STANDARD;
		}

		public double ballSpeedMultiplier() {
			return this.isGiant ? 4.15 : 1.0;
		}

		public double distanceOutside(Vec3 pos) {
			if (this.center == null || pos == null) {
				return Double.MAX_VALUE;
			}
			double halfX = this.alongX ? this.halfAlong : this.halfAcross;
			double halfZ = this.alongX ? this.halfAcross : this.halfAlong;
			double ox = Math.max(0.0, Math.abs(pos.x - this.center.x) - halfX);
			double oz = Math.max(0.0, Math.abs(pos.z - this.center.z) - halfZ);
			return Math.hypot(ox, oz);
		}

		public boolean withinReach(Vec3 pos) {
			return distanceOutside(pos) < (isGiant ? 2.4 : IN_TABLE_DISTANCE);
		}

		/** 判定球体（含白线/台缘容差 extraMargin）是否在球台有效顶面投影范围之内。 */
		public boolean isWithinTableSurface(Vec3 pos, double extraMargin) {
			if (this.center == null || pos == null) {
				return false;
			}
			double halfX = (this.alongX ? this.halfAlong : this.halfAcross) + Math.max(0.0, extraMargin);
			double halfZ = (this.alongX ? this.halfAcross : this.halfAlong) + Math.max(0.0, extraMargin);
			return Math.abs(pos.x - this.center.x) <= halfX
					&& Math.abs(pos.z - this.center.z) <= halfZ;
		}

		public boolean containsBlock(BlockPos pos) {
			if (!this.isGiant || this.anchor == null || pos == null) {
				return false;
			}
			if (pos.getY() != this.anchor.getY() && pos.getY() != this.anchor.getY() + 1) {
				return false;
			}
			BlockPos origin = GiantPingPongTableBlock.originFromCenter(this.anchor, this.alongX);
			int lenX = this.alongX ? GiantPingPongTableBlock.LENGTH : GiantPingPongTableBlock.WIDTH;
			int lenZ = this.alongX ? GiantPingPongTableBlock.WIDTH : GiantPingPongTableBlock.LENGTH;
			return pos.getX() >= origin.getX() && pos.getX() < origin.getX() + lenX
					&& pos.getZ() >= origin.getZ() && pos.getZ() < origin.getZ() + lenZ;
		}
	}

	private static final Map<Level, ConcurrentHashMap<BlockPos, TableSpec>> GIANT_TABLES =
			Collections.synchronizedMap(new WeakHashMap<Level, ConcurrentHashMap<BlockPos, TableSpec>>());

	public static TableSpec standardSpec(BlockPos anchor, Vec3 center, boolean alongX) {
		return new TableSpec(false, anchor, center, alongX,
				TABLE_HALF_ALONG, TABLE_HALF_ACROSS, PingPongTableBlock.TOP_Y, PingPongTableBlock.NET_HEIGHT);
	}

	public static TableSpec giantSpec(BlockPos corePos, Vec3 center, boolean alongX) {
		return new TableSpec(true, corePos, center, alongX,
				GiantPingPongTableBlock.LENGTH * 0.5, GiantPingPongTableBlock.WIDTH * 0.5,
				GiantPingPongTableBlock.TOP_Y, GiantPingPongTableBlock.NET_HEIGHT);
	}

	public static void registerGiantTable(Level world, TableSpec spec) {
		if (world == null || spec == null || spec.anchor == null) {
			return;
		}
		ConcurrentHashMap<BlockPos, TableSpec> map = GIANT_TABLES.get(world);
		if (map == null) {
			synchronized (GIANT_TABLES) {
				map = GIANT_TABLES.get(world);
				if (map == null) {
					map = new ConcurrentHashMap<BlockPos, TableSpec>();
					GIANT_TABLES.put(world, map);
				}
			}
		}
		map.put(spec.anchor.immutable(), spec);
	}

	public static void unregisterGiantTable(Level world, BlockPos corePos) {
		if (world == null || corePos == null) {
			return;
		}
		Map<BlockPos, TableSpec> map = GIANT_TABLES.get(world);
		if (map != null) {
			map.remove(corePos);
		}
	}

	public static void pruneClientGiantTables(Level world) {
		LoadedBlocks.pruneClientAnchors(world, GIANT_TABLES.get(world), ModBlocks.GIANT_PINGPONG_CORE);
	}

	public static void clearClientGiantTables() {
		synchronized (GIANT_TABLES) {
			java.util.Iterator<Map.Entry<Level, ConcurrentHashMap<BlockPos, TableSpec>>> it = GIANT_TABLES.entrySet().iterator();
			while (it.hasNext()) {
				Level w = it.next().getKey();
				if (w == null || w.isClientSide()) {
					it.remove();
				}
			}
		}
	}

	public static TableSpec findGiantTableContaining(Level world, BlockPos pos) {
		if (world == null || pos == null) {
			return null;
		}
		Map<BlockPos, TableSpec> map = GIANT_TABLES.get(world);
		if (map == null || map.isEmpty()) {
			return null;
		}
		for (TableSpec spec : map.values()) {
			if (spec.containsBlock(pos)) {
				return spec;
			}
		}
		return null;
	}

	public static TableSpec findGiantTableNear(Level world, Vec3 from, double maxEdgeDist) {
		if (world == null || from == null) {
			return null;
		}
		Map<BlockPos, TableSpec> map = GIANT_TABLES.get(world);
		if (map == null || map.isEmpty()) {
			return null;
		}
		TableSpec best = null;
		double bestDist = Double.MAX_VALUE;
		for (TableSpec spec : map.values()) {
			if (Math.abs(from.y - spec.center.y) > 16.0) {
				continue;
			}
			double d = spec.distanceOutside(from);
			if (d <= maxEdgeDist && d < bestDist) {
				bestDist = d;
				best = spec;
			}
		}
		return best;
	}

	/** 查找最近的球台完整规格（自动兼容 3×5 标准台与 19×31 巨型台）。 */
	public static TableSpec findTableSpec(Level world, Vec3 from) {
		if (world == null || from == null) {
			return null;
		}
		TableSpec giant = findGiantTableNear(world, from, 42.0);
		BlockPos stdAnchor = findStandardTable(world, from);
		if (stdAnchor == null || !world.hasChunkAt(stdAnchor)) {
			return giant;
		}
		BlockState stdState = world.getBlockState(stdAnchor);
		boolean stdAlongX = !stdState.is(ModBlocks.PINGPONG_TABLE) || stdState.getValue(PingPongTableBlock.ALONG_X);
		TableSpec stdSpec = standardSpec(stdAnchor, PingPongTableBlock.tableCenter(stdAnchor, stdState), stdAlongX);
		if (giant == null) {
			return stdSpec;
		}
		return giant.distanceOutside(from) <= stdSpec.distanceOutside(from) ? giant : stdSpec;
	}

	public static boolean isAlongX(Level world, BlockPos anchor) {
		if (world == null || anchor == null) {
			return true;
		}
		if (!world.hasChunkAt(anchor)) return true;
		BlockState state = world.getBlockState(anchor);
		if (state.is(ModBlocks.PINGPONG_TABLE)) {
			return state.getValue(PingPongTableBlock.ALONG_X);
		}
		if (GiantPingPongTableBlock.isGiantTablePart(state)) {
			return state.getValue(GiantPingPongTableBlock.ALONG_X);
		}
		if (state.is(ModBlocks.GIANT_PINGPONG_NET)) {
			return state.getValue(io.github.hiroaaaa.ballsports.sport.pingpong.block.GiantPingPongNetBlock.ALONG_X);
		}
		return true;
	}

	/**
	 * 实时空间快照：持续记录玩家位置、球台位置/朝向与球位置/速度，
	 * 供相对出球方向、自动正反手、自动倾角求解与击球判定共用。
	 */
	public static final class SpatialContext {
		public final Vec3 playerPos;
		public final Vec3 playerEye;
		public final Vec3 playerLook;
		public final boolean hasTable;
		public final Vec3 tableCenter;
		public final boolean tableAlongX;
		public final Vec3 outward;
		public final Vec3 toward;
		public final boolean hasBall;
		public final Vec3 ballPos;
		public final Vec3 ballVelocity;
		public final Vec3 ballSpin;
		public final Vec3 playerToBall;
		public final double ballDistance;
		public final double distToNet;
		public final double distToFarEdge;
		public final boolean isServe;
		public final TableSpec tableSpec;

		public SpatialContext(Vec3 playerPos, Vec3 playerEye, Vec3 playerLook,
							  boolean hasTable, Vec3 tableCenter, boolean tableAlongX,
							  Vec3 outward, Vec3 toward,
							  boolean hasBall, Vec3 ballPos, Vec3 ballVelocity, Vec3 ballSpin,
							  Vec3 playerToBall, double ballDistance,
							  double distToNet, double distToFarEdge, boolean isServe) {
			this(playerPos, playerEye, playerLook, hasTable, tableCenter, tableAlongX, outward, toward,
					hasBall, ballPos, ballVelocity, ballSpin, playerToBall, ballDistance, distToNet, distToFarEdge, isServe, null);
		}

		public SpatialContext(Vec3 playerPos, Vec3 playerEye, Vec3 playerLook,
							  boolean hasTable, Vec3 tableCenter, boolean tableAlongX,
							  Vec3 outward, Vec3 toward,
							  boolean hasBall, Vec3 ballPos, Vec3 ballVelocity, Vec3 ballSpin,
							  Vec3 playerToBall, double ballDistance,
							  double distToNet, double distToFarEdge, boolean isServe,
							  TableSpec tableSpec) {
			this.playerPos = playerPos;
			this.playerEye = playerEye;
			this.playerLook = playerLook;
			this.hasTable = hasTable;
			this.tableCenter = tableCenter;
			this.tableAlongX = tableAlongX;
			this.outward = outward;
			this.toward = toward;
			this.hasBall = hasBall;
			this.ballPos = ballPos;
			this.ballVelocity = ballVelocity;
			this.ballSpin = ballSpin;
			this.playerToBall = playerToBall;
			this.ballDistance = ballDistance;
			this.distToNet = distToNet;
			this.distToFarEdge = distToFarEdge;
			this.isServe = isServe;
			this.tableSpec = tableSpec;
		}
	}

	private TableGeometry() {
	}

	/** 采集玩家（或女仆等生物）、球台与球的实时空间位置快照。 */
	public static SpatialContext captureContext(Level world, LivingEntity player, PingPongBallEntity explicitBall) {
		Vec3 pPos = player != null ? player.position() : Vec3.ZERO;
		Vec3 pEye = player != null ? player.getEyePosition() : Vec3.ZERO;
		Vec3 pLook = player != null ? player.getViewVector(1.0F) : new Vec3(0.0, 0.0, 1.0);

		TableSpec spec = (world != null && player != null) ? findTableSpec(world, pPos) : null;
		boolean hasTable = spec != null;
		Vec3 tableCenter = hasTable ? spec.center : Vec3.ZERO;
		boolean alongX = !hasTable || spec.alongX;
		Vec3 outward = hasTable ? outwardFrom(tableCenter, pPos) : Vec3.ZERO;
		Vec3 toward = outward.lengthSqr() < 1.0e-8 ? horizontalLook(pLook) : outward.scale(-1.0);
		if (toward.lengthSqr() < 1.0e-8) {
			toward = new Vec3(0.0, 0.0, 1.0);
		}

		PingPongBallEntity ball = explicitBall;
		if (ball == null && world != null && player != null) {
			ball = findPrimaryBall(world, player, toward, hasTable && spec.isGiant);
		}
		boolean hasBall = ball != null && !ball.isRemoved();
		boolean isServe = hasBall && ball.isAwaitingServe();
		Vec3 bPos = hasBall ? ball.getBoundingBox().getCenter() : Vec3.ZERO;
		Vec3 bVel = hasBall ? ball.getDeltaMovement() : Vec3.ZERO;
		Vec3 bSpin = hasBall ? ball.getSpin() : Vec3.ZERO;
		Vec3 rel = hasBall ? bPos.subtract(pPos) : Vec3.ZERO;
		double bDist = hasBall ? rel.length() : Double.MAX_VALUE;

		double distNet = 3.00;
		double distFar = 5.50;
		if (hasTable) {
			Vec3 refPos = hasBall ? bPos : pPos.add(toward.scale(0.55));
			double[] range = oppositeTableRange(spec, toward, refPos, toward);
			distNet = range[0];
			distFar = range[1];
		}

		return new SpatialContext(pPos, pEye, pLook, hasTable, tableCenter, alongX, outward, toward,
				hasBall, bPos, bVel, bSpin, rel, bDist, distNet, distFar, isServe, spec);
	}

	/** 计算从 refPos 沿指定水平出球方向到达「对面半台」球网线与对端台缘的精确距离 [distNet, distFar]。 */
	public static double[] oppositeTableRange(SpatialContext ctx, Vec3 outgoingDir) {
		if (ctx == null || !ctx.hasTable) {
			return new double[]{3.00, 5.50};
		}
		Vec3 refPos = ctx.hasBall ? ctx.ballPos : ctx.playerPos.add(ctx.toward.scale(0.55));
		if (ctx.tableSpec != null) {
			return oppositeTableRange(ctx.tableSpec, ctx.toward, refPos, outgoingDir);
		}
		return oppositeTableRange(ctx.tableCenter, ctx.tableAlongX, ctx.toward, refPos, outgoingDir);
	}

	/** 计算从 refPos 沿指定水平出球方向到达「对面半台」球网线与对端台缘的精确距离 [distNet, distFar]。 */
	public static double[] oppositeTableRange(TableSpec spec, Vec3 toward,
												Vec3 refPos, Vec3 outgoingDir) {
		if (spec == null) {
			return new double[]{3.00, 5.50};
		}
		return oppositeTableRange(spec.center, spec.alongX, toward, refPos, outgoingDir,
				spec.halfAlong, spec.halfAcross, spec.isGiant);
	}

	/** 计算从 refPos 沿指定水平出球方向到达「对面半台」球网线与对端台缘的精确距离 [distNet, distFar]。 */
	public static double[] oppositeTableRange(Vec3 tableCenter, boolean alongX, Vec3 toward,
												Vec3 refPos, Vec3 outgoingDir) {
		return oppositeTableRange(tableCenter, alongX, toward, refPos, outgoingDir,
				TABLE_HALF_ALONG, TABLE_HALF_ACROSS, false);
	}

	private static double[] oppositeTableRange(Vec3 tableCenter, boolean alongX, Vec3 toward,
												 Vec3 refPos, Vec3 outgoingDir,
												 double halfAlong, double halfAcross, boolean isGiant) {
		Vec3 uAxis = longAxisFor(alongX, toward);
		Vec3 wAxis = uAxis.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 dir = horizontalLook(outgoingDir);
		if (dir.lengthSqr() < 1.0e-8) {
			dir = uAxis;
		}
		Vec3 rel = refPos.subtract(tableCenter);
		double u0 = rel.dot(uAxis);
		double w0 = rel.dot(wAxis);
		double du = Math.max(0.20, dir.dot(uAxis));
		double dw = dir.dot(wAxis);

		double maxNet = isGiant ? 36.0 : 6.00;
		double distNet = Mth.clamp(-u0 / du, 0.25, maxNet);
		double tEndU = (halfAlong - u0) / du;
		double tEndW = Double.POSITIVE_INFINITY;
		if (Math.abs(dw) > 1.0e-5) {
			double halfW = halfAcross - (isGiant ? 0.50 : 0.12);
			double boundW = dw > 0.0 ? halfW : -halfW;
			double sideHit = (boundW - w0) / dw;
			if (sideHit > distNet + 0.35) {
				tEndW = sideHit;
			}
		}
		double distFar = Math.max(distNet + (isGiant ? 2.5 : 0.80), Math.min(tEndU, tEndW));
		return new double[]{distNet, distFar};
	}

	public static Vec3 longAxisFor(boolean alongX, Vec3 toward) {
		Vec3 axis = alongX ? new Vec3(1.0, 0.0, 0.0) : new Vec3(0.0, 0.0, 1.0);
		return axis.dot(toward) >= 0.0 ? axis : axis.scale(-1.0);
	}

	/** 寻找击球者身边最相关的球（优先来球与活跃移动中的球，避免地面闲置球抢占判定）。 */
	public static PingPongBallEntity findPrimaryBall(Level world, LivingEntity player, Vec3 toward) {
		return findPrimaryBall(world, player, toward, false);
	}

	/** 寻找击球者身边最相关的球（巨型场地扩大搜索范围）。 */
	public static PingPongBallEntity findPrimaryBall(Level world, LivingEntity player, Vec3 toward, boolean giantArena) {
		if (world == null || player == null) {
			return null;
		}
		AABB search = player.getBoundingBox().inflate(giantArena ? 36.0 : 9.5);
		List<PingPongBallEntity> balls = LoadedArea.entities(world, PingPongBallEntity.class, search, b -> true);
		PingPongBallEntity best = null;
		double bestScore = Double.MAX_VALUE;
		Vec3 eye = player.getEyePosition();
		for (PingPongBallEntity ball : balls) {
			Vec3 rel = ball.position().add(0.0, PingPongPhysics.BALL_RADIUS, 0.0).subtract(eye);
			double distSq = rel.lengthSqr();
			double forwardDot = rel.dot(toward);
			Vec3 vel = ball.getDeltaMovement();
			double speedSq = vel.lengthSqr();
			boolean approaching = vel.dot(toward) < -0.025;
			double penalty = forwardDot < -0.6 ? 18.0 : 0.0;
			if (ball.isAwaitingServe()) {
				penalty -= 12.0;
			} else if (approaching) {
				penalty -= 10.0;
			} else if (speedSq > 0.0025) {
				penalty -= 4.0;
			} else {
				penalty += 8.0;
			}
			double score = distSq + penalty;
			if (score < bestScore) {
				bestScore = score;
				best = ball;
			}
		}
		return best;
	}

	/** 找球台：返回最近整张球台的某块方块坐标（优先台面中心），同时支持 3×5 标准台与 O(1) 登记的 19×31 巨型台。 */
	public static BlockPos findTable(Level world, Vec3 from) {
		if (world == null || from == null) {
			return null;
		}
		TableSpec spec = findTableSpec(world, from);
		return spec != null ? spec.anchor : null;
	}

	/** 仅在附近 10 格内扫描标准 3×5 球台方块。 */
	public static BlockPos findStandardTable(Level world, Vec3 from) {
		if (world == null || from == null) {
			return null;
		}
		BlockPos origin = BlockPos.containing(from);
		class Nearest {
			BlockPos anchor;
			double distance = Double.MAX_VALUE;

			void accept(BlockPos pos, BlockState state) {
				double d = PingPongTableBlock.tableCenter(pos, state).distanceToSqr(from);
				if (d < distance || (d == distance && anchor != null && pos.distManhattan(origin) < anchor.distManhattan(origin))) {
					distance = d;
					anchor = pos;
				}
			}
		}
		Nearest nearest = new Nearest();
		LoadedBlocks.visit(world, origin, 10, 3, 3, state -> state.is(ModBlocks.PINGPONG_TABLE), nearest::accept);
		return nearest.anchor;
	}

	/** 给定球台方块，算出整张球台（3×5 或 19×31）台面的精确几何中心。 */
	public static Vec3 centerOf(Level world, BlockPos blockPos) {
		if (world == null || blockPos == null) {
			return Vec3.ZERO;
		}
		if (!world.hasChunkAt(blockPos)) return Vec3.atCenterOf(blockPos);
		BlockState state = world.getBlockState(blockPos);
		if (state.is(ModBlocks.PINGPONG_TABLE)) {
			return PingPongTableBlock.tableCenter(blockPos, state);
		}
		if (state.is(ModBlocks.GIANT_PINGPONG_CORE)) {
			return GiantPingPongTableBlock.centerOfTable(blockPos, state.getValue(GiantPingPongTableBlock.ALONG_X));
		}
		if (GiantPingPongTableBlock.isGiantTablePart(state) || state.is(ModBlocks.GIANT_PINGPONG_NET)) {
			BlockPos probe = state.is(ModBlocks.GIANT_PINGPONG_NET) ? blockPos.below() : blockPos;
			TableSpec spec = findGiantTableContaining(world, probe);
			if (spec != null) {
				return spec.center;
			}
		}
		return centerOf(blockPos);
	}

	/** 兼容无 World 调用的几何中心。 */
	public static Vec3 centerOf(BlockPos anchor) {
		return new Vec3(anchor.getX() + 0.5, anchor.getY() + PingPongTableBlock.TOP_Y, anchor.getZ() + 0.5);
	}

	/** 台面中心 → 玩家的水平单位向量；玩家站在台子正中时返回 Vec3d.ZERO。 */
	public static Vec3 outward(Level world, Vec3 playerPos) {
		BlockPos anchor = findTable(world, playerPos);
		if (anchor == null) {
			return Vec3.ZERO;
		}
		return outwardFrom(centerOf(world, anchor), playerPos);
	}

	/**
	 * 台面中心 → 玩家的水平单位向量。
	 * 玩家正好站在台子正中（水平距离极小）时返回 ZERO，调用方应退回「按视线」的旧逻辑。
	 */
	public static Vec3 outwardFrom(Vec3 tableCenter, Vec3 playerPos) {
		if (tableCenter == null || playerPos == null) {
			return Vec3.ZERO;
		}
		Vec3 flat = new Vec3(playerPos.x - tableCenter.x, 0.0, playerPos.z - tableCenter.z);
		if (flat.lengthSqr() < 1.0e-4) {
			return Vec3.ZERO;
		}
		return flat.normalize();
	}

	/**
	 * 计算击球点（拍面中心）的世界坐标。
	 *
	 * @param lookUnit 玩家视线单位向量
	 * @param outward  台面中心 → 玩家的水平单位向量（Vec3d.ZERO 表示附近没有球台）
	 * @param hand     当前手型
	 * @param eyePos   玩家眼睛位置
	 */
	public static Vec3 paddlePoint(Vec3 eyePos, Vec3 lookUnit, Vec3 outward, PlayerHand hand) {
		return paddlePoint(eyePos, lookUnit, outward, hand, 0.0);
	}

	/**
	 * 计算击球点（拍面中心）的世界坐标，可带引拍进度。
	 *
	 * <h3>为什么击球点会随引拍变化</h3>
	 * 现实里引拍不是"把手往后一收"这么简单：正手引拍时，前臂以**肘关节**为圆心向后下方画圆，
	 * 于是击球点同时**后移、下沉、并绕着肘划弧**；反手引拍幅度小得多，而且更偏"贴身往后带"。
	 * 这条直接决定"你引拍到什么程度，球拍就出现在哪里"，所以必须参与命中判定，
	 * 否则视觉上拍子在身后、判定却还在身前，玩家会觉得"明明够到了却没打到"。
	 *
	 * <pre>
	 * 正手：以肘为圆心、半径 0.45 格，圆弧 0° → 70°，整体后移 0.25·p、下沉 0.18·p
	 * 反手：半径 0.28 格，圆弧 0° → 40°，后移 0.12·p、下沉 0.10·p
	 * </pre>
	 *
	 * @param windUp 引拍进度 0~1（= 蓄力比例；0 表示没引拍，击球点在准备位置）
	 */
	public static Vec3 paddlePoint(Vec3 eyePos, Vec3 lookUnit, Vec3 outward, PlayerHand hand, double windUp) {
		return paddlePoint(eyePos, lookUnit, outward, hand, windUp, false);
	}

	/**
	 * 完整版：带引拍圆弧与台内伸手。
	 *
	 * @param inTable 是否处于台内（由 {@link #inTable(World, Vec3d)} 判定后传入）
	 */
	public static Vec3 paddlePoint(Vec3 eyePos, Vec3 lookUnit, Vec3 outward, PlayerHand hand, double windUp,
									boolean inTable) {
		// 侧向：水平垂直于「我 → 台子中心」方向的那根轴。
		// radial 指向玩家（背离球台），取 radial 与竖直轴的叉积得到玩家的右手方向。
		Vec3 side = outward.lengthSqr() < 1.0e-8
				? rightOfLook(lookUnit)
				: new Vec3(0.0, 1.0, 0.0).cross(outward).normalize();

		double sideSign = hand == PlayerHand.FOREHAND ? 1.0 : -1.0;
		// 没有球台时 radial 为零，退化成「拍面在视线前方」，至少不朝身后挥
		Vec3 forward = outward.lengthSqr() < 1.0e-8 ? horizontalLook(lookUnit) : outward.scale(-1.0);

		double p = Math.max(0.0, Math.min(1.0, windUp));
		double backOut;
		double drop;
		double sideOut = SIDE_OUT * sideSign;
		if (hand == PlayerHand.FOREHAND) {
			// 以肘为圆心的圆弧：角度越大，拍子越靠后越靠下；同时肘本身也往后带一点
			double angle = Math.toRadians(70.0 * p);
			backOut = ELBOW_BACK * p + FOREHAND_ARC_RADIUS * Math.sin(angle);
			drop = PADDLE_HEIGHT - FOREHAND_ARC_RADIUS * (1.0 - Math.cos(angle)) * 0.6;
			sideOut += FOREHAND_ARC_RADIUS * Math.sin(angle) * 0.35 * sideSign;  // 绕肘的侧向摆动（让动作看得出是画圈）
		} else {
			// 反手：贴身往后带，幅度小很多
			double angle = Math.toRadians(40.0 * p);
			backOut = BACKHAND_BACK * p + BACKHAND_ARC_RADIUS * Math.sin(angle);
			drop = PADDLE_HEIGHT - BACKHAND_ARC_RADIUS * (1.0 - Math.cos(angle)) * 0.5;
			sideOut -= BACKHAND_ARC_RADIUS * Math.sin(angle) * 0.15 * sideSign;
		}

		// 台内前伸：眼到台缘距离较近时，手臂向台内方向多伸出一段距离。
		double reach = inTable ? IN_TABLE_REACH : 0.0;

		return eyePos
				.add(forward.scale(FORWARD - backOut + reach))
				.add(side.scale(sideOut))
				.add(0.0, drop, 0.0);
	}

	/** 台内伸手最大量（格）：球改小后增大前伸覆盖台内近网短球 */
	public static final double IN_TABLE_REACH = 0.45;

	/** 计算空间点到球上一帧飞行线段的最近点。 */
	public static Vec3 closestPointOnSegment(Vec3 point, Vec3 segStart, Vec3 segEnd) {
		Vec3 ab = segEnd.subtract(segStart);
		double lenSq = ab.lengthSqr();
		if (lenSq < 1.0e-8) {
			return segEnd;
		}
		double t = Mth.clamp(point.subtract(segStart).dot(ab) / lenSq, 0.0, 1.0);
		return segStart.add(ab.scale(t));
	}

	/** 计算空间点到球上一帧飞行线段的最近距离（防止小球高速挥拍时在帧间穿拍而过）。 */
	public static double distToSegment(Vec3 point, Vec3 segStart, Vec3 segEnd) {
		return point.distanceTo(closestPointOnSegment(point, segStart, segEnd));
	}

	/**
	 * 计算乒乓球拍挥拍的最近击球距离；若来球轨迹最近点位于玩家水平朝向之后（{@code alongForward < behindLimit}）
	 * 返回 {@link Double#POSITIVE_INFINITY} 过滤背后盲打。
	 */
	public static double pingPongReachDistance(Vec3 eyePos, Vec3 faceForward,
											   Vec3 paddlePos, Vec3 chestCenter, Vec3 waistCenter,
											   Vec3 inTableReachPos, boolean useInTableReach,
											   Vec3 prevBallCenter, Vec3 ballCenter,
											   double behindLimit) {
		Vec3 closestPaddle = closestPointOnSegment(paddlePos, prevBallCenter, ballCenter);
		double bestDist = paddlePos.distanceTo(closestPaddle);
		Vec3 bestClosest = closestPaddle;

		Vec3 closestChest = closestPointOnSegment(chestCenter, prevBallCenter, ballCenter);
		double dChest = chestCenter.distanceTo(closestChest);
		if (dChest < bestDist) {
			bestDist = dChest;
			bestClosest = closestChest;
		}

		Vec3 closestWaist = closestPointOnSegment(waistCenter, prevBallCenter, ballCenter);
		double dWaist = waistCenter.distanceTo(closestWaist);
		if (dWaist < bestDist) {
			bestDist = dWaist;
			bestClosest = closestWaist;
		}

		if (useInTableReach && inTableReachPos != null) {
			Vec3 closestInTable = closestPointOnSegment(inTableReachPos, prevBallCenter, ballCenter);
			double dInTable = inTableReachPos.distanceTo(closestInTable);
			if (dInTable < bestDist) {
				bestDist = dInTable;
				bestClosest = closestInTable;
			}
		}

		double horizLenSq = faceForward.x * faceForward.x + faceForward.z * faceForward.z;
		if (horizLenSq > 1.0e-8) {
			double invLen = 1.0 / Math.sqrt(horizLenSq);
			double fx = faceForward.x * invLen;
			double fz = faceForward.z * invLen;
			double alongForward = (bestClosest.x - eyePos.x) * fx + (bestClosest.z - eyePos.z) * fz;
			if (alongForward < behindLimit) {
				return Double.POSITIVE_INFINITY;
			}
		}
		return bestDist;
	}

	/**
	 * 是否处于「台内」位置：玩家离最近台缘的水平距离小于 {@link #IN_TABLE_DISTANCE}。
	 *
	 * 台内搓球时身体要往台内前倾、手臂也要向球伸出去 —— 渲染层按这个标志改姿态，
	 * 命中判定也据此把击球点往前送一点。
	 */
	public static boolean inTable(Level world, Vec3 playerPos) {
		TableSpec spec = findTableSpec(world, playerPos);
		return spec != null && spec.withinReach(playerPos);
	}

	/**
	 * 出球方向：
	 * - 有球台：主要朝球台对面的那一侧（-outward），再按视线做修正 ——
	 *   这样「跟球视角」下即便视线锁在球上，打出去的球依然是朝对面半台的；
	 * - 没球台：退回原来的「按视线」，保持自由练习时的手感。
	 */
	public static Vec3 hitDirection(Vec3 lookUnit, Vec3 outward) {
		if (outward.lengthSqr() < 1.0e-8) {
			return lookUnit.normalize();
		}
		Vec3 toward = outward.scale(-1.0);
		Vec3 horizontalLook = horizontalLook(lookUnit);
		// 视线本来就在球的水平方向上，混一点保证「指向哪儿打到哪儿」的手感
		Vec3 mixed = horizontalLook.lengthSqr() < 1.0e-8
				? toward
				: toward.scale(0.60).add(horizontalLook.scale(0.40));
		return mixed.normalize();
	}

	/** 水平朝向球台中心的单位向量；正好在台子正上方时返回 ZERO。 */
	public static Vec3 towardTable(Level world, Vec3 playerPos) {
		return outward(world, playerPos).scale(-1.0);
	}

	/**
	 * 根据实时「玩家位置 + 球台位置 + 球位置」确定击球后球的水平飞行方向。
	 *
	 * <p>优先顺着「人 → 球」的相对指向并锁定对面球台目标半区，保证玩家在台前任意位置击球都能自然飞向对方球台。
	 */
	public static Vec3 hitDirection(SpatialContext ctx) {
		if (ctx == null) {
			return new Vec3(1.0, 0.0, 0.0);
		}
		if (!ctx.hasTable) {
			return ctx.hasBall && ctx.playerToBall.x * ctx.playerToBall.x + ctx.playerToBall.z * ctx.playerToBall.z > 0.04
					? horizontalLook(ctx.playerToBall).scale(0.45).add(horizontalLook(ctx.playerLook).scale(0.55)).normalize()
					: ctx.playerLook.normalize();
		}
		Vec3 axis = longAxisFor(ctx.tableAlongX, ctx.toward);
		double halfAlong = ctx.tableSpec != null ? ctx.tableSpec.halfAlong : TABLE_HALF_ALONG;
		Vec3 oppTarget = ctx.tableCenter.add(axis.scale(halfAlong * 0.56));
		Vec3 toOpp = ctx.hasBall ? horizontalLook(oppTarget.subtract(ctx.ballPos)) : axis;
		if (toOpp.lengthSqr() < 1.0e-8) {
			toOpp = axis;
		}
		Vec3 relHoriz = ctx.hasBall ? horizontalLook(ctx.playerToBall) : Vec3.ZERO;
		Vec3 lookHoriz = horizontalLook(ctx.playerLook);
		Vec3 blended = toOpp.scale(0.68);
		if (relHoriz.lengthSqr() > 1.0e-8 && relHoriz.dot(axis) > -0.25) {
			blended = blended.add(relHoriz.scale(0.18));
		}
		if (lookHoriz.lengthSqr() > 1.0e-8 && lookHoriz.dot(axis) > -0.1) {
			blended = blended.add(lookHoriz.scale(0.14));
		}
		Vec3 flat = horizontalLook(blended);
		if (flat.lengthSqr() < 1.0e-8 || flat.dot(axis) < 0.25) {
			return axis;
		}
		return flat;
	}

	/** 在对方半台随机选取一个合法落点（供 > 1 格宽松命中随机上台使用）。 */
	public static Vec3 randomTableTarget(SpatialContext ctx, RandomSource rng) {
		Vec3 axis = ctx.hasTable ? longAxisFor(ctx.tableAlongX, ctx.toward) : horizontalLook(ctx.playerLook);
		if (axis.lengthSqr() < 1.0e-8) {
			axis = new Vec3(1.0, 0.0, 0.0);
		}
		Vec3 side = axis.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		if (ctx.hasTable) {
			double halfAlong = ctx.tableSpec != null ? ctx.tableSpec.halfAlong : TABLE_HALF_ALONG;
			double halfAcross = ctx.tableSpec != null ? ctx.tableSpec.halfAcross : TABLE_HALF_ACROSS;
			double startAlong = ctx.tableSpec != null && ctx.tableSpec.isGiant ? halfAlong * 0.35 : 0.55;
			double along = startAlong + rng.nextDouble() * Math.max(0.5, halfAlong - startAlong - 0.5);
			double across = (rng.nextDouble() * 2.0 - 1.0) * Math.max(0.3, halfAcross - 0.5);
			return ctx.tableCenter.add(axis.scale(along)).add(side.scale(across));
		}
		double dist = 3.2 + rng.nextDouble() * 1.4;
		double across = (rng.nextDouble() * 2.0 - 1.0) * 0.9;
		return ctx.playerPos.add(axis.scale(dist)).add(side.scale(across));
	}

	/** 计算点到球台外接矩形的水平距离（在球台范围内返回 0）。 */
	public static double distanceOutsideTable(Vec3 tableCenter, boolean alongX, Vec3 pos) {
		return distanceOutsideTable(tableCenter, alongX, pos, TABLE_HALF_ALONG, TABLE_HALF_ACROSS);
	}

	public static double distanceOutsideTable(Vec3 tableCenter, boolean alongX, Vec3 pos,
											  double halfAlong, double halfAcross) {
		if (tableCenter == null || pos == null) {
			return 0.0;
		}
		double halfX = alongX ? halfAlong : halfAcross;
		double halfZ = alongX ? halfAcross : halfAlong;
		double dx = Math.abs(pos.x - tableCenter.x);
		double dz = Math.abs(pos.z - tableCenter.z);
		double outsideX = Math.max(0.0, dx - halfX);
		double outsideZ = Math.max(0.0, dz - halfZ);
		return Math.hypot(outsideX, outsideZ);
	}

	/**
	 * 根据击球者到球台的水平距离动态调整最大球速：
	 * 近台/中台维持原上限 0.78 不变；巨型球台按尺度放宽球速上限以确保对拉打穿全场。
	 */
	public static double effectiveMaxHitSpeed(SpatialContext ctx) {
		double base = PingPongBallEntity.MAX_HIT_SPEED;
		if (ctx == null || !ctx.hasTable) {
			return base;
		}
		if (ctx.tableSpec != null && ctx.tableSpec.isGiant) {
			double outside = ctx.tableSpec.distanceOutside(ctx.playerPos);
			return 2.15 + Mth.clamp((outside - 2.0) * 0.04, 0.0, 0.35);
		}
		double outside = distanceOutsideTable(ctx.tableCenter, ctx.tableAlongX, ctx.playerPos);
		if (outside <= 1.8) {
			return base;
		}
		return base + Mth.clamp((outside - 1.8) * 0.085, 0.0, 0.44);
	}

	/** 远台与巨型球台球速增益倍率（近/中台标准台恒为 1.0）。 */
	public static double farDistanceSpeedScale(SpatialContext ctx) {
		if (ctx == null || !ctx.hasTable) {
			return 1.0;
		}
		if (ctx.tableSpec != null && ctx.tableSpec.isGiant) {
			double outside = ctx.tableSpec.distanceOutside(ctx.playerPos);
			return 2.65 + Mth.clamp((outside - 2.0) * 0.045, 0.0, 0.35);
		}
		double outside = distanceOutsideTable(ctx.tableCenter, ctx.tableAlongX, ctx.playerPos);
		if (outside <= 1.8) {
			return 1.0;
		}
		return 1.0 + Mth.clamp((outside - 1.8) * 0.075, 0.0, 0.40);
	}

	/** 自动联合求解结果（包含最佳拍面前倾角、最佳变线侧偏、推荐击球力度）。 */
	public static final class AutoAimResult {
		public final double tilt;
		public final double sideTilt;
		public final double power;

		public AutoAimResult(double tilt, double sideTilt, double power) {
			this.tilt = tilt;
			this.sideTilt = sideTilt;
			this.power = power;
		}
	}

	/**
	 * 自动模式（#9）：根据来球位置、速度、玩家站位与球台几何，按开关联合求解「前倾角 + 力度 + 侧偏」。
	 */
	public static AutoAimResult solveAutoAim(SpatialContext ctx, StrokeType stroke,
											 double userPower, double userTilt, double userSide,
											 int strafeDir, boolean allowTilt, boolean allowSide,
											 boolean allowPower, double speedMultiplier) {
		double clampedPower = Mth.clamp(userPower, 0.0, 1.0);
		double clampedTilt = Mth.clamp(userTilt, -1.0, 1.0);
		double effectiveSide = allowSide ? Mth.clamp(strafeDir, -1.0, 1.0) : Mth.clamp(userSide, -1.0, 1.0);
		if (ctx == null || stroke == null || ctx.isServe) {
			return new AutoAimResult(clampedTilt, effectiveSide, clampedPower);
		}
		if (!allowTilt && !allowPower) {
			return new AutoAimResult(clampedTilt, effectiveSide, clampedPower);
		}

		Vec3 baseForward = hitDirection(ctx);
		Vec3 deflectedForward = deflectHorizontal(baseForward, effectiveSide);
		StrokeType.Basis basis = StrokeType.Basis.of(baseForward);
		Vec3 incomingV = ctx.hasBall ? ctx.ballVelocity : new Vec3(-0.30, -0.04, 0.0);
		Vec3 incomingSpin = ctx.hasBall ? ctx.ballSpin : Vec3.ZERO;
		double tableTopY = ctx.hasTable ? ctx.tableCenter.y : PingPongTableBlock.TOP_Y;
		double netX = ctx.distToNet;
		double farX = ctx.distToFarEdge;
		if (ctx.hasTable) {
			double[] range = oppositeTableRange(ctx, deflectedForward);
			netX = range[0];
			farX = range[1];
		}

		double diffScale = Mth.clamp(speedMultiplier, 0.55, 1.45) * farDistanceSpeedScale(ctx);
		double maxSpeed = effectiveMaxHitSpeed(ctx);
		double targetFrac = (stroke.isPush() || stroke.isChop()) ? 0.44 : 0.60;
		double targetLand = netX + (farX - netX) * targetFrac;
		double aimPitchTerm = ctx.playerLook.y < -0.99 ? 0.0
				: (-Math.toDegrees(Math.asin(Mth.clamp(ctx.playerLook.y, -1.0, 1.0))) * PingPongBallEntity.AIM_PITCH_WEIGHT);
		// ctx.ballPos 为碰撞箱中心，允许低于台面的下沉来球保留真实高度以正确拉高上台
		double ballBottomY = ctx.hasBall ? Math.max(tableTopY - 0.85, ctx.ballPos.y - 0.10) : (tableTopY + 0.23);
		boolean giant = ctx.tableSpec != null && ctx.tableSpec.isGiant;
		PingPongPhysics.PhysicsScale scale = giant ? PingPongPhysics.PhysicsScale.GIANT : PingPongPhysics.PhysicsScale.STANDARD;
		double netHeight = ctx.tableSpec != null ? ctx.tableSpec.netHeight : PingPongTableBlock.NET_HEIGHT;
		double halfAlong = ctx.tableSpec != null ? ctx.tableSpec.halfAlong : TABLE_HALF_ALONG;

		double[] powers = allowPower ? new double[]{0.26, 0.38, 0.50, 0.62, 0.74, 0.88} : new double[]{clampedPower};
		int tiltSteps = allowTilt ? 28 : 0;

		double bestTilt = clampedTilt;
		double bestPower = clampedPower;
		double bestScore = Double.MAX_VALUE;
		double fallbackTilt = clampedTilt;
		double fallbackPower = clampedPower;
		double fallbackScore = Double.MAX_VALUE;

		for (double candPower : powers) {
			double baseOutMin = stroke.isPush()
					? (0.20 + 0.16 * candPower)
					: (0.36 + 0.14 * candPower);
			double minOutSpeed = Math.min(maxSpeed, baseOutMin * (giant ? 2.5 : 1.0));
			for (int i = 0; i <= tiltSteps; i++) {
				double candidateTilt = allowTilt ? (-1.0 + i * (2.0 / tiltSteps)) : clampedTilt;
				double tiltOffset = -candidateTilt * PingPongBallEntity.PLAYER_TILT_MAX_DEGREES + aimPitchTerm;
				Vec3 normal = stroke.worldNormal(basis, tiltOffset);
				Vec3 swing = stroke.worldSwing(basis, stroke.isBackhand() ? -3.5 : 3.5);
				PingPongContact.Result res = PingPongContact.hit(
						incomingV, incomingSpin,
						scale.ballRadius(), PingPongPhysics.MASS, scale.inertia(),
						normal, swing, stroke.swingSpeed, candPower, stroke.surface);
				double tiltSpeedScale = Mth.clamp(1.0 + candidateTilt * PingPongBallEntity.TILT_SPEED_COUPLING, 0.78, 1.25);
				double speed = Mth.clamp(res.velocity().length() * tiltSpeedScale * diffScale,
						minOutSpeed * (giant ? 1.0 : Math.min(1.0, diffScale)), maxSpeed);
				double elevDeg = PingPongBallEntity.launchElevationDegrees(stroke, candidateTilt, candPower);
				double elevRad = Math.toRadians(elevDeg);
				Vec3 spin = PingPongBallEntity.adjustStrokeSpin(stroke, res.spin(), basis, candidateTilt, candPower);

				double land = simulateLanding(ballBottomY, tableTopY, speed, elevRad, spin, deflectedForward,
						netX, farX, netHeight, halfAlong, scale, giant, true);
				if (!Double.isNaN(land)) {
					double score = Math.abs(land - targetLand) + Math.abs(candidateTilt) * 0.04;
					if (elevDeg > 28.0) {
						score += (elevDeg - 28.0) * 0.08;
					}
					if (allowPower) {
						score += Math.abs(candPower - clampedPower) * 0.08;
					}
					if (score < bestScore) {
						bestScore = score;
						bestTilt = candidateTilt;
						bestPower = candPower;
					}
				} else {
					double anyLand = simulateLanding(ballBottomY, tableTopY, speed, elevRad, spin, deflectedForward,
							netX, farX, netHeight, halfAlong, scale, giant, false);
					if (!Double.isNaN(anyLand)) {
						double score = Math.abs(anyLand - targetLand);
						if (score < fallbackScore) {
							fallbackScore = score;
							fallbackTilt = candidateTilt;
							fallbackPower = candPower;
						}
					}
				}
			}
		}
		return bestScore < Double.MAX_VALUE
				? new AutoAimResult(bestTilt, effectiveSide, bestPower)
				: new AutoAimResult(fallbackTilt, effectiveSide, fallbackPower);
	}

	private static Vec3 deflectHorizontal(Vec3 forward, double side) {
		Vec3 flat = horizontalLook(forward);
		if (flat.lengthSqr() < 1.0e-8) {
			return new Vec3(1.0, 0.0, 0.0);
		}
		double deflectDegrees = Mth.clamp(side, -1.0, 1.0) * PingPongBallEntity.PLAYER_SIDE_MAX_DEGREES;
		if (Math.abs(deflectDegrees) < 1.0e-4) {
			return flat;
		}
		double rad = Math.toRadians(deflectDegrees);
		return new Vec3(
				flat.x * Math.cos(rad) - flat.z * Math.sin(rad),
				0.0,
				flat.x * Math.sin(rad) + flat.z * Math.cos(rad)).normalize();
	}

	/**
	 * 自动模式：击球前预判并求解最适合稳健过网并落到对方半台的最佳拍面前倾角 {@code tilt ∈ [-1, 1]}。
	 */
	public static double solveAutoTilt(SpatialContext ctx, StrokeType stroke, double power) {
		return solveAutoTilt(ctx, stroke, power, 1.0);
	}

	/**
	 * 自动模式：按指定球速倍率预判并求解最适合稳健过网并落到对方半台的最佳拍面前倾角 {@code tilt ∈ [-1, 1]}。
	 */
	public static double solveAutoTilt(SpatialContext ctx, StrokeType stroke, double power, double speedMultiplier) {
		return solveAutoAim(ctx, stroke, power, 0.0, 0.0, 0, true, false, false, speedMultiplier).tilt;
	}

	private static double simulateLanding(double contactY, double tableTopY, double speed, double elevRad, Vec3 spin,
											Vec3 forward, double netX, double farX,
											double netHeight, double halfAlong, PingPongPhysics.PhysicsScale scale,
											boolean isGiant, boolean strictBounds) {
		PingPongPhysics.PhysicsScale sc = scale != null ? scale : PingPongPhysics.PhysicsScale.STANDARD;
		double vx = speed * Math.cos(elevRad);
		double vy = speed * Math.sin(elevRad);
		Vec3 flat = horizontalLook(forward);
		Vec3 topAxis = new Vec3(0.0, 1.0, 0.0).cross(flat).normalize();
		double backspinRate = -spin.dot(topAxis);
		double startX = PingPongBallEntity.PADDLE_HIT_NUDGE * Math.cos(elevRad);
		double x = startX;
		double y = contactY + PingPongBallEntity.PADDLE_HIT_NUDGE * Math.sin(elevRad) + PingPongBallEntity.PADDLE_HIT_LIFT;
		double netTop = tableTopY + netHeight;
		double netFrontX = Math.max(x + 0.01, netX - 0.15);
		double netBackX = Math.max(netFrontX + 0.01, netX + 0.04);
		double ownEndX = netX > halfAlong + 0.25 ? Math.max(startX + 0.14, netX - halfAlong - 0.10) : Double.NaN;
		double maxApexY = Math.max(contactY + (isGiant ? 2.5 : 0.28), tableTopY + (isGiant ? (strictBounds ? 4.2 : 5.5) : (strictBounds ? 0.90 : 1.15)));
		boolean checkedFront = false;
		boolean crossedNet = false;
		double reqNetClear = isGiant ? (strictBounds ? 0.20 : 0.06) : (strictBounds ? 0.10 : 0.03);
		for (int t = 0; t < 240; t++) {
			double prevX = x;
			double prevY = y;
			double mx = sc.magnusCoefficient() * (-backspinRate * vy);
			double my = sc.magnusCoefficient() * (backspinRate * vx);
			vx += mx;
			vy += -sc.gravity() + my;
			double spd = Math.hypot(vx, vy);
			double drag = Mth.clamp(1.0 - (sc.dragLinear() + sc.dragQuadratic() * spd), 0.75, 1.0);
			vx *= drag;
			vy *= drag;
			backspinRate *= sc.spinDecay();
			x += vx;
			y += vy;
			if (y > maxApexY) {
				return Double.NaN;
			}
			if (strictBounds && !Double.isNaN(ownEndX) && x >= ownEndX && x < netFrontX && y <= tableTopY + 0.01) {
				return Double.NaN;
			}
			if (!checkedFront && x >= netFrontX) {
				double frac = Math.abs(x - prevX) > 1.0e-6 ? Mth.clamp((netFrontX - prevX) / (x - prevX), 0.0, 1.0) : 1.0;
				double yFront = Mth.lerp(frac, prevY, y);
				if (yFront <= netTop + reqNetClear) {
					return Double.NaN;
				}
				checkedFront = true;
			}
			if (!crossedNet && x >= netBackX) {
				double frac = Math.abs(x - prevX) > 1.0e-6 ? Mth.clamp((netBackX - prevX) / (x - prevX), 0.0, 1.0) : 1.0;
				double yBack = Mth.lerp(frac, prevY, y);
				if (yBack <= netTop + reqNetClear) {
					return Double.NaN;
				}
				crossedNet = true;
			}
			if (crossedNet && y <= tableTopY && vy < 0.0) {
				if (!strictBounds) {
					return x;
				}
				double margin = isGiant ? 0.45 : 0.12;
				return (x > netX + margin && x < farX - margin) ? x : Double.NaN;
			}
			if (y < tableTopY - 2.5 || (strictBounds && x > farX + (isGiant ? 2.5 : 1.0))) {
				return Double.NaN;
			}
		}
		return Double.NaN;
	}

	/**
	 * 自动模式判断正反手：结合球台主轴方向与来球速度落点预判，提前在身前分出正反手。
	 *
	 * <p>当来球朝己方飞来时，按到达击球平面前的预判位置计算左右偏移（避免球还在对半台对角线时
	 * 迟迟不换手）；己方刚击出且飞向对半台的远去球则保持当前手型直到对手回球。</p>
	 */
	public static PlayerHand detectAutoHand(Level world, LivingEntity player, PlayerHand current) {
		PlayerHand fallback = current != null ? current : PlayerHand.FOREHAND;
		if (world == null || player == null) {
			return fallback;
		}
		TableSpec spec = findTableSpec(world, player.position());
		Vec3 toward;
		boolean giantArena = spec != null && spec.isGiant;
		if (spec != null) {
			Vec3 tableCenter = spec.center;
			Vec3 outwardDir = outwardFrom(tableCenter, player.position());
			Vec3 toTable = outwardDir.lengthSqr() < 1.0e-8
					? horizontalLook(player.getViewVector(1.0F))
					: outwardDir.scale(-1.0);
			Vec3 longAxis = longAxisFor(spec.alongX, toTable);
			Vec3 sideAxis = longAxis.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
			Vec3 relTable = player.position().subtract(tableCenter);
			toward = Math.abs(relTable.dot(longAxis)) >= Math.abs(relTable.dot(sideAxis)) * 0.85
					? longAxis
					: toTable;
		} else {
			toward = horizontalLook(player.getViewVector(1.0F));
		}
		if (toward.lengthSqr() < 1.0e-8) {
			return fallback;
		}
		Vec3 right = toward.cross(new Vec3(0.0, 1.0, 0.0));
		if (right.lengthSqr() < 1.0e-8) {
			return fallback;
		}
		right = right.normalize();
		if (player.getMainArm() == HumanoidArm.LEFT) {
			right = right.scale(-1.0);
		}

		PingPongBallEntity best = findPrimaryBall(world, player, toward, giantArena);
		if (best == null) {
			return fallback;
		}

		Vec3 ballPos = best.position();
		Vec3 vel = best.getDeltaMovement();
		Vec3 hitPlane = player.position().add(toward.scale(FORWARD));
		double distToHitPlane = hitPlane.subtract(ballPos).dot(toward.scale(-1.0));
		double approachSpeed = -vel.dot(toward);
		Vec3 refPos = ballPos;
		if (approachSpeed > 0.04 && distToHitPlane > 0.0) {
			double tAhead = Mth.clamp(distToHitPlane / approachSpeed, 0.0, 8.0);
			refPos = ballPos.add(vel.x * tAhead, 0.0, vel.z * tAhead);
		} else if (approachSpeed < -0.10 && distToHitPlane > 1.2) {
			return fallback;
		}

		double lateral = refPos.subtract(player.position()).dot(right);
		final double hysteresis = 0.05;
		if (current == PlayerHand.BACKHAND) {
			return lateral > AUTO_HAND_SHIFT + hysteresis ? PlayerHand.FOREHAND : PlayerHand.BACKHAND;
		}
		return lateral < AUTO_HAND_SHIFT - hysteresis ? PlayerHand.BACKHAND : PlayerHand.FOREHAND;
	}

	private static Vec3 horizontalLook(Vec3 look) {
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		return flat.lengthSqr() < 1.0e-6 ? Vec3.ZERO : flat.normalize();
	}

	private static Vec3 rightOfLook(Vec3 look) {
		Vec3 flat = horizontalLook(look);
		if (flat == Vec3.ZERO) {
			return new Vec3(1.0, 0.0, 0.0);
		}
		// 右方向 = 前向 × 上方向（右手系）
		return flat.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
	}
}
