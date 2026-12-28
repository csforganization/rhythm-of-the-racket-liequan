package io.github.hiroaaaa.ballsports.sport.volleyball.client;
import com.mojang.math.Axis;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballState;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyLayout;
import io.github.hiroaaaa.ballsports.core.client.BallSportsClientSettings;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardMatchRegistry;
import io.github.hiroaaaa.ballsports.core.match.ScoreboardBlockEntity;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleyballItem;
import net.minecraft.world.entity.player.Input;

import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache;
import io.github.hiroaaaa.ballsports.core.client.EntityAnimCache.BonePose;
import io.github.hiroaaaa.ballsports.core.net.ModNetworking;
import io.github.hiroaaaa.ballsports.sport.volleyball.VolleyballEntity;
import io.github.hiroaaaa.ballsports.sport.volleyball.core.VolleyballMatchLogic.Shot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.model.player.PlayerModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;


public final class VolleyClient {
    public static void animate(BonePose out, int type, float w, float f, float fo, float env) {
        switch (Shot.values()[type]) {
            case TOSS:
                out.leftArmRotX = -2.4F*env;
                out.rightArmRotX = .7F*env;
                break;
            case SERVE:
            case SPIKE:
                out.rightArmRotX = -3.5F*w - 1.7F*f + .4F*fo;
                out.leftArmRotX = -1.6F*w;
                out.bodyRotY = .48F*(w-f);
                out.bodyRotX = .38F*f-.19F*w;
                out.rightForeArmRotX = -.8F*w;
                break;
            case DIVE_LEFT:
            case DIVE_RIGHT:
                out.rightArmRotX = out.leftArmRotX = -1.64F*env;
                out.rightArmRotY = -.32F*env;
                out.leftArmRotY = .32F*env;
                out.bodyRotX = 1.26F*env;
                break;
            case BUMP:
                out.rightArmRotX = out.leftArmRotX = -1.47F*env;
                out.rightArmRotY = -.29F*env;
                out.leftArmRotY = .29F*env;
                out.bodyRotX = .24F*env;
                break;
            case SET:
                out.rightArmRotX = out.leftArmRotX = -2.54F*env;
                out.rightForeArmRotX = out.leftForeArmRotX = -.54F*w;
                break;
            case BLOCK:
                out.rightArmRotX = out.leftArmRotX = -3.04F*env;
                out.rightArmRotZ = .17F*env;
                out.leftArmRotZ = -.17F*env;
                break;
        }
    }

    private static float diveYaw;
    private static int tier = 6, remaining;
    private static boolean jumpHeld, suppressJump, useHeld;
    private static VolleyballEntity hudBall, playedBall;
    private static boolean inMatch;

    public static void resetDive() {
        remaining = 0;
        diveYaw = 0;
        jumpHeld = suppressJump = useHeld = inMatch = false;
        hudBall = playedBall = null;
    }

    public static void cancelDive() {
        // Cancel only the current action. Keep the recovery timer in step with the server.
        if (remaining>VolleyballMatchLogic.RECOVERY && Minecraft.getInstance().player!=null)
            ModNetworking.sendVolley(tier,VolleyballMatchLogic.CANCEL_DIVE,0);
        diveYaw = 0;
        suppressJump = false;
    }

    public static Input keyboard(Input input) {
        Minecraft mc = Minecraft.getInstance();
        if (remaining>0) remaining--;
        if (diveYaw!=0 && (remaining<=VolleyballMatchLogic.RECOVERY || !active())) diveYaw = 0;
        boolean edge = input.jump() && !jumpHeld;
        jumpHeld = input.jump();
        if (!jumpHeld) suppressJump = false;
        if (edge && active() && !mc.player.isPassenger() && !mc.player.getAbilities().flying) {
            int side = VolleyballMatchLogic.dive(BallSportsClientSettings.diveEnabled(),true,mc.player.onGround(),
                    remaining,true,input.left(),input.right());
            if (side!=0) {
                playedBall = hudBall;
                suppressJump = true;
                remaining = VolleyballMatchLogic.DIVE + VolleyballMatchLogic.RECOVERY;
                int forward = (input.forward() ? 1 : 0)-(input.backward() ? 1 : 0);
                diveYaw = VolleyballMatchLogic.diveYaw(side,forward);
                ModNetworking.sendVolley(tier,side>0 ? 2 : 3,forward);
            }
        }
        if (suppressJump && active() && BallSportsClientSettings.diveEnabled()) {
            return new Input(input.forward(), input.backward(), input.left(), input.right(), false, input.shift(), input.sprint());
        }
        suppressJump = false;
        return input;
    }

