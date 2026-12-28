package io.github.hiroaaaa.ballsports.sport.baseball.entity;

import org.joml.Vector3fc;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.damagesource.DamageSource;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.core.UUIDUtil;
import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BattingServer;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballHitResult;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Flight;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.Surface;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPitchType;
import io.github.hiroaaaa.ballsports.core.match.MaidSpeech;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Game;
import io.github.hiroaaaa.ballsports.core.match.MaidVoiceRules.Line;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballHomeRunBoardBlock;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlockEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.PracticeActors;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.BlockTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import org.joml.Vector3f;
import java.util.UUID;

public final class BaseballEntity extends Entity {
	private static final EntityDataAccessor<Float> WX = SynchedEntityData.defineId(BaseballEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> WY = SynchedEntityData.defineId(BaseballEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> WZ = SynchedEntityData.defineId(BaseballEntity.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> GUIDE = SynchedEntityData.defineId(BaseballEntity.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<BlockPos> SOURCE = SynchedEntityData.defineId(BaseballEntity.class, EntityDataSerializers.BLOCK_POS);
	private static final EntityDataAccessor<Vector3fc> OFFSET = SynchedEntityData.defineId(BaseballEntity.class, EntityDataSerializers.VECTOR3);
	private static final EntityDataAccessor<Vector3fc> VELOCITY = SynchedEntityData.defineId(BaseballEntity.class, EntityDataSerializers.VECTOR3);
	private static final EntityDataAccessor<Vector3fc> SPIN = SynchedEntityData.defineId(BaseballEntity.class, EntityDataSerializers.VECTOR3);
	private Flight flight = new Flight(BaseballPhysics.ZERO, BaseballPhysics.ZERO);
	private boolean recoverable;
	private int lifetime;
	private UUID batter, pitcher;
	private double launch;
	private boolean practice, counted;
	private BaseballPitchingMachineBlockEntity machine;
	private Practice.Round session;
	private long advanced = -1;
	private Vec3 origin;
	private Vec3 target;
	private double phase;

	public BaseballEntity(EntityType<? extends BaseballEntity> type, Level world) {
		super(type, world);
	}

	// Vanilla scales culling distance by the 18 cm hitbox, shorter than the pitching lane.
	@Override
	public boolean shouldRenderAtSqrDistance(double squaredDistance) {
		return squaredDistance < 160 * 160;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(WX, 0F).define(WY, 0F).define(WZ, 0F);
		builder.define(GUIDE, -1).define(SOURCE, BlockPos.ZERO).define(OFFSET, new Vector3f())
				.define(VELOCITY, new Vector3f()).define(SPIN, new Vector3f());
	}

	private static V vector(Vec3 v) { return new V(v.x, v.y, v.z); }
	private static Vec3 vec(V v) { return new Vec3(v.x, v.y, v.z); }

	public Vec3 spin() {
		return new Vec3(entityData.get(WX), entityData.get(WY), entityData.get(WZ));
	}

	public double phase(float partial) {
		return phase + partial * spin().length() / 20;
	}

	private void syncMotion() {
		setDeltaMovement(vec(flight.velocity).scale(0.05));
		entityData.set(WX, (float) flight.spin.x);
		entityData.set(WY, (float) flight.spin.y);
		entityData.set(WZ, (float) flight.spin.z);
	}

	public void pitch(Player player, BaseballPitchType type, int ticks) {
		setPos(player.getEyePosition().add(0, -0.19, 0));
		pitcher = player.getUUID();
		recoverable = !player.isCreative();
		flight = BaseballPhysics.pitch(type, ticks, vector(player.getViewVector(1)));
		syncMotion();
	}

	public Flight flight() { return flight; }
	public boolean advancedThisTick() { return advanced == level().getGameTime(); }

	public int guideId() { return entityData.get(GUIDE); }

	public boolean intendedFor(LivingEntity actor) {
		return guideId() < 0 || guideId() == actor.getId();
	}

	public Vec3 releasePoint() {
		Vector3fc offset = entityData.get(OFFSET);
		return Vec3.atLowerCornerOf(entityData.get(SOURCE)).add(offset.x(), offset.y(), offset.z());
	}

	public Flight releaseFlight() {
		Vector3fc v = entityData.get(VELOCITY), w = entityData.get(SPIN);
		return new Flight(new V(v.x(),v.y(),v.z()), new V(w.x(),w.y(),w.z()));
	}

	public static boolean fire(ServerLevel world, Vec3 start, Vec3 goal, BaseballPitchType type,
			double speed, LivingEntity pitcher) {
		return fire(world, start, goal, type, speed, pitcher, null);
	}

	public static boolean fire(ServerLevel world, Vec3 start, Vec3 goal, BaseballPitchType type,
			double speed, LivingEntity pitcher, LivingEntity target) {
		Flight release = Practice.aim(vector(goal.subtract(start)), type, speed, false);
		return release != null && spawn(world,start,release,pitcher,null,null,target == null ? -1 : target.getId()) != null;
	}

	public static BaseballEntity firePrepared(ServerLevel world, Practice.Pitch pitch,
			BaseballPitchingMachineBlockEntity machine, Practice.Round session) {
		return spawn(world,vec(pitch.start),pitch.flight,null,machine,session,machine.batterId());
	}

	private static BaseballEntity spawn(ServerLevel world, Vec3 start, Flight release, LivingEntity pitcher,
			BaseballPitchingMachineBlockEntity machine, Practice.Round session, int targetId) {
		BaseballEntity ball = new BaseballEntity(Baseball.ENTITY, world);
		ball.setPos(start.add(0,-0.09,0));
		ball.flight = release;
		ball.practice = machine != null;
		ball.recoverable = pitcher != null;
		if (targetId >= 0) {
			BlockPos source = machine != null ? machine.getBlockPos() : BlockPos.containing(start);
			ball.entityData.set(SOURCE, source);
			ball.entityData.set(OFFSET, start.subtract(Vec3.atLowerCornerOf(source)).toVector3f());
			ball.entityData.set(VELOCITY, vec(release.velocity).toVector3f());
			ball.entityData.set(SPIN, vec(release.spin).toVector3f());
			ball.entityData.set(GUIDE, targetId);
		}
		ball.pitcher = pitcher == null ? null : pitcher.getUUID();
		ball.machine = machine;
		ball.session = session;
		ball.syncMotion();
		if (!LoadedArea.loaded(world, ball.getBoundingBox()) || !world.addFreshEntity(ball)) return null;
		ball.playSound(Baseball.THROW, 1.5F, 1);
		return ball;
	}

	public void applyHit(LivingEntity hitter, BaseballHitResult hit, Vec3 forward) {
		if (level().isClientSide() || hit.kind == BaseballHitResult.Kind.SWING_MISS) return;
		entityData.set(GUIDE, -1);
		flight = hit.flight(vector(forward));
		syncMotion();
		batter = hitter.getUUID();
		launch = hit.launchAngle;
		boolean sweet = hit.kind == BaseballHitResult.Kind.HOME_RUN;
		if (hit.kind != BaseballHitResult.Kind.FOUL && !counted) {
			counted = true;
			if (machine != null) machine.score(session, false);
			if (!sweet && !(hitter instanceof Player) && hit.kind == BaseballHitResult.Kind.LINE_DRIVE) {
				java.util.List<UUID> participants = pitcher == null
						? java.util.Collections.emptyList()
						: java.util.Collections.singletonList(pitcher);
				MaidSpeech.say((ServerLevel) level(), hitter.blockPosition(), Game.BASEBALL, hitter, Line.HAPPY, false, null, participants);
			}
		}
		origin = position();
		playSound(Baseball.CRACK, sweet ? 1.2F : 0.75F, sweet ? 1.12F : 0.82F);
		((ServerLevel) level()).sendParticles(ParticleTypes.CRIT, getX(), getY()+0.09, getZ(), 8, 0.08, 0.08, 0.08, 0.12);
	}

	private final InterpolationHandler tracking = new InterpolationHandler(this) {
		@Override
		public void interpolateTo(Vec3 target, float yaw, float pitch) {
			receivePosition(target, yaw, pitch);
		}
	};

	@Override
	public InterpolationHandler getInterpolation() {
		return tracking;
	}

	private void receivePosition(Vec3 incoming, float yaw, float pitch) {
		target = incoming;
	}

	@Override
	public void tick() {
		if (!level().isClientSide() && !level().hasChunkAt(blockPosition())) return;
		super.tick();
		if (level().isClientSide()) {
			phase += spin().length() / 20;
			if (target != null) setPos(position().lerp(target, 0.86));
			return;
		}
		if (++lifetime > 1200) {
			discard();
			return;
		}
		ServerLevel world = (ServerLevel) level();
		advanced = world.getGameTime();
		for (int i = 0; i < BaseballPhysics.STEPS; i++) {
			Vec3 start = position();
			flight = flight.step();
			Vec3 delta = vec(flight.velocity).scale(BaseballPhysics.DT);
			move(MoverType.SELF, delta);
			Vec3 actual = position().subtract(start);
			Vec3 center = start.add(0, 0.09, 0);
			if (BattingServer.contact(this, center, actual, i, flight)
					|| PracticeActors.contact(this, center, actual, i, flight)) continue;
			if (batter != null && distance() >= 110) announce(world, false);
			if (catchBall(world, center, actual)) return;
			if (batter != null || flight.velocity.length() > 30 && i % 2 == 0) {
				world.sendParticles(batter != null ? ParticleTypes.END_ROD : ParticleTypes.CRIT,
						getX(), getY() + 0.09, getZ(), 1, 0, 0, 0, 0);
			}
			if (Math.abs(delta.x - actual.x) > 1e-7) bounce(new V(-Math.signum(delta.x), 0, 0));
			if (Math.abs(delta.z - actual.z) > 1e-7) bounce(new V(0, 0, -Math.signum(delta.z)));
			if (Math.abs(delta.y - actual.y) > 1e-7) {
				bounce(new V(0, -Math.signum(delta.y), 0));
				if (delta.y < 0) {
					if (flight.velocity.length() < 0.1) {
						if (recoverable) spawnAtLocation(world, Baseball.BALL);
						discard();
						return;
					}
				}
			}
		}
		syncMotion();
	}

	private void bounce(V normal) {
		entityData.set(GUIDE, -1);
		BlockPos pos = BlockPos.containing(position().add(0, 0.09, 0).subtract(vec(normal).scale(0.091)));
		BlockState block = LoadedBlocks.stateOrAir(level(), pos);
		if (batter != null) {
			boolean board = block.is(Baseball.BOARD);
			if (board) BaseballHomeRunBoardBlock.flash((ServerLevel) level(), pos);
			announce((ServerLevel) level(), board);
			batter = null;
		}
		Surface surface = block.is(Blocks.GRASS_BLOCK) ? Surface.GRASS
				: block.is(BlockTags.DIRT) ? Surface.DIRT : Surface.HARD;
		flight = flight.collide(normal, surface);
	}

	private boolean catchBall(ServerLevel world, Vec3 start, Vec3 delta) {
		for (Player player : world.players()) {
			if (BattingServer.active(player) || player.isSpectator() || !player.isAlive() || player.distanceToSqr(this) > 16) continue;
			InteractionHand hand = player.getMainHandItem().is(Baseball.GLOVE) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
			if (!BaseballPhysics.canCatch(player.getItemInHand(hand).is(Baseball.GLOVE),
					vector(start.subtract(player.getEyePosition())), vector(delta), vector(player.getViewVector(1)))
					|| !player.hasLineOfSight(this)) continue;
			player.swing(hand, true);
			playSound(Baseball.CATCH, 1, 1);
			InteractionHand free = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
			ItemStack caught = new ItemStack(Baseball.BALL);
			if (practice) {
				announce(world, false);
				discard();
				return true;
			}
			if (player.getItemInHand(free).isEmpty()) {
				player.setItemInHand(free, caught);
			} else if (recoverable || !player.isCreative() || !player.getInventory().contains(caught)) {
				player.getInventory().placeItemBackInInventory(caught);
			}
			announce(world, false);
			discard();
			return true;
		}
		return false;
	}

	private double distance() {
		return Math.hypot(getX()-origin.x, getZ()-origin.z);
	}

	private void announce(ServerLevel world, boolean board) {
		if (batter == null || !Practice.homer(true, true, board, distance(), launch)) return;
		long distance = Math.round(distance());
		if (machine != null) {
			if (!counted) machine.score(session, false);
			machine.score(session, true);
			machine = null;
		}
		world.sendParticles(ParticleTypes.FIREWORK, getX(), getY(), getZ(), 52, 0.6, 0.6, 0.6, 0.18);
		world.playSound(null, origin.x, origin.y, origin.z, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.68F, 1.08F);
		java.util.List<UUID> baseballParticipants = new java.util.ArrayList<UUID>();
		if (batter != null) baseballParticipants.add(batter);
		if (pitcher != null) baseballParticipants.add(pitcher);
		Entity hitter = world.getEntity(batter);
		if (hitter != null && !(hitter instanceof Player))
			MaidSpeech.say(world, BlockPos.containing(origin), Game.BASEBALL, hitter, Line.HAPPY, true, null, baseballParticipants);
		Entity thrower = pitcher == null ? null : world.getEntity(pitcher);
		if (thrower != null) MaidSpeech.say(world, BlockPos.containing(origin), Game.BASEBALL, thrower, Line.LOSE, true, null, baseballParticipants);
		for (Player player : world.players()) {
			if (player.getUUID().equals(batter) || player.distanceToSqr(origin) < 4096) {
				player.sendOverlayMessage(Component.translatable("baseball.ballsports.home_run", distance).withStyle(net.minecraft.ChatFormatting.GOLD));
			}
		}
		batter = null;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		CompoundTag nbt = new CompoundTag();
		nbt.putBoolean("Practice", practice);
		nbt.putDouble("Launch", launch);
		nbt.putBoolean("Recoverable", recoverable);
		nbt.putInt("Lifetime", lifetime);
		nbt.putDouble("SpinX", flight.spin.x);
		nbt.putDouble("SpinY", flight.spin.y);
		nbt.putDouble("SpinZ", flight.spin.z);
		if (batter != null) {
			nbt.store("Batter", UUIDUtil.CODEC, batter);
			nbt.putDouble("OriginX", origin.x);
			nbt.putDouble("OriginY", origin.y);
			nbt.putDouble("OriginZ", origin.z);
		}
		GameData.write(output, nbt);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		CompoundTag nbt = GameData.read(input);
		practice = nbt.getBooleanOr("Practice", false);
		launch = nbt.getDoubleOr("Launch", 0.0);
		recoverable = nbt.getBooleanOr("Recoverable", false);
		lifetime = nbt.getIntOr("Lifetime", 0);
		flight = new Flight(vector(getDeltaMovement()).scale(20),
				new V(nbt.getDoubleOr("SpinX", 0.0), nbt.getDoubleOr("SpinY", 0.0), nbt.getDoubleOr("SpinZ", 0.0)));
		if (nbt.read("Batter", UUIDUtil.CODEC).isPresent()) {
			batter = nbt.read("Batter", UUIDUtil.CODEC).orElse(null);
			origin = new Vec3(nbt.getDoubleOr("OriginX", 0.0), nbt.contains("OriginY") ? nbt.getDoubleOr("OriginY", 0.0) : getY(), nbt.getDoubleOr("OriginZ", 0.0));
		}
		syncMotion();
	}

	@Override
	public boolean hurtServer(ServerLevel world, DamageSource source, float amount) {
		return false;
	}
}
