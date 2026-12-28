package io.github.hiroaaaa.ballsports.whacamole.client;

import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.core.util.LoadedBlocks;
import io.github.hiroaaaa.ballsports.mixin.HudAccessor;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMole;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMoleMachineBlock;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMoleMachineBlockEntity;
import io.github.hiroaaaa.ballsports.whacamole.WhacAMoleNet;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleEngine;
import io.github.hiroaaaa.ballsports.whacamole.core.WhacAMoleGeometry;
import io.github.hiroaaaa.ballsports.whacamole.item.ToyHammerItem;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Client bootstrap for Whac-A-Mole networking, BER registration, aim ring lookup,
 * and client-side particle/animation triggers.
 */
public final class WhacAMoleClient {
    private static BlockPos aimedPos;
    private static int aimedHole = -1;
    private static final WhacAMolePrompt PROMPT = new WhacAMolePrompt();

    private WhacAMoleClient() {
    }

    public static void register() {
        BallSportsServices.client().registerBlockEntityRenderer(
                () -> WhacAMole.MACHINE_TYPE, WhacAMoleMachineRenderer::new);

        BallSportsServices.client().registerS2C(WhacAMoleNet.S2C_SYNC, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final boolean running = buf.readBoolean();
            final int modeId = buf.readByte();
            final int phaseId = buf.readByte();
            final int remTicks = buf.readVarInt();
            final int scoreA = buf.readVarInt();
            final int scoreB = buf.readVarInt();
            final int combo = buf.readVarInt();
            final int maxCombo = buf.readVarInt();
            final int resTicks = buf.readVarInt();
            final boolean fever = buf.readBoolean();
            final int maidEntId = buf.readInt();
            final int maidActId = buf.readByte();
            final int maidHole = buf.readByte();
            final int[] stages = new int[WhacAMoleEngine.GRID_SIZE];
            final int[] types = new int[WhacAMoleEngine.GRID_SIZE];
            final boolean[] helmets = new boolean[WhacAMoleEngine.GRID_SIZE];
            final int[] stateTicks = new int[WhacAMoleEngine.GRID_SIZE];
            final int[] stayTicks = new int[WhacAMoleEngine.GRID_SIZE];
            final int[] flyTicks = new int[WhacAMoleEngine.GRID_SIZE];
            for (int i = 0; i < WhacAMoleEngine.GRID_SIZE; i++) {
                stages[i] = buf.readByte();
                types[i] = buf.readByte();
                helmets[i] = buf.readBoolean();
                stateTicks[i] = buf.readByte();
                stayTicks[i] = buf.readByte();
                flyTicks[i] = buf.readByte();
            }
            final Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.level == null) {
                    return;
                }
                BlockEntity be = LoadedBlocks.entity(mc.level, pos);
                if (be instanceof WhacAMoleMachineBlockEntity) {
                    ((WhacAMoleMachineBlockEntity) be).applyClientSync(
                            running, modeId, phaseId, remTicks, scoreA, scoreB,
                            combo, maxCombo, resTicks, fever, maidEntId, maidActId, maidHole,
                            stages, types, helmets, stateTicks, stayTicks, flyTicks);
                }
            });
        });

        BallSportsServices.client().registerS2C(WhacAMoleNet.S2C_HIT_FX, buf -> {
            final BlockPos pos = buf.readBlockPos();
            final int hole = buf.readByte();
            final int outcomeOrd = buf.readByte();
            buf.readVarInt(); // delta
            buf.readVarInt(); // combo
            final int attackerId = buf.readInt();
            final Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.level == null) {
                    return;
                }
                Entity attacker = mc.level.getEntity(attackerId);
                if (attacker != null) {
                    WhacAMoleClientAnimator.triggerPlayerSwing(attacker.getUUID());
                }
                if (outcomeOrd == WhacAMoleEngine.HitOutcome.HIT_BOMB.ordinal() && attacker != null) {
                    for (int i = 0; i < 6; i++) {
                        double a = (Math.PI * 2.0 * i) / 6.0;
                        mc.level.addParticle(ParticleTypes.SMOKE,
                                attacker.getX() + Math.cos(a) * 0.35,
                                attacker.getY() + attacker.getBbHeight() + 0.15,
                                attacker.getZ() + Math.sin(a) * 0.35,
                                0.0, 0.03, 0.0);
                    }
                }
                if (mc.player != null && attackerId == mc.player.getId()
                        && outcomeOrd != WhacAMoleEngine.HitOutcome.MISS.ordinal()) {
                    BlockEntity be = LoadedBlocks.entity(mc.level, pos);
                    if (be instanceof WhacAMoleMachineBlockEntity && hole >= 0 && hole < 9) {
                        WhacAMoleMachineBlockEntity m = (WhacAMoleMachineBlockEntity) be;
                        double[] off = WhacAMoleGeometry.localToWorldOffset(
                                WhacAMoleGeometry.holeLocalX(hole),
                                WhacAMoleGeometry.holeLocalZ(hole),
                                WhacAMoleMachineBlock.facingToYawDegrees(m.facing()));
                        mc.level.addParticle(ParticleTypes.CRIT,
                                pos.getX() + off[0], pos.getY() + WhacAMoleGeometry.DECK_Y + 0.25,
                                pos.getZ() + off[1], 0.0, 0.12, 0.0);
                    }
                }
            });
        });

        BallSportsServices.client().registerS2C(WhacAMoleNet.S2C_MAID_POSE, buf -> {
            final int entId = buf.readInt();
            final int actId = buf.readByte();
            final int targetHole = buf.readByte();
            final int durTicks = buf.readVarInt();
            final BlockPos machinePos = buf.readBlockPos();
            final Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.level == null) {
                    return;
                }
                WhacAMoleClientAnimator.applyMaidPacket(entId, actId, targetHole, durTicks, machinePos);
            });
        });
    }

    public static void tick(Minecraft mc) {
        BlockPos previous = aimedPos;
        updateAim(mc);
        if (previous == null || mc == null) return;
        Component message = PROMPT.current(mc.gui.hud.getGuiTicks());
        if (message == null) return;
        if (!BallSportsClientSettings.isFocusHud()) {
            PROMPT.clear();
        } else if (!previous.equals(aimedPos) || !isPlaying(mc)) {
            // A newer overlay belongs to its writer, even when we switch tools in the same tick.
            HudAccessor hud = (HudAccessor) mc.gui.hud;
            if (hud.ballsports$message() == message) hud.ballsports$messageTime(0);
            PROMPT.clear();
        }
    }

    private static void updateAim(Minecraft mc) {
        aimedPos = null;
        aimedHole = -1;
        if (mc == null || mc.level == null || mc.player == null) {
            return;
        }
        if (mc.player.tickCount % 20 == 0) WhacAMoleClientAnimator.pruneExpired();
        boolean holdingHammer = ToyHammerItem.isToyHammer(mc.player.getMainHandItem())
                || ToyHammerItem.isToyHammer(mc.player.getOffhandItem());
        HitResult hit = mc.hitResult;
        if (!(hit instanceof BlockHitResult) || hit.getType() != HitResult.Type.BLOCK) {
            return;
        }
        BlockHitResult bhr = (BlockHitResult) hit;
        BlockPos bp = bhr.getBlockPos();
        if (!LoadedBlocks.stateOrAir(mc.level, bp).is(WhacAMole.MACHINE)) {
            return;
        }
        BlockEntity be = LoadedBlocks.entity(mc.level, bp);
        if (!(be instanceof WhacAMoleMachineBlockEntity)) {
            return;
        }
        WhacAMoleMachineBlockEntity machine = (WhacAMoleMachineBlockEntity) be;
        if (!holdingHammer && !machine.isRunning()) {
            return;
        }
        int yawDeg = WhacAMoleMachineBlock.facingToYawDegrees(machine.facing());
        Vec3 hp = bhr.getLocation();
        double[] local = WhacAMoleGeometry.worldOffsetToLocal(hp.x - bp.getX(), hp.z - bp.getZ(), yawDeg);
        int hole = WhacAMoleGeometry.pickHoleFromLocal(local[0], local[1]);
        if (hole < 0) {
            hole = WhacAMoleGeometry.nearestHoleInDeck(local[0], local[1]);
        }
        // The rim and backboard keep focus without selecting an extra hole.
        aimedPos = bp;
        aimedHole = hole;
    }

    public static boolean isPlaying(Minecraft mc) {
        return aimedPos != null && mc.player != null && (ToyHammerItem.isToyHammer(mc.player.getMainHandItem())
                || ToyHammerItem.isToyHammer(mc.player.getOffhandItem()));
    }

    public static void onOverlay(Component message, int now, int duration) {
        if (isPlaying(Minecraft.getInstance()) && BallSportsClientSettings.isFocusHud()) {
            PROMPT.accept(message, now, duration);
        }
    }

    public static boolean renderPrompt(Minecraft mc, GuiGraphicsExtractor graphics) {
        return isPlaying(mc) && PROMPT.render(mc, graphics);
    }

    public static int getAimedHoleFor(BlockPos pos) {
        if (aimedPos != null && aimedPos.equals(pos)) {
            return aimedHole;
        }
        return -1;
    }

    public static void reset() {
        aimedPos = null;
        aimedHole = -1;
        PROMPT.clear();
        WhacAMoleClientAnimator.clear();
    }
}
