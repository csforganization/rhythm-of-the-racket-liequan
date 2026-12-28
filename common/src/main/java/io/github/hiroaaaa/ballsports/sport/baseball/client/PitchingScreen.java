package io.github.hiroaaaa.ballsports.sport.baseball.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.BaseballPitchingMachineBlockEntity;
import io.github.hiroaaaa.ballsports.sport.baseball.core.Batting;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.client.BallSportsSettingsScreen;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;

public final class PitchingScreen extends Screen {
	private static final String PREFIX = "baseball.ballsports.";
	private static final String[] TYPES = {"fastball","curveball","slider","changeup","mixed"};
	private final Screen parent;
	private final BlockPos pos;
	private final int[] options;
	private final boolean running;

	public PitchingScreen(Screen parent) {
		super(Component.translatable("gui.ballsports.settings.sport_entry.baseball"));
		this.parent = parent;
		this.pos = null;
		this.options = null;
		this.running = false;
	}

	private PitchingScreen(BlockPos pos, int[] options, boolean running) {
		super(Component.translatable("block.ballsports.pitching_machine"));
		this.parent = null;
		this.pos = pos;
		this.options = options;
		this.running = running;
	}

	private static final Batting.MachineRequest REQUEST = new Batting.MachineRequest();

	static boolean request(Minecraft mc) {
		cancelRequest();
		if (!(mc.hitResult instanceof BlockHitResult) || mc.hitResult.getType() != HitResult.Type.BLOCK) return false;
		BlockPos target = ((BlockHitResult) mc.hitResult).getBlockPos();
		if (!LoadedBlocks.stateOrAir(mc.level, target).is(Baseball.MACHINE)) return false;
		REQUEST.begin(target.asLong(), mc.level.getGameTime());
		return true;
	}

	public static void cancelRequest() { REQUEST.cancel(); }

	public static void register() {
		BallSportsSettingsScreen.setBaseballSettingsOpener(PitchingScreen::new,
				() -> Baseball.BALL == null ? ItemStack.EMPTY : new ItemStack(Baseball.BALL));
		BallSportsServices.client().registerS2C(BaseballPitchingMachineBlockEntity.OPEN, buf -> {
			PitchingScreen screen = new PitchingScreen(buf.readBlockPos(), buf.readVarIntArray(4), buf.readBoolean());
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				if (mc.player == null || mc.level == null) return;
				if (REQUEST.accept(screen.pos.asLong(), mc.level.getGameTime(), mc.gui.screen() != null || BattingClient.active())
						&& LoadedBlocks.stateOrAir(mc.level, screen.pos).is(Baseball.MACHINE)
						&& mc.player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(screen.pos)) <= 36) mc.gui.setScreen(screen);
			});
		});
	}

	private Component label(int row) {
		int value = options[row];
		return Component.translatable(PREFIX + (row == 1 ? TYPES[value] : "option." + row + "." + value));
	}

	private Component toggleLabel(boolean world) {
		String key = PREFIX + (world ? "world_trajectory" : "hud_trajectory");
		return Component.translatable(key, Component.translatable(BallSportsClientSettings.baseballTrajectory(world)
				? "options.on" : "options.off"));
	}

	private void toggle(boolean world, int y) {
		addRenderableWidget(Button.builder(toggleLabel(world), button -> {
			BallSportsClientSettings.toggleBaseballTrajectory(world);
			button.setMessage(toggleLabel(world));
		}).bounds(width/2-104,y,208,18).build());
	}

	@Override
	public void onClose() {
		if (parent != null) minecraft.gui.setScreen(parent);
		else super.onClose();
	}

	@Override
	protected void init() {
		int x = width/2, y = height/2;
		toggle(false,y+(parent == null ? 17 : -20));
		toggle(true,y+(parent == null ? 38 : 2));
		if (parent != null) {
			addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
					.bounds(x-104,y+28,208,20).build());
			return;
		}
		for (int i = 0; i < 4; i++) {
			final int row = i;
			addRenderableWidget(Button.builder(label(i), button -> {
				options[row] = (options[row]+1) % BaseballPitchingMachineBlockEntity.OPTIONS[row];
				button.setMessage(label(row));
			}).bounds(x-38, y-66+i*20, 142, 18).build());
		}
		addRenderableWidget(Button.builder(Component.translatable(PREFIX + (running ? "restart" : "start")),
				button -> save(true)).bounds(x-104, y+62, 101, 20).build());
		addRenderableWidget(Button.builder(Component.translatable(PREFIX + "stop"),
				button -> save(false)).bounds(x+3, y+62, 101, 20).build());
	}

	private void save(boolean run) {
		BallSportsServices.PLATFORM.sendToServer(BaseballPitchingMachineBlockEntity.CONFIG, buf -> {
			buf.writeBlockPos(pos);
			buf.writeVarIntArray(options);
			buf.writeBoolean(run);
		});
		onClose();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor ctx, int mx, int my, float delta) {
		super.extractBackground(ctx, mx, my, delta);
		int x = width/2, y = height/2;
		int top = y-(parent == null ? 92 : 52), bottom = y+(parent == null ? 90 : 56);
		ctx.fill(x-114, top, x+114, bottom, 0xF4181B26);
		ctx.fill(x-114, top, x-110, bottom, 0xFFFF3545);
		ctx.text(font, title, x-103, top+10, 0xFFFFFFFF);
		if (parent != null) return;
		ctx.text(font, Component.translatable(PREFIX + (running ? "armed" : "idle")),
				x+53, top+10, running ? 0xFF80F6B1 : 0xFFFFC452);
		for (int i = 0; i < 4; i++) ctx.text(font, Component.translatable(PREFIX+"row."+i),
				x-103, y-61+i*20, 0xFFE8E8EE);
	}

	@Override
	public boolean isPauseScreen() { return parent != null; }
}
