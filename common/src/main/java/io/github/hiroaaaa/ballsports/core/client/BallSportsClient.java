package io.github.hiroaaaa.ballsports.core.client;


import io.github.hiroaaaa.ballsports.core.util.LoadedArea;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BattingClient;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;
import io.github.hiroaaaa.ballsports.sport.baseball.Baseball;
import io.github.hiroaaaa.ballsports.sport.baseball.client.BaseballRenderer;
import io.github.hiroaaaa.ballsports.sport.badminton.client.ShuttlecockRenderer;
import io.github.hiroaaaa.ballsports.sport.badminton.item.BadmintonRacketItem;
import io.github.hiroaaaa.ballsports.sport.pingpong.client.PingPongBallRenderer;
import io.github.hiroaaaa.ballsports.core.registry.ModBlocks;
import io.github.hiroaaaa.ballsports.core.registry.ModEntities;
import io.github.hiroaaaa.ballsports.core.registry.ModItems;
import io.github.hiroaaaa.ballsports.sport.pingpong.item.PingPongPaddleItem;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.core.platform.ClientPlatformHelper;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.PlayerHand;
import io.github.hiroaaaa.ballsports.core.util.StrokeType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.Item;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.input.KeyEvent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import org.lwjgl.glfw.GLFW;

/**
 * 跨加载器客户端入口：实体渲染器、方块渲染层、网络接收、HUD、按键绑定、每 tick 状态更新。
 */
public final class BallSportsClient {

	/** C：切换正手/反手 */
	public static KeyMapping keySwitchHand;
	/** C：切换羽毛球发球方式（反手发球 / 正手发球） */
	public static KeyMapping keySwitchServeStyle;
	/** V：切换辅助模式 / 手动模式 */
	public static KeyMapping keyHandMode;
	/** R：激活必杀模式 */
	public static KeyMapping keySmashMode;
	/** B：球拍倒板（正手红面 <-> 反手黑面切换） */
	public static KeyMapping keyTwiddlePaddle;
	/** G：遮挡发球准备动作（侧身 + 副手挡胸隐藏发球旋转） */
	public static KeyMapping keyHiddenServe;
	/** Ctrl+]：打开设置菜单 */
	public static KeyMapping keyOpenSettings;
	/** 羽毛球与排球的独立档位键。Alt + 快捷栏键始终可直接选档。 */
	public static final KeyMapping[] KEY_BADMINTON_TIERS = new KeyMapping[9];

	/** 左键是否按着（用来识别「松手」那一刻） */
	private static boolean attackKeyWasDown;
	private static int sentChargeButton;
	private enum Tap { ATTACK, USE }
	private static Tap pendingTap;
	private static Item equippedRacket;
	private static int racketSlot = -1;
	private static boolean waitForAttackRelease, waitForUseRelease;
	/** 右键是否按着（搓/削） */
	private static boolean useKeyWasDown;
	/** 右键低手发球按键沿锁定，避免发球松手误触发捞球 */
	private static boolean serveKeyWasDown;
	/** 松手后的挥拍冷却，避免连点刷包（服务端还会再限流一次） */
	private static int swingCooldown;
	private static int twiddleCooldownTicks;
	/** 拍形没被服务端确认的持续 tick 数，用来决定要不要重发 */
	private static int outOfSyncTicks;
	/** 多少 tick 没确认就重发一次拍形 */
	private static final int RESYNC_TICKS = 20;
	private static byte lastBadmintonHoldState = -1;
	private static boolean lastBadmintonServeBackhand = true;
	private static float lastBadmintonHoldCharge = -1.0F;
	private static int badmintonChargeSyncCooldown = 0;
	private static float prevTrackedYaw = Float.NaN;
	private static float recentYawSwipeDeg = 0.0F;

	private static boolean initialized;

	private BallSportsClient() {
	}

