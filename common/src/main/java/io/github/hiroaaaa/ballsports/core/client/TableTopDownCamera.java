package io.github.hiroaaaa.ballsports.core.client;

import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import io.github.hiroaaaa.ballsports.card.client.AirClient;
import io.github.hiroaaaa.ballsports.card.MinigameCameraPreset;
import io.github.hiroaaaa.ballsports.card.client.PartyAnimation;
import io.github.hiroaaaa.ballsports.aeroplane.AirBoard;
import io.github.hiroaaaa.ballsports.card.BoardHud;
import io.github.hiroaaaa.ballsports.card.BoardMotion;
import io.github.hiroaaaa.ballsports.card.CardTableBlock;
import io.github.hiroaaaa.ballsports.card.CardTableBlockEntity;
import io.github.hiroaaaa.ballsports.card.CardTablePartBlock;
import io.github.hiroaaaa.ballsports.card.client.RoundScreen;
import io.github.hiroaaaa.ballsports.core.util.TableTopDownMath;
import io.github.hiroaaaa.ballsports.mahjong.core.engine.GamePhase;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongClientView;
import io.github.hiroaaaa.ballsports.mahjong.network.MahjongNetwork;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlock;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableBlockEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTablePartBlock;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiVfx;
import io.github.hiroaaaa.ballsports.xiangqi.core.XiangqiBoardPicking;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiRoundScreen;
import io.github.hiroaaaa.ballsports.xiangqi.client.XiangqiClientState;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlock;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTablePartBlock;
import io.github.hiroaaaa.ballsports.mahjong.client.MahjongCrosshairController;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiTableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.Direction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;

/**
 * Shared client controller for toggling between default first-person tabletop view
 * and an overhead top-down view (bound to KeyBinding U by default) for Mahjong and Card tables.
 */
public final class TableTopDownCamera {

    public static final int KIND_NONE = 0;
    public static final int KIND_MAHJONG = 1;
    public static final int KIND_CARD = 2;
    public static final int KIND_XIANGQI = 3;
    private static final double SEATED_EYE_HEIGHT = MahjongTableLayout.SEATED_EYE_OFFSET_Y - MahjongTableLayout.SEAT_ENTITY_OFFSET_Y;

    /** Default U keybinding registered in BallSportsClient. */
    public static KeyMapping keyToggleTopDown;
    public static KeyMapping keyOpenMenu;

    public static boolean isMenuKey(net.minecraft.client.input.KeyEvent event) {
        return keyOpenMenu != null && !keyOpenMenu.isUnbound() && keyOpenMenu.matches(event);
    }

    public static final class CameraOverride {
        public final double x;
        public final double y;
        public final double z;
        public final float yaw;
        public final float pitch;

        public CameraOverride(double x, double y, double z, float yaw, float pitch) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }

    private static final double SPECTATOR_MAX_DIST = 8.0D;
    private static final double SPECTATOR_MAX_DIST_SQ = SPECTATOR_MAX_DIST * SPECTATOR_MAX_DIST;

    private static final TableTopDownMath.State STATE = new TableTopDownMath.State();
    private static final TableTopDownMath.ZoomState ZOOM = new TableTopDownMath.ZoomState();
    private static TableTopDownMath.Pose lastTargetPose;
    private static double overviewFov;
    private static long lastFrameNanos;
    private static long lastZoomFrameNanos;
    private static BlockPos zoomTablePos;
    private static int zoomTableKind;
    private static boolean zoomSpectator;

    private TableTopDownCamera() {
    }

    public static void reset() {
        STATE.reset();
        resetZoom();
        perspective = null;
        lastTargetPose = null;
        lastFrameNanos = 0L;
        lastZoomFrameNanos = 0L;
    }

    private static final TableTopDownMath.Drag DRAG = new TableTopDownMath.Drag();
    private static boolean spectatorOrbit, thirdPersonOrbit;
    private static net.minecraft.client.CameraType perspective;

    private static TableTopDownMath.DragMode route(Minecraft mc) {
        net.minecraft.client.CameraType current = mc.options.getCameraType();
        if (current != perspective) {
            perspective = current;
            thirdPersonOrbit = spectatorOrbit = false;
        }
        return DRAG.route(STATE.isEnabled(), current.isFirstPerson(), current.ordinal());
    }

    public static boolean viewKey(Minecraft mc, int key, int scan) {
        if (matchesToggleKey(key, scan)) return toggle(mc);
        if (!mc.options.keyTogglePerspective.matches(new net.minecraft.client.input.KeyEvent(key, scan, 0))) return false;
        mc.options.setCameraType(mc.options.getCameraType().cycle());
        mc.gameRenderer.checkEntityPostEffect(mc.options.getCameraType().isFirstPerson() ? mc.getCameraEntity() : null);
        mc.levelRenderer.clearVisibleSections();
        route(mc);
        return true;
    }

    private static final AirBoard.View AIR=new AirBoard.View();
    private static final double BOARD_PAN_LIMIT = Math.sqrt(2) * BoardMotion.SCALE;
    private static float airX,airY;
    private static boolean right,dragged;
    private static double travel;
    public static boolean boardView(Minecraft mc) {
        return AIR.mode!=0 && partyBlend==0 && mc.gui.screen()==null && AirClient.seated(mc)!=null;
    }
    public static boolean boardKey(Minecraft mc,int key,int action) {
        if ((key!=81 && key!=69 && key!=82) || !boardView(mc)) return false;
        if (action==1) {
            AIR.rotate(AirBoard.View.quarterForKey(key));
            airX=airY=0;
        }
        return true;
    }
    public static boolean boardButton(Minecraft mc,int action) {
        if (action==0 && right) {
            right=false;
            if (!dragged && boardView(mc)) AirClient.menu(mc);
            return true;
        }
        if (action!=1 || !boardView(mc)) return false;
        right=true;
        dragged=false;
        travel=0;
        return true;
    }