    public static boolean use(Minecraft mc) {
        if (mc.player==null || mc.gui.screen()!=null) return false;
        if (useHeld) return active() || mc.player.getMainHandItem().getItem() instanceof VolleyballItem;
        if (active()) {
            playedBall = hudBall;
            ModNetworking.sendVolley(tier,1,0);
        } else {
            InteractionHand hand = mc.player.getMainHandItem().getItem() instanceof VolleyballItem ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            if (!(mc.player.getItemInHand(hand).getItem() instanceof VolleyballItem)) return false;
            mc.gameMode.useItem(mc.player,hand);
        }
        useHeld = true;
        return true;
    }

    public static VolleyLayout layout(Minecraft mc) {
        return new VolleyLayout(mc.getWindow().getGuiScaledWidth(),mc.getWindow().getGuiScaledHeight(),
                ScoreboardMatchRegistry.findActiveMatchForParticipant(mc.level,mc.player.getUUID())!=null);
    }

    private static boolean canPlay(Minecraft mc) {
        return mc.player != null && mc.level != null && mc.gui.screen() == null && mc.gui.overlay() == null
                && !mc.player.isPassenger() && mc.player.isAlive() && !mc.player.isSpectator()
                && (mc.player.getMainHandItem().isEmpty() || mc.player.getMainHandItem().getItem() instanceof VolleyballItem);
    }

    // Proximity enables a return, but a passer-by is not a participant until they play the ball.
    public static void updateHud(Minecraft mc) {
        if (!mc.options.keyUse.isDown()) useHeld = false;
        boolean available = canPlay(mc);
        hudBall = available ? VolleyballEntity.nearby(mc.player) : null;
        if (playedBall != hudBall) playedBall = null;
        ScoreboardBlockEntity board = available
                ? ScoreboardMatchRegistry.findActiveMatchForParticipant(mc.level, mc.player.getUUID()) : null;
        inMatch = board != null && board.isVolley();
    }