	public static void init() {
		if (initialized) {
			return;
		}
		initialized = true;
		ClientPlatformHelper clientHelper = BallSportsServices.client();

		clientHelper.registerEntityRenderer(() -> Baseball.ENTITY, BaseballRenderer::new);
		clientHelper.registerEntityRenderer(() -> ModEntities.PINGPONG_BALL, PingPongBallRenderer::new);
		BallSportsClientSettings.onDiveDisabled = io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient::cancelDive;
		EntityAnimCache.volleyPose = io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient::animate;
		clientHelper.registerEntityRenderer(() -> ModEntities.VOLLEYBALL, io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyballRenderer::new);
		clientHelper.registerEntityRenderer(() -> ModEntities.SHUTTLECOCK, ShuttlecockRenderer::new);
		clientHelper.registerEntityRenderer(() -> ModEntities.CARD_SEAT,
				io.github.hiroaaaa.ballsports.card.client.CardSeatRenderer::new);
		clientHelper.registerEntityRenderer(() -> ModEntities.XIANGQI_SEAT,
				io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiSeatRenderer::new);
		clientHelper.registerEntityRenderer(() -> ModEntities.MAHJONG_SEAT,
				io.github.hiroaaaa.ballsports.mahjong.client.MahjongSeatRenderer::new);
		clientHelper.registerBlockEntityRenderer(() -> ModBlocks.SCOREBOARD_BLOCK_ENTITY, ScoreboardBlockEntityRenderer::new);
        clientHelper.registerBlockEntityRenderer(() -> ModBlocks.CARD_TABLE_BLOCK_ENTITY,
				io.github.hiroaaaa.ballsports.card.client.CardTableRenderer::new);
		clientHelper.registerBlockEntityRenderer(() -> ModBlocks.XIANGQI_TABLE_BLOCK_ENTITY,
				io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiTableRenderer::new);
		io.github.hiroaaaa.ballsports.card.client.RoundScreen.register();
		io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiRoundScreen.register();
		io.github.hiroaaaa.ballsports.card.CardTableBlockEntity.openSettings = table ->
				Minecraft.getInstance().gui.setScreen(new io.github.hiroaaaa.ballsports.card.client.CardScreen(table));
		clientHelper.registerBlockEntityRenderer(() -> ModBlocks.MAHJONG_TABLE_BLOCK_ENTITY,
				io.github.hiroaaaa.ballsports.mahjong.client.MahjongTableRenderer::new);
		clientHelper.registerBlockEntityRenderer(() -> ModBlocks.BILLIARDS_TABLE_BLOCK_ENTITY,
				io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsTableRenderer::new);
		clientHelper.registerHandledScreen(() -> io.github.hiroaaaa.ballsports.core.match.ScoreboardScreenHandler.TYPE, ScoreboardScreen::new);
		clientHelper.registerHandledScreen(
				() -> io.github.hiroaaaa.ballsports.sport.pingpong.equipment.RacketWorkbenchScreenHandler.TYPE,
				io.github.hiroaaaa.ballsports.sport.pingpong.client.RacketWorkbenchScreen::new);
		clientHelper.registerHandledScreen(
				() -> io.github.hiroaaaa.ballsports.mahjong.world.MahjongWageringScreenHandler.TYPE,
				io.github.hiroaaaa.ballsports.mahjong.client.MahjongWageringScreen::new);
		io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork.setClientScreenOpener(view -> {
			Minecraft mc = Minecraft.getInstance();
			if (!(mc.gui.screen() instanceof io.github.hiroaaaa.ballsports.mahjong.client.MahjongConfigScreen)) {
				mc.gui.setScreen(new io.github.hiroaaaa.ballsports.mahjong.client.MahjongConfigScreen(view.getTablePos()));
			}
		});
		io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork.setClientSyncListener(view -> {
			io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.onSyncReceived(view);
			io.github.hiroaaaa.ballsports.mahjong.client.MahjongVfxPlayer.onSyncReceived(view);
		});


		ModClientNetworking.register();
		MaidVoiceSubtitleOverlay.register();
		BuilderPreviewClient.register();
		BattingClient.register();
		io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient.register();
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongClientNetworking.register();
		io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientNetworking.register();
		io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity.setClientVfxPredicates(
				BallSportsClientSettings::isPingPongBallTrailEnabled,
				BallSportsClientSettings::isPingPongHitParticlesEnabled);
		BallSportsSettingsScreen.setBilliardsSettingsOpener(
				io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsSettingsScreen::new);
		BallSportsHud.register();
		BallSportsClientSettings.load();
		io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.load();
		registerKeyBindings(clientHelper);
		clientHelper.registerItemColor(
				(stack, tintIndex) -> tintIndex == 0 && stack.getItem() instanceof PingPongPaddleItem
						? (0xFF000000 | ((PingPongPaddleItem) stack.getItem()).getColor(stack))
						: -1,
				() -> ModItems.PINGPONG_PADDLE);
		clientHelper.registerItemColor(
				io.github.hiroaaaa.ballsports.sport.pingpong.client.PaddleBakedModel::customItemColor,
				() -> io.github.hiroaaaa.ballsports.sport.pingpong.equipment.PingPongEquipmentRegistry.CUSTOM_PINGPONG_PADDLE);
		clientHelper.registerItemColor(
				(stack, tintIndex) -> tintIndex == 0 && stack.getItem() instanceof BadmintonRacketItem
						? (0xFF000000 | ((BadmintonRacketItem) stack.getItem()).getColor(stack))
						: -1,
				() -> ModItems.BADMINTON_RACKET);

		// 球拍模型几何替换为代码生成的 3D 烘焙模型（支持自定义多色胶皮染色）
		clientHelper.registerPaddleModelWrapper();
		io.github.hiroaaaa.ballsports.core.item.BallSportsGuidebookItem.setClientOpener(
				() -> Minecraft.getInstance().gui.setScreen(new BallSportsGuidebookScreen()));
		// 游戏内诊断：/ballsports diag
		BallSportsDiagCommand.register();
		if (BallSportsServices.hasMaidMod()) {
			clientHelper.initOptionalMaidClient();
		}

		clientHelper.registerEndClientTick(BallSportsClient::onEndClientTick);
		clientHelper.registerLevelExtraction(BuilderPreviewClient::renderWorld);
		clientHelper.registerClientJoin(() -> {
			resetClientSessionState();
			BallSportsClientSettings.syncToServerIfConnected();
		});
		clientHelper.registerClientDisconnect(BallSportsClient::resetClientSessionState);
	}

	private static net.minecraft.world.level.Level lastClientWorld;

	private static void resetClientSessionState() {
		BallSportsClientState.reset();
		PaddlePoseCache.clear();
		EntityAnimCache.clear();
		io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient.resetDive();
		BallSportsModelPose.clear();
		io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.clearClient();
		io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig.clearClientServerConfigAccess();
		io.github.hiroaaaa.ballsports.core.config.BallSportsServerConfig.reloadFromDisk();
		io.github.hiroaaaa.ballsports.core.match.BallSportsMatchConfig.reloadFromDisk();
		io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.clearClientGiantTables();
		io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry.clearClientCourts();
		io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork.clearClientCache();
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.reset();
		io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.reset();
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongVfxPlayer.reset();
		io.github.hiroaaaa.ballsports.card.client.CardVfxPlayer.reset();
		io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiVfxPlayer.reset();
		io.github.hiroaaaa.ballsports.card.client.AirClient.reset();
		io.github.hiroaaaa.ballsports.card.client.RoundScreen.resetClientState();
		MaidVoiceSubtitleOverlay.reset();
		BuilderPreviewClient.reset();
		io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient.reset();
		TableTopDownCamera.reset();
		io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController.reset();
		io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsClientAnimator.clear();
		lastClientWorld = null;
		sentChargeButton = 0;
		pendingTap = null;
		equippedRacket = null;
		racketSlot = -1;
		waitForAttackRelease = waitForUseRelease = false;
		lastBadmintonHoldState = -1;
		lastBadmintonHoldCharge = -1;
		badmintonChargeSyncCooldown = 0;
		serveKeyWasDown = false;
		attackKeyWasDown = false;
		useKeyWasDown = false;
		swingCooldown = 0;
		twiddleCooldownTicks = 0;
		outOfSyncTicks = 0;
		prevTrackedYaw = Float.NaN;
		recentYawSwipeDeg = 0.0F;
	}