    private static float partyBlend;
    public static boolean airExternal() { return AIR.raised>.05 || partyBlend>.05; }

    private static void resetControls() {
        partyBlend=0;
        AIR.reset();
        right=false; dragged=false; travel=0.0D; airX=airY=0;
        ZOOM.reset();
        DRAG.reset();
        spectatorOrbit = thirdPersonOrbit = false;
        overviewFov = 0;
        lastTargetPose = null;
    }

    public static void screenClosed() {
        DRAG.release();
        if (zoomSpectator) resetZoom();
    }

    public static boolean releaseDrag() {
        return DRAG.release();
    }

    public static boolean beginDrag(Minecraft mc, BlockPos pos, int kind, boolean blank) {
        if (!blank || !mc.isWindowActive() || mc.player == null || mc.level == null) return false;
        syncSession(mc);
        if (!STATE.isSeated() && !watch(mc, pos, kind)) return false;
        route(mc);
        return DRAG.press(kind == zoomTableKind && pos.equals(zoomTablePos));
    }

    public static boolean drag(Minecraft mc, double dx, double dy) {
        if (!mc.isWindowActive()) DRAG.release();
        if (!DRAG.armed() || mc.player == null) return false;
        syncSession(mc);
        TableTopDownMath.DragMode mode = route(mc);
        if (!DRAG.armed()) return false;
        float base = zoomTableKind == KIND_CARD ? TableTopDownMath.CARD_BASE_PITCH
                : zoomTableKind == KIND_MAHJONG ? TableTopDownMath.MAHJONG_BASE_PITCH : TableTopDownMath.XIANGQI_BASE_PITCH;
        if (DRAG.move(dx, dy, base, mc.player.getYRot(), mc.player.getXRot())) {
            if (mode == TableTopDownMath.DragMode.FIRST_PERSON_LOOK) {
                mc.player.setYRot(DRAG.lookYaw());
                mc.player.setXRot(DRAG.lookPitch());
                mc.player.yRotO = DRAG.lookYaw();
                mc.player.xRotO = DRAG.lookPitch();
            } else if (zoomSpectator) spectatorOrbit = true;
            else if (!STATE.isEnabled()) thirdPersonOrbit = true;
        }
        return true;
    }

    public static boolean beginWorldDrag(Minecraft mc) {
        if (!STATE.isEnabled() || mc.gui.screen() != null || zoomTablePos == null
                || mc.gui.overlay() != null || !mc.mouseHandler.isMouseGrabbed()) return false;
        boolean hit = STATE.tableKind() == KIND_XIANGQI && XiangqiClientState.hoveredCol(zoomTablePos) >= 0
                || STATE.tableKind() == KIND_MAHJONG && MahjongCrosshairController.getCurrentHit() != null
                && MahjongCrosshairController.getCurrentHit().isHit();
        return beginDrag(mc, zoomTablePos, zoomTableKind, !hit);
    }

    public static Vec3 cursorRay(Minecraft mc, double x, double y) {
        // The framebuffer aspect can differ from the rounded GUI dimensions.
        double u = 2 * x / mc.getWindow().getGuiScaledWidth() - 1;
        double v = 1 - 2 * y / mc.getWindow().getGuiScaledHeight();
        org.joml.Vector3f ray = mc.gameRenderer.mainCamera().getViewRotationProjectionMatrix(new org.joml.Matrix4f())
                .invert().transformProject(new org.joml.Vector3f((float)u, (float)v, .5F));
        return new Vec3(ray.x, ray.y, ray.z).normalize();
    }

    public static void resetZoom() {
        resetControls();
        zoomTablePos = null;
        zoomTableKind = KIND_NONE;
        zoomSpectator = false;
    }

    public static double getZoomFactor() {
        return ZOOM.currentZoom();
    }

    public static boolean isZoomed() {
        return ZOOM.isZoomed();
    }