    public static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        return canPlay(mc) && hudBall != null && hudBall.level() == mc.level && !hudBall.dead();
    }

    public static boolean playing(Minecraft mc) {
        return canPlay(mc) && (inMatch || active() && (hudBall == playedBall || hudBall.servedBy(mc.player)));
    }

    public static void selectTier(int next) {
        playedBall = hudBall;
        tier = VolleyballState.tier(tier, true, next, 0);
    }

    public static boolean scroll(double delta) {
        if (delta == 0 || !active()) return false;
        playedBall = hudBall;
        tier = VolleyballState.tier(tier,true,0,delta);
        return true;
    }

    public static boolean attack() {
        if (!active()) return false;
        playedBall = hudBall;
        ModNetworking.sendVolley(tier,0,0);
        return true;
    }

    public static boolean hud(Minecraft mc, GuiGraphicsExtractor ctx, int x) {
        if (!playing(mc)) return false;
        VolleyballEntity ball = active() ? hudBall : null;
        int y = layout(mc).power.top;
        if (ball == null) {
            ScoreboardBlockEntity board = ScoreboardMatchRegistry.findActiveMatchForParticipant(mc.level,mc.player.getUUID());
            if (board==null || !board.isVolley()) return false;
            if (board.getPhase()==ScoreboardBlockEntity.PHASE_PLAYING && mc.player.getUUID().equals(board.getCurrentServerUuid())) {
                for (int i=0;i<mc.player.getInventory().getContainerSize();i++) {
                    if (MatchBallHelper.matchesSession(mc.player.getInventory().getItem(i),board.getBlockPos(),board.getMatchSession())) {
                        ctx.centeredText(mc.font,Component.translatable("volley.turn"),x,y,0xFFFFCC40);
                        break;
                    }
                }
            }
            return true;
        }
        if (BallSportsClientSettings.diveEnabled()) {
            Component status = remaining==0 ? Component.translatable("volley.dive")
                    : Component.translatable("volley.cooldown",(remaining+1)/2/10.0);
            ctx.centeredText(mc.font,status,x,y+20,0xFF91E7FF);
        }
        String key = ball.shot()==Shot.TOSS ? "toss" : ball.spikeReady(mc.player) ? "spike" : "ready";
        ctx.centeredText(mc.font,Component.translatable("volley."+key,tier,Math.round(tier*100F/9),ball.touches()),x,y,0xFFFFFFFF);
        for (int i=0;i<9;i++) ctx.fill(x-54+i*12,y+12,x-44+i*12,y+16,i<tier ? 0xFFFFCC40 : 0x990B2446);
        return true;
    }

    private static BonePose pose(AbstractClientPlayer p) {
        BonePose pose = EntityAnimCache.sample(p.getId());
        if (pose!=null && (pose.sportType==16 || pose.sportType==17) && p==Minecraft.getInstance().player
                && (!BallSportsClientSettings.diveEnabled() || diveYaw==0)) return null;
        return pose != null && pose.swingActive && pose.sportType>=10 && pose.sportType<18 ? pose : null;
    }

    public static float cameraYaw() { return diveYaw; }

    public static float dip(float delta) {
        if (diveYaw==0) return 0;
        return VolleyballMatchLogic.diveEnvelope((VolleyballMatchLogic.DIVE+VolleyballMatchLogic.RECOVERY-remaining+delta)
                / VolleyballMatchLogic.DIVE);
    }

    public static boolean apply(AbstractClientPlayer p, PlayerModel m) {
        BonePose a = pose(p);
        if (a == null) return false;
        m.rightArm.xRot = a.rightArmRotX;
        m.leftArm.xRot = a.leftArmRotX;
        m.rightArm.yRot = a.rightArmRotY;
        m.leftArm.yRot = a.leftArmRotY;
        m.rightArm.zRot = a.rightArmRotZ;
        m.leftArm.zRot = a.leftArmRotZ;
        m.body.xRot = a.bodyRotX;
        m.body.yRot = a.bodyRotY;
        if (a.sportType>=16) {
            float e = a.swingEnvelope;
            m.body.zRot = (a.sportType==16 ? -.32F : .32F)*e;
            m.head.y = m.body.y = 14*e;
            m.head.z = m.body.z = -7*e;
            m.rightArm.y = m.leftArm.y = 2+13*e;
            m.rightArm.z = m.leftArm.z = -7*e;
            m.rightLeg.y = m.leftLeg.y = 12+6*e;
            m.rightLeg.z = m.leftLeg.z = 4*e;
            m.rightLeg.xRot = m.leftLeg.xRot = 1.25F*e;
        }
        m.rightLeg.xRot += .19F*a.swingEnvelope;
        m.leftLeg.xRot -= .19F*a.swingEnvelope;
        return true;
    }

    public static boolean first(AbstractClientPlayer p, PoseStack m, SubmitNodeCollector buffers, int light) {
        BonePose a = pose(p);
        if (a == null || p.isInvisible()) return false;
        AvatarRenderer<?> renderer = (AvatarRenderer<?>)Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(p);
        for (int sign=-1;sign<=1;sign+=2) {
            float angle = sign>0 ? a.rightArmRotX : a.leftArmRotX;
            m.pushPose();
            m.translate(sign*(.34-.14*a.swingEnvelope),-.55-.17*angle,-.62);
            if (a.sportType>=16) {
                m.translate(-sign*.08*a.swingEnvelope,0,-.21*a.swingEnvelope);
                m.mulPose(Axis.ZP.rotation((a.sportType==16 ? .1F : -.1F)*a.swingEnvelope));
            }
            if (a.sportType == 14) m.translate(0,.018*Math.sin(16*a.swingProgress)*a.swingEnvelope,0);
            m.mulPose(Axis.XP.rotation(-1.25F-angle*.2F));
            m.mulPose(Axis.YP.rotation(-sign*.32F));
            m.scale(.8F,.8F,.8F);
            if (sign>0) renderer.renderRightHand(m, buffers, light, p.getSkin().body().texturePath(),
                    p.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.RIGHT_SLEEVE));
            else renderer.renderLeftHand(m, buffers, light, p.getSkin().body().texturePath(),
                    p.isModelPartShown(net.minecraft.world.entity.player.PlayerModelPart.LEFT_SLEEVE));
            m.popPose();
        }
        return true;
    }
}
