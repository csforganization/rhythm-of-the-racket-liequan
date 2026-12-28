package io.github.hiroaaaa.ballsports.sport.baseball;

import io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig;
import io.github.hiroaaaa.ballsports.core.util.GameData;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPhysics.V;
import io.github.hiroaaaa.ballsports.sport.baseball.core.BaseballPitchType;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Practice;
import io.github.hiroaaaa.ballsports.sport.baseball.entity.BaseballEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

public final class BaseballPitchingMachineBlockEntity extends BlockEntity {
	public static final Identifier OPEN = BallSportsMod.id("pitch_open"), CONFIG = BallSportsMod.id("pitch_config");
	public static final Identifier PREVIEW = BallSportsMod.id("pitch_preview");
	public static final int[] OPTIONS = {4, 5, 3, 4};
	private static final Set<BaseballPitchingMachineBlockEntity> LOADED = Collections.newSetFromMap(new WeakHashMap<>());
	private int[] settings = {1, 0, 0, 1};
	private Practice.Round round;
	private int light;
	private LivingEntity batter;
	private ServerPlayer viewer;
	private BaseballEntity launched;

	public BaseballPitchingMachineBlockEntity(BlockPos pos, BlockState state) {
		super(Baseball.MACHINE_TYPE, pos, state);
	}

	public static void register() {
		BallSportsServices.PLATFORM.registerC2S(CONFIG, (server, player, buf) -> {
			BlockPos pos = buf.readBlockPos();
			int[] options = buf.readVarIntArray(4);
			boolean run = buf.readBoolean();
			if (!valid(options)) return null;
			return () -> {
				if (player.isSpectator() || !player.mayBuild() || player.distanceToSqr(Vec3.atCenterOf(pos)) > 36
						|| !player.level().hasChunkAt(pos) || !player.level().mayInteract(player, pos)) return;
				BlockEntity be = player.level().getBlockEntity(pos);
				if (be instanceof BaseballPitchingMachineBlockEntity && BallSportsServerConfig.isBlockEnabled(be.getBlockState())) {
					BaseballPitchingMachineBlockEntity machine = (BaseballPitchingMachineBlockEntity) be;
					machine.settings = options;
					machine.arm(run);
				}
			};
		});
	}

	private static boolean valid(int[] values) {
		if (values.length != OPTIONS.length) return false;
		for (int i = 0; i < values.length; i++) if (values[i] < 0 || values[i] >= OPTIONS[i]) return false;
		return true;
	}

	void open(ServerPlayer player) {
		BallSportsServices.PLATFORM.sendToPlayer(player, OPEN, buf -> {
			buf.writeBlockPos(worldPosition);
			buf.writeVarIntArray(settings);
			buf.writeBoolean(round != null);
		});
	}

	private void clearPreview() {
		if (round != null) round.cancel();
		if (viewer != null && !viewer.isRemoved()) {
			BallSportsServices.PLATFORM.sendToPlayer(viewer, PREVIEW, buf -> {
				buf.writeBlockPos(worldPosition);
				buf.writeVarInt(0);
			});
		}
		viewer = null;
		launched = null;
	}

	@Override
	public void setRemoved() {
		clearPreview();
		super.setRemoved();
	}

	public void arm(boolean run) {
		clearPreview();
		round = run ? new Practice.Round() : null;
		batter = null;
		light = 0;
		setChanged();
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		CompoundTag nbt = new CompoundTag();
		nbt.putIntArray("Settings", settings);
		nbt.putBoolean("Armed", round != null);
		if (round != null) {
			nbt.putInt("Pitches", round.pitches);
			nbt.putInt("Hits", round.hits);
			nbt.putInt("Homers", round.homers);
		}
		GameData.write(output, nbt);
	}