	private static void registerKeyBindings(ClientPlatformHelper clientHelper) {
		KeyMapping.Category category = KeyMapping.Category.register(io.github.hiroaaaa.ballsports.BallSportsMod.id("controls"));
		keySwitchHand = new KeyMapping(
				"key.ballsports.switch_hand", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, category);
		keySwitchServeStyle = new KeyMapping(
				"key.ballsports.switch_serve_style", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, category);
		keyHandMode = new KeyMapping(
				"key.ballsports.hand_mode", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, category);
		keySmashMode = new KeyMapping(
				"key.ballsports.smash_mode", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, category);
		keyTwiddlePaddle = new KeyMapping(
				"key.ballsports.twiddle_paddle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, category);
		keyHiddenServe = new KeyMapping(
				"key.ballsports.hidden_serve", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, category);
		keyOpenSettings = new KeyMapping(
				"key.ballsports.open_settings", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_BRACKET, category);
		TableTopDownCamera.keyToggleTopDown = new KeyMapping(
				"key.ballsports.toggle_topdown_view", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, category);
		TableTopDownCamera.keyOpenMenu = new KeyMapping(
				"key.ballsports.xiangqi_menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, category);
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.keyMahjongAutoDiscard = new KeyMapping(
				"key.ballsports.mahjong_auto_discard", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, category);
		clientHelper.registerKeyBinding(keySwitchHand);
		clientHelper.registerKeyBinding(keySwitchServeStyle);
		clientHelper.registerKeyBinding(keyHandMode);
		clientHelper.registerKeyBinding(keySmashMode);
		clientHelper.registerKeyBinding(keyTwiddlePaddle);
		clientHelper.registerKeyBinding(keyHiddenServe);
		clientHelper.registerKeyBinding(keyOpenSettings);
		clientHelper.registerKeyBinding(TableTopDownCamera.keyToggleTopDown);
		clientHelper.registerKeyBinding(TableTopDownCamera.keyOpenMenu);
		clientHelper.registerKeyBinding(io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.keyMahjongAutoDiscard);
		for (int i = 0; i < KEY_BADMINTON_TIERS.length; i++) {
			int code = InputConstants.UNKNOWN.getValue();
			KEY_BADMINTON_TIERS[i] = new KeyMapping(
					"key.ballsports.badminton_tier_" + (i + 1),
					InputConstants.Type.KEYSYM,
					code,
					category);
			clientHelper.registerKeyBinding(KEY_BADMINTON_TIERS[i]);
		}
	}

	private static boolean tierControls(Minecraft client) {
		return client.player != null && client.gui.screen() == null && client.gui.overlay() == null
				&& !client.player.isSpectator() && client.player.isAlive() && !client.player.isPassenger()
				&& (BadmintonRacketItem.isAnyRacket(client.player.getMainHandItem()) || VolleyClient.active());
	}

	private static void selectTier(Minecraft client, int index) {
		if (VolleyClient.active()) VolleyClient.selectTier(index + 1);
		else onBadmintonTierHotkey(client, index);
	}

	/** Resolve modifiers on the press event. They may already be released by the next tick. */
	public static boolean handleCombo(Minecraft client, KeyEvent event) {
		if (keyOpenSettings.matches(event) && SportSettingsRegistry.opensSettings(
				keyOpenSettings.isDefault(), event.hasControlDown())) {
			client.gui.setScreen(new BallSportsSettingsScreen(null));
			return true;
		}
		if (!event.hasAltDown() || !tierControls(client)) return false;
		KeyMapping[] hotbar = client.options.keyHotbarSlots;
		for (int i = 0; i < hotbar.length; i++) {
			if (!hotbar[i].matches(event)) continue;
			selectTier(client, i);
			return true;
		}
		return false;
	}

	/** Only claim keys used by the current sport. Ordinary hotbar and debug shortcuts take priority. */
	public static KeyMapping focusedKey(Minecraft client, KeyEvent event) {
		if (!GameHudFocus.active(client) || client.options.keyDebugModifier.isDown()
				|| event.hasAltDown() || event.hasControlDown()) return null;
		for (KeyMapping slot : client.options.keyHotbarSlots) {
			if (slot.matches(event)) return null;
		}
		if (GameHudFocus.seated(client.player)) {
			if (TableTopDownCamera.isMenuKey(event)) return TableTopDownCamera.keyOpenMenu;
			if (TableTopDownCamera.keyToggleTopDown.matches(event)) return TableTopDownCamera.keyToggleTopDown;
			KeyMapping discard = io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.keyMahjongAutoDiscard;
			if (client.player.getVehicle() instanceof io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity
					&& discard.matches(event)) return discard;
			return null;
		}
		if (tierControls(client)) {
			for (KeyMapping key : KEY_BADMINTON_TIERS) {
				if (!key.isUnbound() && key.matches(event)) return key;
			}
		}
		boolean paddle = PingPongPaddleItem.isHoldingPaddle(client.player);
		boolean badminton = BadmintonRacketItem.isAnyRacket(client.player.getMainHandItem());
		if ((paddle || badminton) && keySmashMode.matches(event)) return keySmashMode;
		if (badminton && keySwitchServeStyle.matches(event)) return keySwitchServeStyle;
		if (!paddle) return null;
		if (keySwitchHand.matches(event)) return keySwitchHand;
		if (keyHandMode.matches(event)) return keyHandMode;
		if (keyHiddenServe.matches(event)) return keyHiddenServe;
		if (keyTwiddlePaddle.matches(event) && client.player.getMainHandItem().getItem()
				instanceof io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem) return keyTwiddlePaddle;
		return null;
	}

	/** Drain legacy number bindings, leaving all vanilla hotbar clicks untouched. */
	public static void processTierHotkeys(Minecraft client) {
		boolean active = tierControls(client);
		for (int i = 0; i < KEY_BADMINTON_TIERS.length; i++) {
			KeyMapping key = KEY_BADMINTON_TIERS[i];
			if (key == null || key.isUnbound()) continue;
			while (key.consumeClick()) {
				if (active && !sharesHotbarKey(key, client.options.keyHotbarSlots)) selectTier(client, i);
			}
		}
	}

	private static boolean sharesHotbarKey(KeyMapping key, KeyMapping[] hotbar) {
		for (KeyMapping slot : hotbar) {
			if (key.same(slot)) return true;
		}
		return false;
	}

	private static void onBadmintonTierHotkey(Minecraft client, int tierIndex) {
		int tier = tierIndex + 1;
		BallSportsClientState.setBadmintonTier(tier);
		client.gui.hud.setOverlayMessage(
				Component.translatable("hud.ballsports.badminton.tier_selected", tier).withStyle(ChatFormatting.AQUA),
				false);
	}

	public static void onBadmintonScroll(double vertical) {
		int next = BallSportsClientState.adjustBadmintonTier(vertical > 0.0 ? 1 : -1);
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.gui.hud.setOverlayMessage(
					Component.translatable("hud.ballsports.badminton.tier_selected", next).withStyle(ChatFormatting.AQUA),
					false);
		}
	}

	/** A held button belongs to the racket and slot on which the windup began. */
	public static void checkRacketSelection(Minecraft client) {
		if (client.player == null) return;
		if (!client.options.keyAttack.isDown()) waitForAttackRelease = false;
		if (!client.options.keyUse.isDown()) waitForUseRelease = false;
		Item current = client.player.getMainHandItem().getItem();
		if (!(current instanceof BadmintonRacketItem) && !(current instanceof PingPongPaddleItem)
				|| GameHudFocus.seated(client.player) || client.player.isSpectator() || !client.player.isAlive()) {
			current = null;
		}
		int slot = current == null ? -1 : client.player.getInventory().getSelectedSlot();
		if (current == equippedRacket && slot == racketSlot) return;
		if (equippedRacket != null) {
			GameHudFocus.clearEquipmentHint(client, false);
			waitForAttackRelease |= attackKeyWasDown && client.options.keyAttack.isDown();
			waitForUseRelease |= (useKeyWasDown || serveKeyWasDown) && client.options.keyUse.isDown();
			pendingTap = null;
			attackKeyWasDown = useKeyWasDown = serveKeyWasDown = false;
			BallSportsClientState.cancelRacketAction();
			if (sentChargeButton != 0) ModNetworking.sendCharge(0);
			sentChargeButton = 0;
			if (lastBadmintonHoldState > 0) {
				ModNetworking.sendBadmintonPose((byte) 0, lastBadmintonServeBackhand, 0.0F);
				lastBadmintonHoldState = 0;
				lastBadmintonHoldCharge = 0;
			}
			badmintonChargeSyncCooldown = 0;
			recentYawSwipeDeg = 0;
		}
		equippedRacket = current;
		racketSlot = slot;
		outOfSyncTicks = 0;
		if (current instanceof PingPongPaddleItem) BallSportsClientState.requirePoseSync();
	}

	public static boolean waitingForRelease(boolean use) {
		return use ? waitForUseRelease : waitForAttackRelease;
	}

	/** KeyMapping keeps clicks even if the key was released before the next tick. */
	public static void onRacketClick(Minecraft client, boolean use) {
		if (client.player == null || client.gui.screen() != null) return;
		checkRacketSelection(client);
		if (equippedRacket == null || waitingForRelease(use)) return;
		boolean paddle = PingPongPaddleItem.isHoldingPaddle(client.player);
		if (!use && paddle) BallSportsClientState.startCharge();
		if (!(use ? client.options.keyUse : client.options.keyAttack).isDown() && pendingTap == null) {
			pendingTap = use ? Tap.USE : Tap.ATTACK;
		}
	}

	private static long motionTicks;
	private static boolean motionFrozen;

	/** Local presentation time for motion samples, independent of world time corrections. */
	public static double motionTime(float partial) {
		if (partial == 1) partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
		return motionTicks + (motionFrozen ? 0.0 : (double) partial);
	}

	private static void onEndClientTick(Minecraft client) {
		if (client.level != null && !client.isPaused()) {
			if (!motionFrozen) motionTicks++;
			motionFrozen = !client.level.tickRateManager().runsNormally();
		}
		checkRacketSelection(client);
		Tap tap = pendingTap;
		pendingTap = null;
		if (client.level != lastClientWorld || (client.player != null && client.player.tickCount % 20 == 0)) {
			io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.pruneClientBoards(client.level);
			if (client.level != null) {
				io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.pruneClientGiantTables(client.level);
				io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonCourtGeometry.pruneClientCourts(client.level);
			}
		}
		if (client.level != lastClientWorld) {
			if (lastClientWorld != null) {
				io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork.clearClientCache();
				io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.reset();
				io.github.hiroaaaa.ballsports.mahjong.client.MahjongVfxPlayer.reset();
			}
			TableTopDownCamera.reset();
			io.github.hiroaaaa.ballsports.card.client.AirClient.reset();
			io.github.hiroaaaa.ballsports.card.client.RoundScreen.resetClientState();
			io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController.reset();
			BuilderPreviewClient.reset();
			io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient.reset();
			MaidVoiceSubtitleOverlay.reset();
			lastClientWorld = client.level;
		}
		VolleyClient.updateHud(client);
		BuilderPreviewClient.tick(client);
		io.github.hiroaaaa.ballsports.whacamole.client.WhacAMoleClient.tick(client);
		BallSportsClientState.tick(client);
		PaddlePoseCache.tick();
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController.onClientTick(client);
		io.github.hiroaaaa.ballsports.card.client.AirClient.tick(client);
		io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiCrosshairController.onClientTick(client);
		// A menu press away from the table must not carry over to the next seating.
		while (TableTopDownCamera.keyOpenMenu != null && TableTopDownCamera.keyOpenMenu.consumeClick()) {
		}
		io.github.hiroaaaa.ballsports.mahjong.client.MahjongVfxPlayer.onClientTick(client);
		io.github.hiroaaaa.ballsports.card.client.CardVfxPlayer.onClientTick(client);
		io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiVfxPlayer.onClientTick(client);
		TableTopDownCamera.onClientTick(client);
		io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController.onClientTick(client);

		if (client.player == null) {
			attackKeyWasDown = false;
			useKeyWasDown = false;
			serveKeyWasDown = false;
			prevTrackedYaw = Float.NaN;
			recentYawSwipeDeg = 0.0F;
			BallSportsClientState.cancelBadmintonPress();
			return;
		}

		float curYaw = client.player.getYRot();
		if (!Float.isNaN(prevTrackedYaw) && client.gui.screen() == null) {
			float delta = net.minecraft.util.Mth.wrapDegrees(curYaw - prevTrackedYaw);
			recentYawSwipeDeg = net.minecraft.util.Mth.clamp(recentYawSwipeDeg * 0.58F + delta, -45.0F, 45.0F);
		} else {
			recentYawSwipeDeg = 0.0F;
		}
		prevTrackedYaw = curYaw;

		handleKeyBindings(client);
		if (GameHudFocus.seated(client.player)) return;
		boolean badminton = equippedRacket instanceof BadmintonRacketItem;
		if (attackKeyWasDown || useKeyWasDown || serveKeyWasDown
				|| client.options.keyAttack.isDown() || client.options.keyUse.isDown()) tap = null;
		if (badminton) {
			handleBadmintonSwing(client, tap);
			syncBadmintonPose(client);
		} else {
			BallSportsClientState.cancelBadmintonPress();
			handleSwing(client, tap);
			int button = attackKeyWasDown ? 1 : useKeyWasDown ? -1 : 0;
			if (button != sentChargeButton) {
				sentChargeButton = button;
				ModNetworking.sendCharge(button);
			}
			syncPose();
		}
	}

	/** 正反手切换 / 辅助模式切换 / 必杀与设置打开。 */
	private static void handleKeyBindings(Minecraft client) {
		boolean holdingPaddle = client.player.getMainHandItem().getItem() instanceof PingPongPaddleItem;
		boolean holdingBadminton = client.player.getMainHandItem().getItem() instanceof BadmintonRacketItem;
		boolean holdingShuttle = client.player.getMainHandItem().is(ModItems.SHUTTLECOCK)
				|| client.player.getOffhandItem().is(ModItems.SHUTTLECOCK);

		while (keySwitchHand.consumeClick()) {
			if (!holdingPaddle) {
				continue;
			}
			PlayerHand hand = BallSportsClientState.switchHand();
			ModNetworking.sendHandMode(false);
			Component label = Component.translatable(hand.translationKey()).withStyle(
					hand == PlayerHand.FOREHAND ? ChatFormatting.AQUA : ChatFormatting.LIGHT_PURPLE);
			client.gui.hud.setOverlayMessage(
					Component.translatable("hud.ballsports.hand.switched", label), false);
		}

		while (keySwitchServeStyle.consumeClick()) {
			if (holdingBadminton || holdingShuttle) {
				BallSportsClientState.BadmintonServeStyle next = BallSportsClientState.toggleBadmintonServeStyle();
				String key = next == BallSportsClientState.BadmintonServeStyle.BACKHAND
						? "hud.ballsports.badminton.serve_switched_backhand"
						: "hud.ballsports.badminton.serve_switched_forehand";
				client.gui.hud.setOverlayMessage(
						Component.translatable(key).withStyle(
								next == BallSportsClientState.BadmintonServeStyle.BACKHAND ? ChatFormatting.AQUA : ChatFormatting.GOLD),
						true);
			}
		}

		while (keyHandMode.consumeClick()) {
			if (!holdingPaddle) {
				continue;
			}
			boolean autoEnabled = BallSportsClientState.toggleAutoHandMode();
			ModNetworking.sendHandMode(autoEnabled);
			client.gui.hud.setOverlayMessage(
					Component.translatable(autoEnabled ? "hud.ballsports.autohand.on" : "hud.ballsports.autohand.off")
							.withStyle(autoEnabled ? ChatFormatting.GREEN : ChatFormatting.GOLD), false);
		}

		while (keySmashMode.consumeClick()) {
			if (holdingPaddle || holdingBadminton) {
				if (BallSportsClientState.smashMeter() >= 0.999F && !BallSportsClientState.isSmashActive()) {
					ModNetworking.sendSmashActivate();
					client.gui.hud.setOverlayMessage(
							Component.translatable("message.ballsports.smash.activated").withStyle(ChatFormatting.RED, ChatFormatting.BOLD),
							false);
				} else if (!BallSportsClientState.isSmashActive()) {
					client.gui.hud.setOverlayMessage(
							Component.translatable("message.ballsports.smash.not_ready",
									Math.round(BallSportsClientState.smashMeter() * 100.0F)).withStyle(ChatFormatting.YELLOW),
							false);
				}
			}
		}

		if (twiddleCooldownTicks > 0) {
			twiddleCooldownTicks--;
		}
		boolean holdingCustomPaddle = client.player.getMainHandItem()
				.getItem() instanceof io.github.hiroaaaa.ballsports.sport.pingpong.item.CustomPingPongPaddleItem;
		while (keyTwiddlePaddle != null && keyTwiddlePaddle.consumeClick()) {
			if (holdingCustomPaddle && twiddleCooldownTicks <= 0) {
				ModNetworking.sendTwiddlePaddle();
				twiddleCooldownTicks = 6;
			}
		}

		while (keyHiddenServe != null && keyHiddenServe.consumeClick()) {
			if (holdingPaddle && client.gui.screen() == null) {
				ModNetworking.sendHiddenServe();
			}
		}

		while (keyOpenSettings.consumeClick()) {
			if (client.gui.screen() != null) continue;
			if (SportSettingsRegistry.opensSettings(keyOpenSettings.isDefault(), Minecraft.getInstance().hasControlDown())) {
				client.gui.setScreen(new BallSportsSettingsScreen(null));
			}
		}
	}

	private static void handleBadmintonSwing(Minecraft client, Tap tap) {
		if (swingCooldown > 0) swingCooldown--;
		if (client.gui.screen() != null || !client.player.isAlive() || client.player.isSpectator()) {
			attackKeyWasDown = useKeyWasDown = serveKeyWasDown = false;
			BallSportsClientState.cancelBadmintonPress();
			return;
		}
		boolean attackDown = !waitForAttackRelease && client.options.keyAttack.isDown();
		boolean holdingShuttleOffhand = client.player.getOffhandItem().is(ModItems.SHUTTLECOCK);
		boolean liveRally = client.level != null
				&& io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem.hasLiveRallyShuttleNear(
				client.level, client.player.position());
		boolean allowUse = !client.player.isUsingItem() && !client.player.isShiftKeyDown();
		boolean rawUseDown = !waitForUseRelease && client.options.keyUse.isDown() && allowUse;
		boolean useTapped = tap == Tap.USE && allowUse;
		boolean readyToServe = holdingShuttleOffhand && !liveRally;
		boolean wantServe = (rawUseDown || useTapped) && readyToServe;
		boolean useDown = rawUseDown && !readyToServe && !serveKeyWasDown;

		if (wantServe && !serveKeyWasDown && swingCooldown <= 0) {
			serveKeyWasDown = true;
			useKeyWasDown = false;
			BallSportsClientState.startBadmintonServePress();
		}
		// A tap begins and ends in the same tick and uses the selected power tier.
		if (serveKeyWasDown && (!rawUseDown || !holdingShuttleOffhand || liveRally)) {
			serveKeyWasDown = false;
			float visualWindup = BallSportsClientState.badmintonServeVisualChargeRatio();
			float chargedPower = BallSportsClientState.endBadmintonServePress();
			if (!liveRally && holdingShuttleOffhand) {
				io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity nearby =
						client.level != null
								? io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.findActiveMatchNear(client.level, client.player.position())
								: null;
				if (nearby != null && nearby.isIntermission() && nearby.isParticipant(client.player.getUUID())) {
					client.gui.hud.setOverlayMessage(
							Component.translatable("message.ballsports.scoreboard.intermission_serve_locked",
									nearby.getIntermissionSecondsRemaining()).withStyle(ChatFormatting.YELLOW),
							true);
					swingCooldown = 6;
					return;
				}
				boolean useCharge = chargedPower >= 0.0F;
				boolean backhand = BallSportsClientState.badmintonServeStyle() == BallSportsClientState.BadmintonServeStyle.BACKHAND;
				BallSportsClientState.BadmintonMotionType motion = backhand
						? BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_BACKHAND
						: BallSportsClientState.BadmintonMotionType.BADMINTON_SERVE_FOREHAND;
				BallSportsClientState.setLastStroke(backhand
						? StrokeType.BADMINTON_SERVE_BACKHAND
						: StrokeType.BADMINTON_SERVE_FOREHAND);
				BallSportsClientState.startBadmintonSwing(motion, visualWindup, false);
				ModNetworking.sendBadmintonServe(
						backhand, useCharge, Math.max(0.05F, chargedPower), BallSportsClientState.badmintonTier());
				swingCooldown = 8;
			}
		}

		if ((attackDown || tap == Tap.ATTACK) && !attackKeyWasDown && swingCooldown <= 0) {
			attackKeyWasDown = true;
			BallSportsClientState.startBadmintonPress(false);
		}
		if (!attackDown && attackKeyWasDown) {
			attackKeyWasDown = false;
			float visualWindup = BallSportsClientState.badmintonVisualChargeRatio();
			double p = BallSportsClientState.endBadmintonPress();
			boolean airborne = !client.player.onGround();
			boolean smashMotion = (airborne && p >= 0.55) || p >= 0.88;
			BallSportsClientState.BadmintonMotionType motion = smashMotion
					? BallSportsClientState.BadmintonMotionType.JUMP_SMASH
					: BallSportsClientState.BadmintonMotionType.HIGH_CLEAR_DRIVE;
			StrokeType shotStroke = smashMotion
					? StrokeType.CHOP_FOREHAND
					: (p >= 0.62 ? StrokeType.LOOP_FOREHAND : StrokeType.DRIVE_FOREHAND);
			BallSportsClientState.setLastStroke(shotStroke);
			BallSportsClientState.startBadmintonSwing(motion, visualWindup, airborne);
			ModNetworking.sendBadmintonSwing(p, false, airborne);
			swingCooldown = 3;
		} else if (!attackDown) {
			attackKeyWasDown = false;
		}

		if ((useDown || (useTapped && !readyToServe)) && !useKeyWasDown && swingCooldown <= 0) {
			useKeyWasDown = true;
			BallSportsClientState.startBadmintonPress(true);
		}
		if (!useDown && useKeyWasDown) {
			useKeyWasDown = false;
			float visualWindup = BallSportsClientState.badmintonVisualChargeRatio();
			double p = BallSportsClientState.endBadmintonPress();
			boolean airborne = !client.player.onGround();
			BallSportsClientState.setLastStroke(StrokeType.PUSH_FOREHAND);
			BallSportsClientState.startBadmintonSwing(
					BallSportsClientState.BadmintonMotionType.UNDERHAND_SCOOP, visualWindup, airborne);
			ModNetworking.sendBadmintonSwing(p, true, airborne);
			swingCooldown = 3;
		} else if (!useDown) {
			useKeyWasDown = false;
		}
	}

	/**
	 * 松手 → 一次挥拍，力度来自蓄力时长。按住时不重复发包，松手才打出去，
	 * 这样「点一下」和「按住蓄力」的手感才分得开。
	 *
	 * 【左右键击球映射】
	 * - 左键：蓄力大 → 拉弧圈，否则 → 攻球
	 * - 右键：蓄力 ≥ 57% → 削球，否则 → 搓球
	 * 选择规则在服务端复算一遍（{@link StrokeType#select}），客户端这份只用于 HUD 预览与发包。
	 */
	private static void handleSwing(Minecraft client, Tap tap) {
		boolean holdingPaddle = PingPongPaddleItem.isPingPongPaddle(client.player.getMainHandItem());
		boolean noScreen = client.gui.screen() == null;
		if (!holdingPaddle || !noScreen || !client.player.isAlive() || client.player.isSpectator()) {
			attackKeyWasDown = useKeyWasDown = false;
			BallSportsClientState.endCharge();
			if (swingCooldown > 0) swingCooldown--;
			return;
		}
		boolean attackDown = !waitForAttackRelease && client.options.keyAttack.isDown();
		// 右键：手里拿球拍、副手没举着球时才是"搓/削"；潜行+右键仅在附近无可击打球时才留给清球
		boolean useDown = client.options.keyUse.isDown() && canUsePaddle(client);

		if (swingCooldown > 0) {
			swingCooldown--;
		}

		if (!attackDown && !useDown && !attackKeyWasDown && !useKeyWasDown) {
			if (tap != null && swingCooldown <= 0 && (tap == Tap.ATTACK || canUsePaddle(client))) {
				BallSportsClientState.startCharge();
				releaseSwing(client, tap == Tap.USE);
			} else if (BallSportsClientState.isCharging()) {
				BallSportsClientState.endCharge();
			}
			return;
		}

		// --- 左键：攻球 / 弧圈 ---
		if (attackDown && !attackKeyWasDown && swingCooldown <= 0) {
			attackKeyWasDown = true;
		} else if (!attackDown && attackKeyWasDown) {
			attackKeyWasDown = false;
			releaseSwing(client, false);
		} else if (!attackDown) {
			attackKeyWasDown = false;
		}

		// --- 右键：搓球 / 削球 ---
		if (useDown && !useKeyWasDown && swingCooldown <= 0) {
			useKeyWasDown = true;
		} else if (!useDown && useKeyWasDown) {
			useKeyWasDown = false;
			releaseSwing(client, true);
		} else if (!useDown) {
			useKeyWasDown = false;
		}
	}

	/** 统一处理挥拍松手：自动模式下击球瞬间（非发球）按 A/D 与球台位置联合求解上台前倾与侧偏变线。 */
	private static void releaseSwing(Minecraft client, boolean rightButton) {
		double windup = Math.sqrt(BallSportsClientState.chargeRatio());
		double power = BallSportsClientState.endCharge();
		BallSportsClientState.refreshAutoHand(client);
		StrokeType stroke = StrokeType.select(
				BallSportsClientState.hand() == PlayerHand.BACKHAND, rightButton, power);
		int strafeDir = (client.options.keyLeft.isDown() ? -1 : 0)
				+ (client.options.keyRight.isDown() ? 1 : 0);
		if (BallSportsClientState.isAutoHandMode() && client.level != null && client.player != null) {
			io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity board =
					io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry.findActiveMatchNear(client.level, client.player.position());
			boolean restricted = board != null && board.isParticipant(client.player.getUUID());
			boolean effTilt = BallSportsClientSettings.isAutoTilt() && (!restricted || board.isAllowAutoTilt());
			boolean effSide = BallSportsClientSettings.isAutoSideStrafe() && (!restricted || board.isAllowAutoSide());
			boolean effPower = BallSportsClientSettings.isAutoPower() && (!restricted || board.isAllowAutoPower());
			io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.SpatialContext ctx =
					io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.captureContext(client.level, client.player, null);
			if (ctx.hasBall && !ctx.isServe && (effTilt || effSide || effPower)) {
				io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.AutoAimResult aim =
						io.github.hiroaaaa.ballsports.sport.pingpong.physics.TableGeometry.solveAutoAim(
								ctx, stroke, power, BallSportsClientState.tilt(), BallSportsClientState.sideTilt(),
								strafeDir, effTilt, effSide, effPower, 1.0);
				power = aim.power;
				BallSportsClientState.applyAutoPose(aim.tilt, aim.sideTilt);
				syncPose();
			} else if (effSide && strafeDir != 0) {
				BallSportsClientState.applyAutoPose(BallSportsClientState.tilt(), strafeDir);
				syncPose();
			}
		}
		BallSportsClientState.setLastStroke(stroke);
		BallSportsClientState.startSwing(windup);
		int forwardInput = (client.options.keyUp.isDown() ? 1 : 0)
				- (client.options.keyDown.isDown() ? 1 : 0);
		boolean sneaking = client.player != null && client.player.isShiftKeyDown();
		float yawSwipe = recentYawSwipeDeg;
		recentYawSwipeDeg = 0.0F;
		sentChargeButton = 0;
		ModNetworking.sendSwing(power, rightButton, strafeDir, forwardInput, sneaking, yawSwipe);
		swingCooldown = 4;
	}

	static boolean canUsePaddle(Minecraft client) {
		return !waitForUseRelease && !client.player.getOffhandItem().is(ModItems.PINGPONG_BALL)
				&& !client.player.isUsingItem()
				&& (!client.player.isShiftKeyDown() || hasHittableBallNear(client));
	}

	private static boolean hasHittableBallNear(Minecraft client) {
		if (client == null || client.level == null || client.player == null) {
			return false;
		}
		net.minecraft.world.phys.AABB search = client.player.getBoundingBox().inflate(4.2);
		for (io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity ball : LoadedArea.entities(client.level,
				io.github.hiroaaaa.ballsports.sport.pingpong.entity.PingPongBallEntity.class, search,
				b -> !b.isRemoved() && !b.isReturning() && !b.isPointEnded())) {
			return true;
		}
		return false;
	}

	/** HUD 预览用：当前会打出哪一类击球（null = 没在蓄力）。 */
	public static StrokeType previewStroke(Minecraft client) {
		if (client.player == null) {
			return null;
		}
		if (client.player.getMainHandItem().getItem() instanceof BadmintonRacketItem) {
			double curPower = BallSportsClientState.isBadmintonPressed()
					? BallSportsClientState.badmintonHoldChargePower()
					: io.github.hiroaaaa.ballsports.sport.badminton.physics.BadmintonPhysics.powerForTier(BallSportsClientState.badmintonTier());
			if (useKeyWasDown) {
				return StrokeType.PUSH_FOREHAND;
			}
			if (attackKeyWasDown) {
				return (!client.player.onGround() && curPower >= 0.55) || curPower >= 0.88
						? StrokeType.CHOP_FOREHAND
						: (curPower >= 0.62 ? StrokeType.LOOP_FOREHAND : StrokeType.DRIVE_FOREHAND);
			}
			return null;
		}
		boolean backhand = BallSportsClientState.hand() == PlayerHand.BACKHAND;
		if (attackKeyWasDown) {
			return StrokeType.select(backhand, false, BallSportsClientState.hitPower());
		}
		if (useKeyWasDown) {
			return StrokeType.select(backhand, true, BallSportsClientState.hitPower());
		}
		return null;
	}

	/**
	 * 拍形/手型有变化就同步给服务端（服务端再转给别的玩家做第三人称渲染）。
	 *
	 * 未确认的时间超过 RESYNC_TICKS 才重发一次：发包 → 服务端广播回来 → 我们在
	 * {@code applyPose} 里标记已同步。既不会每 tick 刷包，丢包了也能自动补上。
	 */
	private static void syncPose() {
		if (!(equippedRacket instanceof PingPongPaddleItem)) return;
		boolean dirty = BallSportsClientState.consumePoseDirty() || BallSportsClientState.isPoseOutOfSync();
		if (!dirty) {
			outOfSyncTicks = 0;
			return;
		}
		if (outOfSyncTicks == 0 || outOfSyncTicks >= RESYNC_TICKS) {
			ModNetworking.sendPose(
					BallSportsClientState.tilt(), BallSportsClientState.sideTilt(), BallSportsClientState.hand());
			outOfSyncTicks = 1;
		} else {
			outOfSyncTicks++;
		}
	}

	private static void syncBadmintonPose(Minecraft client) {
		if (client == null || client.player == null || client.level == null) {
			return;
		}
		boolean backhand = BallSportsClientState.badmintonServeStyle() == BallSportsClientState.BadmintonServeStyle.BACKHAND;
		byte holdState = 0;
		float charge = 0.0F;
		if (BallSportsClientState.isBadmintonServePressed()) {
			holdState = 2;
			charge = BallSportsClientState.badmintonServeVisualChargeRatio();
		} else if (BallSportsClientState.isBadmintonPressed()) {
			holdState = (byte) (BallSportsClientState.isBadmintonPressRight() ? 4 : 3);
			charge = BallSportsClientState.badmintonVisualChargeRatio();
		} else if (!BallSportsClientState.isBadmintonSwinging()
				&& client.player.getOffhandItem().is(ModItems.SHUTTLECOCK)
				&& !io.github.hiroaaaa.ballsports.sport.badminton.item.ShuttlecockItem.hasLiveRallyShuttleNear(
				client.level, client.player.position())) {
			holdState = 1;
			charge = backhand ? 0.42F : 0.26F;
		}

		boolean changed = holdState != lastBadmintonHoldState || backhand != lastBadmintonServeBackhand;
		if (holdState >= 2) {
			if (badmintonChargeSyncCooldown > 0) {
				badmintonChargeSyncCooldown--;
			}
			if (!changed && badmintonChargeSyncCooldown == 0 && Math.abs(charge - lastBadmintonHoldCharge) >= 0.08F) {
				changed = true;
			}
		} else {
			badmintonChargeSyncCooldown = 0;
		}
		if (changed) {
			lastBadmintonHoldState = holdState;
			lastBadmintonServeBackhand = backhand;
			lastBadmintonHoldCharge = charge;
			badmintonChargeSyncCooldown = 3;
			ModNetworking.sendBadmintonPose(holdState, backhand, charge);
		}
	}
}