    public static double applyZoomToFov(double baseFovDeg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            return baseFovDeg;
        }
        long now = System.nanoTime();
        if (lastZoomFrameNanos == 0L) {
            lastZoomFrameNanos = now;
            ZOOM.step(0.016D);
        } else {
            long elapsed = now - lastZoomFrameNanos;
            if (elapsed >= 500_000L) {
                lastZoomFrameNanos = now;
                ZOOM.step(Mth.clamp(elapsed * 1.0e-9D, 0.001D, 0.05D));
            }
        }
        double fov=ZOOM.applyToFov(Mth.lerp(STATE.smoothBlend(), baseFovDeg, Math.max(baseFovDeg, overviewFov)));
        if (AIR.raised>.001) {
            double half = Math.toRadians(Math.max(70, overviewFov) * .5);
            // Scrolling out must never narrow an overview that already needs a wide projection.
            double widest = Math.max(120, overviewFov + 5);
            fov=Mth.lerp(AIR.raised,fov,Math.min(widest,Math.toDegrees(2*Math.atan(Math.tan(half)/AIR.zoom))));
        }
        return Mth.lerp(partyBlend,fov,70.0D);
    }

    public static boolean matchesToggleKey(int keyCode, int scanCode) {
        return keyToggleTopDown != null
                && !keyToggleTopDown.isUnbound()
                && keyToggleTopDown.matches(new net.minecraft.client.input.KeyEvent(keyCode, scanCode, 0));
    }

    public static boolean isTopDownEnabled() {
        return STATE.isEnabled();
    }

    public static float mahjongHandTilt(BlockPos pos) {
        if (zoomTableKind != KIND_MAHJONG || !STATE.isSeated() || !pos.equals(zoomTablePos)) {
            return MahjongTableLayout.HAND_TILT_DEG;
        }
        return Mth.lerp(STATE.smoothBlend(), MahjongTableLayout.HAND_TILT_DEG, MahjongTableLayout.OVERHEAD_HAND_TILT_DEG);
    }

    public static boolean isTopDownOrBlending() {
        return airExternal() || spectatorOrbit || thirdPersonOrbit || STATE.isEnabled() || STATE.blend() > 0.02F;
    }

    /** Board games and party minigames can move the camera without toggling the standard overhead view. */
    public static boolean isTableCameraActive() {
        return zoomTablePos != null && (isTopDownOrBlending() || AIR.mode != 0 || partyBlend > 0.0F
                || isZoomed() || (STATE.isSeated() && perspective != null && !perspective.isFirstPerson()));
    }

    /** Seated models can project over the far rank when seen from above. */
    public static boolean hidesTablePassenger(Entity passenger) {
        if (zoomTablePos == null || !STATE.isSeated() || !isTopDownOrBlending()) return false;
        Entity seat = passenger.getVehicle();
        if (seat instanceof XiangqiSeatEntity) return zoomTablePos.equals(((XiangqiSeatEntity) seat).getTablePos());
        if (seat instanceof MahjongSeatEntity) return zoomTablePos.equals(((MahjongSeatEntity) seat).getTablePos());
        return seat instanceof CardSeatEntity && zoomTablePos.equals(((CardSeatEntity) seat).center());
    }

    public static boolean isOverheadAimActive(Minecraft mc) {
        if ((partyBlend>0 || AIR.mode!=0) && mc!=null && mc.gui.screen()==null && AirClient.seated(mc)!=null) return true;
        if (!STATE.isEnabled() || mc == null || mc.gui.screen() != null || mc.player == null) {
            return false;
        }
        if (STATE.tableKind() == KIND_MAHJONG) {
            return mc.player.getVehicle() instanceof MahjongSeatEntity;
        }
        if (STATE.tableKind() == KIND_XIANGQI) {
            return mc.player.getVehicle() instanceof XiangqiSeatEntity;
        }
        return false;
    }

    public static boolean isMahjongOverheadAimActive(Minecraft mc) {
        return isOverheadAimActive(mc);
    }

    public static void onSeatSwapped(int kind, BlockPos pos, int newSeat) {
        if (pos == null) {
            return;
        }
        STATE.onSameTableSeatChanged(kind, pos.getX(), pos.getY(), pos.getZ(), newSeat);
        resetControls();
        lastTargetPose = null;
    }

    public static Vec3 getActiveAimOrigin(Minecraft mc, float tickDelta) {
        if (mc != null && mc.gameRenderer != null && mc.gameRenderer.mainCamera().isInitialized()) {
            return mc.gameRenderer.mainCamera().position();
        }
        return mc != null && mc.player != null ? mc.player.getEyePosition(tickDelta) : Vec3.ZERO;
    }

    public static Vec3 getActiveAimDirection(Minecraft mc, float tickDelta) {
        if (mc != null && mc.gameRenderer != null && mc.gameRenderer.mainCamera().isInitialized()) {
            org.joml.Vector3fc dir = mc.gameRenderer.mainCamera().forwardVector();
            return new Vec3(dir.x(), dir.y(), dir.z());
        }
        return mc != null && mc.player != null ? mc.player.getViewVector(tickDelta) : new Vec3(0.0D, -1.0D, 0.0D);
    }

    public static boolean toggle(Minecraft mc) {
        syncSession(mc);
        if (!STATE.isSeated()) {
            return false;
        }
        CardTableBlockEntity seated = AirClient.seated(mc);
        if (seated != null) {
            if (MinigameCameraPreset.blend(seated.party,0)>0) return true;
            right=false;
            AIR.cycle();
            airX=airY=0;
            int mask = seated.party != null ? seated.party.mask : seated.mono != null ? seated.mono.mask : seated.air.mask;
            if (BoardHud.shouldSendViewToast(mask != 0)) {
                mc.player.sendOverlayMessage(Component.translatable("air.ballsports.view"+AIR.mode));
            }
            return true;
        }
        thirdPersonOrbit = false;
        boolean next = STATE.toggle();
        DRAG.reset();
        ZOOM.reset();
        route(mc);
        if (mc != null && mc.getSoundManager() != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(
                    SoundEvents.UI_BUTTON_CLICK, next ? 1.22F : 0.96F));
        }
        return true;
    }

    public static boolean onWorldMouseScroll(Minecraft mc, double vertical, boolean holdingSportsGear) {
        if (mc == null || mc.player == null || mc.level == null
                || vertical == 0.0D || !Double.isFinite(vertical)) {
            return false;
        }
        syncSession(mc);
        if (boardView(mc)) { AIR.scroll(vertical); return true; }
        if (STATE.isSeated()) {
            if (STATE.tableKind() == KIND_MAHJONG || STATE.tableKind() == KIND_CARD || STATE.tableKind() == KIND_XIANGQI) {
                return ZOOM.adjustByScroll(vertical, STATE.isEnabled());
            }
            return false;
        }
        if (holdingSportsGear || mc.player.isShiftKeyDown()) {
            return false;
        }
        FoundTable found = findSpectatedTable(mc);
        if (found != null) {
            if (!found.pos.equals(zoomTablePos) || zoomTableKind != found.kind || !zoomSpectator) {
                resetControls();
                zoomTablePos = found.pos;
                zoomTableKind = found.kind;
                zoomSpectator = true;
            }
            return ZOOM.adjustByScroll(vertical);
        }
        if (zoomSpectator && zoomTablePos != null && ZOOM.isZoomed()
                && isSpectatorViewStillValid(mc, zoomTablePos, zoomTableKind)) {
            return ZOOM.adjustByScroll(vertical);
        }
        return false;
    }

    public static boolean onCardRoundScroll(Minecraft mc, BlockPos tablePos, double vertical) {
        if (mc == null || mc.player == null || mc.level == null || tablePos == null
                || vertical == 0.0D || !Double.isFinite(vertical)) {
            return false;
        }
        return onTableScroll(mc, tablePos, KIND_CARD, vertical);
    }

    public static boolean onTableScroll(Minecraft mc, BlockPos pos, int kind, double vertical) {
        syncSession(mc);
        if (mc.player == null || mc.level == null) return false;
        if (STATE.isSeated()) return kind == zoomTableKind && pos.equals(zoomTablePos) && ZOOM.adjustByScroll(vertical, STATE.isEnabled());
        return watch(mc, pos, kind) && ZOOM.adjustByScroll(vertical);
    }

    private static boolean watch(Minecraft mc, BlockPos pos, int kind) {
        if (mc.player.distanceToSqr(Vec3.atCenterOf(pos)) > SPECTATOR_MAX_DIST_SQ) return false;
        if (!pos.equals(zoomTablePos) || zoomTableKind != kind || !zoomSpectator) {
            resetControls();
            zoomTablePos = pos;
            zoomTableKind = kind;
            zoomSpectator = true;
        }
        return true;
    }

    public static boolean onMahjongPopupScroll(Minecraft mc, BlockPos tablePos, double vertical) {
        if (mc == null || mc.player == null || mc.level == null || tablePos == null
                || vertical == 0.0D || !Double.isFinite(vertical)) {
            return false;
        }
        syncSession(mc);
        if (STATE.isSeated() && STATE.tableKind() == KIND_MAHJONG) {
            return ZOOM.adjustByScroll(vertical, STATE.isEnabled());
        }
        return false;
    }

    public static void onClientTick(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            reset();
            return;
        }
        if (!mc.isWindowActive()) { releaseDrag(); right=false; }
        route(mc);
        syncSession(mc);
        if (mc.gui.screen() == null && keyToggleTopDown != null) {
            while (keyToggleTopDown.consumeClick()) {
                if (STATE.isSeated()) {
                    toggle(mc);
                }
            }
        }
    }

    public static void onOverheadMouseDelta(Minecraft mc, double dx, double dy) {
        if (partyBlend>0) return;
        if (AIR.mode!=0 && AirClient.seated(mc)!=null) {
            if (right) {
                travel+=Math.abs(dx)+Math.abs(dy);
                if (travel>3) { dragged=true; AIR.drag(dx); }
                return;
            }
            double speed=(.05+.17*mc.options.sensitivity().get())*.032/AIR.zoom;
            airX=(float)Mth.clamp(airX+dx*speed,-BOARD_PAN_LIMIT,BOARD_PAN_LIMIT);
            airY=(float)Mth.clamp(airY+dy*speed,-BOARD_PAN_LIMIT,BOARD_PAN_LIMIT);
            return;
        }
        if (mc == null || !STATE.isEnabled()
                || (STATE.tableKind() != KIND_MAHJONG && STATE.tableKind() != KIND_XIANGQI)) {
            return;
        }
        double sens = mc.options != null ? mc.options.sensitivity().get() : 0.5D;
        double zoom = Math.max(1.0D, ZOOM.currentZoom());
        double scale = (0.0012D + sens * 0.0022D) / zoom;
        // Include the diagonal so that all corners stay reachable after an orbit.
        double limit = STATE.tableKind() == KIND_XIANGQI
                ? Math.hypot(XiangqiVfx.BOARD_WIDTH, XiangqiVfx.BOARD_DEPTH) * .5
                : Math.sqrt(2) * MahjongTableLayout.FELT_HALF + .16;
        STATE.applyFocusDelta(dx * scale, dy * scale, limit);
    }

    public static void onMahjongMouseDelta(Minecraft mc, double dx, double dy) {
        onOverheadMouseDelta(mc, dx, dy);
    }

    public static Component hudToggleHintText() {
        String keyName = keyToggleTopDown != null
                ? keyToggleTopDown.getTranslatedKeyMessage().getString()
                : "U";
        String key = STATE.isEnabled()
                ? "hud.ballsports.view_hint.first_person"
                : "hud.ballsports.view_hint.topdown";
        return Component.translatable(key, keyName);
    }

    public static Component hudZoomHintText() {
        if (ZOOM.isZoomed()) {
            String mult = String.format(java.util.Locale.ROOT, "%.2f", ZOOM.targetZoom())
                    .replaceAll("0+$", "")
                    .replaceAll("\\.$", "");
            return Component.translatable("hud.ballsports.view_hint.zoom_level", mult);
        }
        return Component.translatable("hud.ballsports.view_hint.zoom");
    }

    public static CameraOverride computeCameraOverride(BlockGetter area,
                                                      Entity focusedEntity,
                                                      boolean thirdPerson,
                                                      Vec3 vanillaPos,
                                                      float vanillaYaw,
                                                      float vanillaPitch) {
        long now = System.nanoTime();
        double dt = lastFrameNanos == 0L
                ? 0.016D
                : Mth.clamp((now - lastFrameNanos) * 1.0e-9D, 0.001D, 0.05D);
        lastFrameNanos = now;

        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null || focusedEntity != mc.player) return null;
        route(mc);
        partyBlend=0;
        overviewFov=0;
        CameraOverride raisedSeat = null;
        Entity chair = focusedEntity.getVehicle();
        // A scaled-down player's eye can be below the tiles or project two rows onto each other.
        if (!thirdPerson && (chair instanceof XiangqiSeatEntity || chair instanceof CardSeatEntity
                || chair instanceof MahjongSeatEntity) && vanillaPos.y < chair.getY() + SEATED_EYE_HEIGHT - 1.0e-4) {
            double y = chair.getY() + SEATED_EYE_HEIGHT;
            double ceiling = probeCeilingY(mc.level, focusedEntity, vanillaPos.x, vanillaPos.y, vanillaPos.z, y + .15);
            y = Math.min(y, ceiling - .15);
            if (y > vanillaPos.y) {
                vanillaPos = new Vec3(vanillaPos.x, y, vanillaPos.z);
                raisedSeat = new CameraOverride(vanillaPos.x, y, vanillaPos.z, vanillaYaw, vanillaPitch);
            }
        }
        CardTableBlockEntity air=AirClient.seated(mc);
        if (air!=null) {
            AIR.step(dt);
            PartyAnimation party=air.party==null?null:PartyAnimation.sample(air,air.party,
                    mc.getDeltaTracker().getGameTimeDeltaPartialTick(false));
            float blend=party==null?0:(float)party.blend(air.party);
            partyBlend=blend;
            if (AIR.raised<.001 && blend==0) return raisedSeat;
            Vec3 center=Vec3.atBottomCenterOf(air.getBlockPos());
            Vec3 side=mc.player.position().subtract(center).multiply(1,0,1).normalize();
            float yaw=(float)Math.toDegrees(Math.atan2(side.x,-side.z));
            yaw+=(float)AIR.yaw;
            side=side.yRot((float)-Math.toRadians(AIR.yaw));
            Vec3 right=new Vec3(side.z,0,-side.x);
            float pitch=Mth.lerp((float)AIR.vertical,68.6f,90);
            double surface=center.y+BoardMotion.SURFACE;
            double desiredHeight=Mth.lerp(AIR.vertical,2.64,2.83)-BoardMotion.SURFACE;
            double height=desiredHeight;
            Vec3 focus=center.add(right.scale(airX)).add(side.scale(airY));
            Vec3 target=focus.add(side.scale(height/Math.tan(Math.toRadians(pitch))));
            if (area instanceof Level && blend<1) {
                double ceiling=probeCeilingY((Level)area,focusedEntity,target.x,surface+.15,target.z,surface+height+.15);
                height=TableTopDownMath.clampHeightForCeiling(surface,desiredHeight,ceiling,.15);
                pitch=TableTopDownMath.boardPitch(pitch,height,desiredHeight);
                target=focus.add(side.scale(height/Math.tan(Math.toRadians(pitch))));
            }
            target=target.add(0,BoardMotion.SURFACE+height,0);
            double extent=BoardMotion.SCALE*(Math.abs(side.x)+Math.abs(side.z));
            int guiHeight=mc.getWindow().getGuiScaledHeight();
            double width=BoardHud.Layout.boardWidthFraction(mc.getWindow().getGuiScaledWidth(),guiHeight);
            double visibleHeight=BoardHud.Layout.boardHeightFraction(guiHeight);
            overviewFov=TableTopDownMath.overviewFov(extent,extent,height,pitch,0,aspect(mc)*width/.9,visibleHeight,
                    height < desiredHeight ? 145 : 115);
            Vec3 eye=vanillaPos.lerp(target,AIR.raised);
            float aim=Mth.rotLerp((float)AIR.raised,vanillaYaw,yaw);
            pitch=Mth.lerp((float)AIR.raised,vanillaPitch,pitch);
            if (blend>0) {
                MinigameCameraPreset p=MinigameCameraPreset.values()[air.party.arena.game];
                float rot=(float)AirClient.rotation(air);
                Vec3 offset=new Vec3(party.track(p),1.09+p.height,p.distance).yRot(-rot);
                eye=eye.lerp(center.add(offset),blend);
                aim=Mth.rotLerp(blend,aim,(float)MinigameCameraPreset.yaw(rot));
                pitch=Mth.lerp(blend,pitch,(float)p.pitch);
            }
            return new CameraOverride(eye.x,eye.y,eye.z,aim,pitch);
        }
        DRAG.step(dt);
        STATE.stepBlend(dt, thirdPersonOrbit || spectatorOrbit);
        if (STATE.blend() <= 1.0e-4F || zoomTablePos == null || !mc.level.hasChunkAt(zoomTablePos)) {
            lastTargetPose = null;
            return raisedSeat;
        }

        TableTopDownMath.Pose targetPose = computeTargetPoseForCurrentSeat(mc, area, focusedEntity);
        if (targetPose == null) {
            targetPose = lastTargetPose;
        } else {
            lastTargetPose = targetPose;
        }
        if (targetPose == null) {
            return null;
        }

        float s = STATE.smoothBlend();
        Vec3 targetPos = new Vec3(targetPose.x, targetPose.y, targetPose.z);
        Vec3 blendedPos = vanillaPos.lerp(targetPos, s);
        float blendedYaw = Mth.rotLerp(s, vanillaYaw, targetPose.yaw);
        float blendedPitch = Mth.lerp(s, vanillaPitch, targetPose.pitch);

        return new CameraOverride(blendedPos.x, blendedPos.y, blendedPos.z, blendedYaw, blendedPitch);
    }

    private static void syncSession(Minecraft mc) {
        if (mc == null || mc.level == null || mc.player == null) {
            STATE.updateSession(false, KIND_NONE, 0, 0, 0, -1);
            resetZoom();
            return;
        }
        boolean prevSeated = STATE.isSeated();
        int prevKind = STATE.tableKind();
        int prevSeat = STATE.seatIndex();
        Entity vehicle = mc.player.getVehicle();
        if (vehicle instanceof MahjongSeatEntity) {
            MahjongSeatEntity seatEnt = (MahjongSeatEntity) vehicle;
            BlockPos pos = seatEnt.getTablePos();
            if (pos != null && mc.level.hasChunkAt(pos)) {
                BlockEntity be = LoadedBlocks.entity(mc.level, pos);
                if (be instanceof MahjongTableBlockEntity && !be.isRemoved()) {
                    int seatIdx = seatEnt.getSeatIndex();
                    STATE.updateSession(true, KIND_MAHJONG, pos.getX(), pos.getY(), pos.getZ(), seatIdx);
                    if (!prevSeated || prevKind != KIND_MAHJONG || prevSeat != seatIdx
                            || zoomSpectator || !pos.equals(zoomTablePos)) {
                        resetControls();
                    }
                    zoomTablePos = pos;
                    zoomTableKind = KIND_MAHJONG;
                    zoomSpectator = false;
                    return;
                }
            }
        } else if (vehicle instanceof CardSeatEntity) {
            CardSeatEntity seatEnt = (CardSeatEntity) vehicle;
            BlockPos seatCenter = seatEnt.center();
            CardTableBlockEntity table = (seatCenter != null && mc.level.hasChunkAt(seatCenter)) ? seatEnt.table() : null;
            if (table != null && !table.isRemoved()) {
                int seatIdx = table.seat(mc.player.getUUID());
                if (seatIdx >= 0) {
                    BlockPos pos = table.getBlockPos();
                    STATE.updateSession(true, KIND_CARD, pos.getX(), pos.getY(), pos.getZ(), seatIdx);
                    if (!prevSeated || prevKind != KIND_CARD || prevSeat != seatIdx
                            || zoomSpectator || !pos.equals(zoomTablePos)) {
                        resetControls();
                    }
                    zoomTablePos = pos;
                    zoomTableKind = KIND_CARD;
                    zoomSpectator = false;
                    return;
                }
            }
        } else if (vehicle instanceof XiangqiSeatEntity) {
            XiangqiSeatEntity seatEnt = (XiangqiSeatEntity) vehicle;
            BlockPos pos = seatEnt.getTablePos();
            if (pos != null && mc.level.hasChunkAt(pos)) {
                BlockEntity be = LoadedBlocks.entity(mc.level, pos);
                if (be instanceof XiangqiTableBlockEntity && !be.isRemoved()) {
                    STATE.updateSession(true, KIND_XIANGQI, pos.getX(), pos.getY(), pos.getZ(), seatEnt.getSeatIndex());
                    if (!prevSeated || prevKind != KIND_XIANGQI || prevSeat != seatEnt.getSeatIndex()
                            || zoomSpectator || !pos.equals(zoomTablePos)) resetControls();
                    zoomTablePos = pos;
                    zoomTableKind = KIND_XIANGQI;
                    zoomSpectator = false;
                    return;
                }
            }
        }
        STATE.updateSession(false, KIND_NONE, 0, 0, 0, -1);
        if (prevSeated) {
            resetZoom();
            return;
        }
        if (zoomSpectator && zoomTablePos != null) {
            if (!isSpectatorSessionValid(mc, zoomTablePos, zoomTableKind)) {
                resetZoom();
            }
        }
    }

    private static final class FoundTable {
        final BlockPos pos;
        final int kind;

        FoundTable(BlockPos pos, int kind) {
            this.pos = pos;
            this.kind = kind;
        }
    }

    private static FoundTable findSpectatedTable(Minecraft mc) {
        if (mc.hitResult instanceof BlockHitResult && mc.hitResult.getType() == HitResult.Type.BLOCK) {
            FoundTable hit = resolveWatchableTableAt(mc, ((BlockHitResult) mc.hitResult).getBlockPos());
            if (hit != null) {
                return hit;
            }
        }
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getViewVector(1.0F);
        BlockHitResult ray = mc.level.clip(new ClipContext(
                eye,
                eye.add(look.scale(SPECTATOR_MAX_DIST)),
                ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE,
                mc.player));
        if (ray.getType() == HitResult.Type.BLOCK) {
            return resolveWatchableTableAt(mc, ray.getBlockPos());
        }
        return null;
    }

    private static FoundTable resolveWatchableTableAt(Minecraft mc, BlockPos hitPos) {
        if (hitPos == null || !mc.level.hasChunkAt(hitPos)) {
            return null;
        }
        BlockState st = LoadedBlocks.stateOrAir(mc.level, hitPos);
        BlockPos center = null;
        int kind = KIND_NONE;
        if (st.getBlock() instanceof XiangqiTableBlock) {
            center = hitPos;
            kind = KIND_XIANGQI;
        } else if (st.getBlock() instanceof XiangqiTablePartBlock) {
            center = XiangqiTablePartBlock.centerPosOf(hitPos, st);
            kind = KIND_XIANGQI;
        } else if (st.getBlock() instanceof MahjongTableBlock) {
            center = hitPos;
            kind = KIND_MAHJONG;
        } else if (st.getBlock() instanceof MahjongTablePartBlock) {
            center = MahjongTablePartBlock.centerPosOf(hitPos, st);
            kind = KIND_MAHJONG;
        } else if (st.getBlock() instanceof CardTableBlock) {
            center = hitPos;
            kind = KIND_CARD;
        } else if (st.getBlock() instanceof CardTablePartBlock) {
            center = CardTablePartBlock.centerPosOf(hitPos, st);
            kind = KIND_CARD;
        }
        if (center == null || mc.player.distanceToSqr(Vec3.atCenterOf(center)) > SPECTATOR_MAX_DIST_SQ) {
            return null;
        }
        return isWatchableTable(mc, center, kind) ? new FoundTable(center, kind) : null;
    }

    private static boolean isWatchableTable(Minecraft mc, BlockPos center, int kind) {
        if (center == null || mc.level == null || !mc.level.hasChunkAt(center)) {
            return false;
        }
        BlockEntity be = LoadedBlocks.entity(mc.level, center);
        if (be == null || be.isRemoved()) {
            return false;
        }
        if (kind == KIND_XIANGQI && be instanceof XiangqiTableBlockEntity) {
            return ((XiangqiTableBlockEntity)be).playing();
        }
        if (kind == KIND_MAHJONG && be instanceof MahjongTableBlockEntity) {
            MahjongClientView view = MahjongNetwork.getClientView(center);
            return view != null && view.getPhase() != GamePhase.INIT;
        }
        if (kind == KIND_CARD && be instanceof CardTableBlockEntity) {
            CardTableBlockEntity card = (CardTableBlockEntity) be;
            return card.playing() || card.display() != null;
        }
        return false;
    }

    private static boolean isSpectatorSessionValid(Minecraft mc, BlockPos center, int kind) {
        if (mc.gui.screen() instanceof io.github.hiroaaaa.ballsports.card.client.CardScreen) {
            return kind == KIND_CARD && center.equals(((io.github.hiroaaaa.ballsports.card.client.CardScreen)mc.gui.screen()).tablePos())
                    && mc.player.distanceToSqr(Vec3.atCenterOf(center)) <= SPECTATOR_MAX_DIST_SQ;
        }
        if (mc.gui.screen() instanceof XiangqiRoundScreen) {
            return kind == KIND_XIANGQI && center.equals(((XiangqiRoundScreen)mc.gui.screen()).tablePos())
                    && mc.player.distanceToSqr(Vec3.atCenterOf(center)) <= SPECTATOR_MAX_DIST_SQ;
        }
        if (mc.gui.screen() instanceof RoundScreen) {
            RoundScreen rs = (RoundScreen) mc.gui.screen();
            return kind == KIND_CARD && center.equals(rs.tablePos())
                    && mc.player.distanceToSqr(Vec3.atCenterOf(center)) <= SPECTATOR_MAX_DIST_SQ;
        }
        if (mc.gui.screen() != null) {
            return false;
        }
        return isSpectatorViewStillValid(mc, center, kind);
    }

    private static boolean isSpectatorViewStillValid(Minecraft mc, BlockPos center, int kind) {
        if (center == null || mc.player == null || mc.level == null) {
            return false;
        }
        if (mc.player.distanceToSqr(Vec3.atCenterOf(center)) > SPECTATOR_MAX_DIST_SQ) {
            return false;
        }
        if (!isWatchableTable(mc, center, kind)) {
            return false;
        }
        Vec3 toTable = Vec3.atCenterOf(center).subtract(mc.player.getEyePosition());
        double len = toTable.length();
        if (len < 1.0e-4D) {
            return true;
        }
        Vec3 look = mc.player.getViewVector(1.0F);
        return look.dot(toTable.scale(1.0D / len)) >= 0.15D;
    }

    private static TableTopDownMath.Pose computeTargetPoseForCurrentSeat(Minecraft mc,
                                                                        BlockGetter area,
                                                                        Entity focusedEntity) {
        if (mc == null || mc.player == null || (!STATE.isSeated() && !zoomSpectator)) {
            return null;
        }
        Entity vehicle = mc.player.getVehicle();
        double centerX;
        double feltY;
        double centerZ;
        float seatFacingYaw;
        double desiredHeight;
        float basePitch;
        double lookBias;
        boolean mahjongAimPan;

        if (zoomSpectator) {
            centerX = zoomTablePos.getX() + 0.5D;
            centerZ = zoomTablePos.getZ() + 0.5D;
            feltY = zoomTablePos.getY() + (zoomTableKind == KIND_XIANGQI ? XiangqiBoardPicking.PICK_PLANE_Y_OFFSET : 0.96D);
            seatFacingYaw = mc.player.getYRot();
            desiredHeight = zoomTableKind == KIND_CARD ? TableTopDownMath.CARD_DESIRED_HEIGHT : TableTopDownMath.XIANGQI_DESIRED_HEIGHT;
            basePitch = zoomTableKind == KIND_CARD ? TableTopDownMath.CARD_BASE_PITCH : TableTopDownMath.XIANGQI_BASE_PITCH;
            lookBias = 0;
            mahjongAimPan = false;
        } else if (vehicle instanceof MahjongSeatEntity) {
            MahjongSeatEntity seatEnt = (MahjongSeatEntity) vehicle;
            BlockPos pos = seatEnt.getTablePos();
            centerX = pos.getX() + 0.5D;
            feltY = pos.getY() + MahjongTableLayout.FELT_TOP_Y;
            centerZ = pos.getZ() + 0.5D;
            seatFacingYaw = MahjongSeatEntity.seatFacingYaw(seatEnt.getSeatIndex());
            desiredHeight = TableTopDownMath.MAHJONG_DESIRED_HEIGHT;
            basePitch = TableTopDownMath.MAHJONG_BASE_PITCH;
            lookBias = 0.16D;
            mahjongAimPan = true;
        } else if (vehicle instanceof CardSeatEntity) {
            CardSeatEntity seatEnt = (CardSeatEntity) vehicle;
            BlockPos pos = seatEnt.center();
            centerX = pos.getX() + 0.5D;
            feltY = pos.getY() + 0.96D;
            centerZ = pos.getZ() + 0.5D;
            seatFacingYaw = seatEnt.getYRot();
            desiredHeight = TableTopDownMath.CARD_DESIRED_HEIGHT;
            basePitch = TableTopDownMath.CARD_BASE_PITCH;
            lookBias = 0.12D;
            mahjongAimPan = false;
        } else if (vehicle instanceof XiangqiSeatEntity) {
            XiangqiSeatEntity seatEnt = (XiangqiSeatEntity) vehicle;
            BlockPos pos = seatEnt.getTablePos();
            centerX = pos.getX() + 0.5D;
            feltY = pos.getY() + XiangqiBoardPicking.PICK_PLANE_Y_OFFSET;
            centerZ = pos.getZ() + 0.5D;
            Direction facing = Direction.SOUTH;
            if (area instanceof net.minecraft.world.level.Level && ((net.minecraft.world.level.Level) area).hasChunkAt(pos) && area.getBlockState(pos).hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
                facing = area.getBlockState(pos).getValue(BlockStateProperties.HORIZONTAL_FACING);
            }
            seatFacingYaw = TableTopDownMath.xiangqiSeatFacingYaw(
                    facing.getStepX(), facing.getStepZ(), seatEnt.getSeatIndex());
            desiredHeight = TableTopDownMath.XIANGQI_DESIRED_HEIGHT;
            basePitch = TableTopDownMath.XIANGQI_BASE_PITCH;
            lookBias = 0;
            mahjongAimPan = false;
        } else {
            return null;
        }

        seatFacingYaw += DRAG.yaw();
        // First compute nominal XZ without ceiling clamping so we can probe ceiling directly above camera too
        TableTopDownMath.Pose nominal = TableTopDownMath.computeTopDownPose(
                centerX, feltY, centerZ, seatFacingYaw, desiredHeight, Double.POSITIVE_INFINITY,
                TableTopDownMath.DEFAULT_CEILING_MARGIN, basePitch, lookBias,
                STATE.focusX(), STATE.focusZ(), mahjongAimPan);

        double ceilingY = Double.POSITIVE_INFINITY;
        if (area instanceof Level) {
            Level world = (Level) area;
            double maxProbeY = feltY + desiredHeight + TableTopDownMath.DEFAULT_CEILING_MARGIN + 0.65D;
            ceilingY = Math.min(ceilingY, probeCeilingY(world, focusedEntity, centerX, feltY + 0.15D, centerZ, maxProbeY));
            ceilingY = Math.min(ceilingY, probeCeilingY(world, focusedEntity, nominal.x, feltY + 0.15D, nominal.z, maxProbeY));
        }

        TableTopDownMath.Pose pose = TableTopDownMath.computeTopDownPose(
                centerX, feltY, centerZ, seatFacingYaw, desiredHeight, ceilingY,
                TableTopDownMath.DEFAULT_CEILING_MARGIN, basePitch, lookBias,
                STATE.focusX(), STATE.focusZ(), mahjongAimPan);

        // Orbit about the current aim point, keeping the viewing distance fixed.
        float pitch = DRAG.pitch(pose.pitch);
        double[] oldDir = TableTopDownMath.lookDirectionFromYawPitch(pose.yaw, pose.pitch);
        double[] newDir = TableTopDownMath.lookDirectionFromYawPitch(pose.yaw, pitch);
        double aimHeight = mahjongAimPan ? .055 : 0;
        double distance = (pose.effectiveHeight - aimHeight) / -oldDir[1];
        double h = Math.max(TableTopDownMath.MIN_SAFE_HEIGHT, aimHeight - distance * newDir[1]);
        pose = new TableTopDownMath.Pose(pose.x + distance * (oldDir[0] - newDir[0]), feltY + h,
                pose.z + distance * (oldDir[2] - newDir[2]), pose.yaw, pitch, h);

        if (area instanceof Level) {
            Level world = (Level) area;
            Vec3 rayStart = new Vec3(centerX, feltY + 0.28D, centerZ);
            Vec3 camTarget = new Vec3(pose.x, pose.y, pose.z);
            BlockHitResult los = world.clip(new ClipContext(
                    rayStart, camTarget,
                    ClipContext.Block.VISUAL,
                    ClipContext.Fluid.NONE,
                    focusedEntity));
            if (los.getType() == HitResult.Type.BLOCK) {
                Vec3 safe = rayStart.lerp(los.getLocation(), 0.85D);
                double safeY = Math.max(feltY + TableTopDownMath.MIN_SAFE_HEIGHT,
                        Math.min(pose.y, los.getLocation().y - TableTopDownMath.DEFAULT_CEILING_MARGIN));
                pose = new TableTopDownMath.Pose(safe.x, safeY, safe.z, pose.yaw, pose.pitch, safeY - feltY);
            }
        }
        if (STATE.isSeated()) {
            double yaw = Math.toRadians(pose.yaw);
            double extent = zoomTableKind == KIND_XIANGQI ? Math.hypot(XiangqiVfx.BOARD_WIDTH, XiangqiVfx.BOARD_DEPTH) * .5
                    : mahjongAimPan ? MahjongTableLayout.TABLE_HALF * (Math.abs(Math.sin(yaw)) + Math.abs(Math.cos(yaw))) : 1.5;
            overviewFov = TableTopDownMath.overviewFov(extent, extent, pose.effectiveHeight - aimHeight,
                    pose.pitch, lookBias, aspect(mc), zoomTableKind == KIND_CARD ? .8 : .66,
                    mahjongAimPan && pose.effectiveHeight < desiredHeight ? 145 : 115);
        }
        return pose;
    }

    private static double aspect(Minecraft mc) {
        return (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
    }

    private static double probeCeilingY(Level world, Entity entity, double x, double startY, double z, double endY) {
        BlockHitResult hit = world.clip(new ClipContext(
                new Vec3(x, startY, z),
                new Vec3(x, endY, z),
                ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE,
                entity));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return hit.getLocation().y;
        }
        return Double.POSITIVE_INFINITY;
    }
}