	@Override
	public void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		CompoundTag nbt = GameData.read(input);
		clearPreview();
		batter = null;
		int[] options = nbt.getIntArray("Settings").orElseGet(() -> new int[0]);
		if (valid(options)) settings = options;
		round = nbt.getBooleanOr("Armed", false) ? new Practice.Round() : null;
		if (round != null) {
			round.pitches = nbt.getIntOr("Pitches", 0);
			round.hits = nbt.getIntOr("Hits", 0);
			round.homers = nbt.getIntOr("Homers", 0);
		}
	}

	public int batterId() { return batter == null ? -1 : batter.getId(); }
	public boolean isArmed() { return round != null; }

	public Direction facing() { return getBlockState().getValue(BlockStateProperties.HORIZONTAL_FACING); }

	public Vec3 plate() {
		return Vec3.atBottomCenterOf(worldPosition.relative(facing(), Practice.MACHINE));
	}

	void hint(ServerPlayer player, Vec3 forward) {
		if (round == null || player.distanceToSqr(plate()) >= 4) return;
		if (forward.dot(facing().getUnitVec3()) > -0.5) {
			player.sendOverlayMessage(Component.translatable("baseball.ballsports.face_machine"));
		} else if (batter != null && batter != player) {
			player.sendOverlayMessage(Component.translatable("baseball.ballsports.wait_turn"));
		}
	}

	public static BaseballPitchingMachineBlockEntity nearest(Level world, Vec3 feet) {
		BaseballPitchingMachineBlockEntity best = null;
		double range = 12*12;
		for (BaseballPitchingMachineBlockEntity m : LOADED) {
			if (m.isRemoved() || m.level != world || !world.hasChunkAt(m.worldPosition)) continue;
			double distance = m.plate().distanceToSqr(feet);
			if (distance < range) {
				range = distance;
				best = m;
			}
		}
		return best;
	}

	static void tick(Level world, BlockPos pos, BlockState state, BaseballPitchingMachineBlockEntity machine) {
		if (!world.hasChunkAt(pos)) return;
		LOADED.add(machine);
		if (machine.round != null) {
			if (BallSportsServerConfig.isBlockEnabled(state) && BallSportsServerConfig.isItemEnabled(Baseball.BALL))
				machine.advance((ServerLevel) world);
			else machine.arm(false);
		}
		boolean lit = machine.light > 0;
		if (lit) machine.light--;
		if (state.getValue(BlockStateProperties.LIT) != lit) world.setBlock(pos, state.setValue(BlockStateProperties.LIT, lit), Block.UPDATE_CLIENTS);
	}

	private static V vector(Vec3 p) { return new V(p.x,p.y,p.z); }

	private void prepare(ServerLevel server, Vec3 out) {
		int tier = settings[0];
		V spread = Practice.scatter(server.getRandom().nextDouble()*2-1, server.getRandom().nextDouble()*2-1, tier);
		Vec3 start = Vec3.atBottomCenterOf(worldPosition).add(out.scale(0.68)).add(0,0.72,0);
		Vec3 forward = PracticeActors.forward(batter);
		Vec3 across = forward.cross(new Vec3(0,1,0));
		Vec3 goal = PracticeActors.zone(batter).add(across.scale(spread.x)).add(0,spread.y,0);
		int type = settings[1] == 4 ? server.getRandom().nextInt(4) : settings[1];
		Vec3 origin = start.subtract(batter.position());
		Practice.Pitch plan = round.prepare(vector(start),vector(goal),BaseballPitchType.values()[type],
				tier,vector(forward).scale(-1),origin.dot(forward)-Batting.PLATE);
		if (plan == null || !(batter instanceof ServerPlayer)) return;
		viewer = (ServerPlayer) batter;
		// Preserve double precision and the exact plate-plane intersection through release.
		BallSportsServices.PLATFORM.sendToPlayer(viewer, PREVIEW, buf -> {
			buf.writeBlockPos(worldPosition);
			buf.writeVarInt(plan.samples.size());
			for (V point : plan.samples) {
				buf.writeDouble(origin.x+point.x);
				buf.writeDouble(origin.y+point.y);
				buf.writeDouble(origin.z+point.z);
			}
		});
	}

	private void advance(ServerLevel server) {
		Vec3 plate = plate();
		Vec3 out = facing().getUnitVec3();
		LivingEntity ready = PracticeActors.ready(server, plate, out, batter);
		if (ready != null && batter == null) batter = ready;
		boolean present = ready != null && ready == batter;
		if (!present || launched != null && (!launched.isAlive() || launched.guideId() < 0
				|| launched.position().subtract(batter.position()).dot(PracticeActors.forward(batter)) <= Batting.PLATE)) {
			clearPreview();
		}
		int limit = Practice.LIMITS[settings[2]];
		Practice.Round.Event event = round.advance(present, limit, Practice.INTERVALS[settings[3]]);
		if (!present && (limit == 0 || round.pitches < limit)) batter = null;
		if (event == Practice.Round.Event.BEEP) {
			if (!round.prepared()) prepare(server,out);
			light = 5;
			server.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.BLOCKS, 1.6F, 1.55F);
		} else if (event == Practice.Round.Event.FIRE) {
			Practice.Pitch plan = round.take();
			if (plan != null) launched = BaseballEntity.firePrepared(server,plan,this,round);
			if (launched == null) {
				round.pitches--;
				clearPreview();
			}
			light = 3;
			setChanged();
		} else if (event == Practice.Round.Event.END) {
			for (Player p : server.players()) {
				if (p.distanceToSqr(plate) < 900) p.sendSystemMessage(Component.translatable("baseball.ballsports.round",
						round.pitches, round.hits, round.homers));
			}
			arm(false);
		}
	}

	public void score(Practice.Round session, boolean homer) {
		if (session == null || session != round || isRemoved()) return;
		if (homer) round.homers++;
		else round.hits++;
		setChanged();
	}
}
