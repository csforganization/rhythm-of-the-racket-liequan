package io.github.hiroaaaa.ballsports.compat.maid.mahjong;

import io.github.hiroaaaa.ballsports.core.match.ParticipantNames;
import io.github.hiroaaaa.ballsports.compat.maid.MaidSportsMovement;
import com.github.tartaricacid.touhoulittlemaid.api.event.MaidPlaySoundEvent;
import com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData;
import com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongMaidBridge;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongSeatEntity;
import io.github.hiroaaaa.ballsports.mahjong.world.MahjongTableLayout;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 车万女仆（Touhou Little Maid）麻将桌软依赖桥接实现：
 * - 严格延迟至 FMLCommonSetupEvent (enqueueWork) 中通过 initDeferred() 探测并加载；
 * - 模组构造期间绝不触发任何 Class.forName；
 * - 全程使用 volatile 状态守卫，未安装车万女仆时零影响。
 */
public final class MaidMahjongCompat implements MahjongMaidBridge {

    private static volatile boolean initialized = false;
    private static volatile boolean available = false;

    private final TlmHandler handler;

    private MaidMahjongCompat(TlmHandler handler) {
        this.handler = handler;
    }

    /**
     * 仅允许在 FMLCommonSetupEvent.enqueueWork 内调用：完成女仆类的延迟探测与桥接注册。
     */
    public static void initDeferred() {
        if (initialized) {
            return;
        }
        try {
            Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.passive.EntityMaid");
            Class.forName("com.github.tartaricacid.touhoulittlemaid.entity.chatbubble.implement.TextChatBubbleData");
            Class.forName("com.github.tartaricacid.touhoulittlemaid.api.event.MaidPlaySoundEvent");
            TlmHandler handler = new TlmHandler();
            handler.registerAudioHooks();
            available = true;
            initialized = true;
            MahjongMaidBridge.register(new MaidMahjongCompat(handler));
            BallSportsMod.LOGGER.info("[ballsports] 车万女仆麻将联动桥接已于 CommonSetup 延迟就绪。");
        } catch (Throwable err) {
            available = false;
            initialized = true;
            BallSportsMod.LOGGER.warn("[ballsports] 未检测到兼容的车万女仆版本，麻将桌将自动降级为纯内置 AI 补位: {}", err.toString());
        }
    }

    @Override
    public boolean isAvailable() {
        return initialized && available && handler != null;
    }

    @Override
    public boolean isMaidEntity(Entity entity) {
        return isAvailable() && handler.isMaid(entity);
    }

    @Override
    public boolean canInviteMaid(Entity entity, Player requester) {
        return isAvailable() && handler.canInvite(entity, requester);
    }

    @Override
    public String getMaidDisplayName(Entity entity) {
        return isAvailable() ? handler.displayName(entity) : "";
    }

    @Override
    public double getMaidSeatYOffset(Entity entity) {
        return isAvailable() && handler.isMaid(entity) ? io.github.hiroaaaa.ballsports.compat.maid.MaidSeatHeight.offset(entity, MahjongTableLayout.CHAIR_SEAT_Y - MahjongTableLayout.SEAT_ENTITY_OFFSET_Y) : 0.0D;
    }

    @Override
    public void onMaidSeated(Entity entity, BlockPos tablePos, int seat) {
        if (isAvailable()) {
            handler.onSeated(entity, tablePos, seat);
        }
    }

    @Override
    public boolean isMaidBoundAtTable(Entity entity, BlockPos tablePos) {
        return isAvailable() && handler.isBoundAtTable(entity, tablePos);
    }

    @Override
    public void onMaidDismounted(Entity entity) {
        if (isAvailable()) {
            handler.onDismounted(entity);
        }
    }

    @Override
    public void onMaidTableBrokenLeave(Entity entity, BlockPos safePos) {
        if (isAvailable()) {
            handler.onTableBrokenLeave(entity, safePos);
        }
    }

    @Override
    public void setMaidVoiceMuted(Entity entity, boolean muted) {
        if (isAvailable()) {
            handler.setVoiceMuted(entity, muted);
        }
    }

    @Override
    public void triggerMaidReaction(Entity entity, MahjongMaidEvent event, String detailKey) {
        if (isAvailable()) {
            handler.triggerReaction(entity, event, detailKey);
        }
    }

    private static final class SavedMaidState {
        final boolean wasSitting;
        final boolean wasSilent;
        final int seat;

        SavedMaidState(boolean wasSitting, boolean wasSilent, int seat) {
            this.wasSitting = wasSitting;
            this.wasSilent = wasSilent;
            this.seat = seat;
        }
    }

    /**
     * 将 EntityMaid、TextChatBubbleData 与 MaidPlaySoundEvent 硬引用全部隔离于内部类，确保外层加载零验证风险。
     */
    private static final class TlmHandler {
        private final Map<UUID, SavedMaidState> savedStates = new ConcurrentHashMap<UUID, SavedMaidState>();
        private final Map<UUID, Long> lastBubbleTimeMs = new ConcurrentHashMap<UUID, Long>();
        private final Map<UUID, Boolean> mutedMaids = new ConcurrentHashMap<UUID, Boolean>();
        private volatile boolean audioHookRegistered = false;

        void registerAudioHooks() {
            if (audioHookRegistered) {
                return;
            }
            audioHookRegistered = true;
            MaidPlaySoundEvent.CALLBACK.register(cn.sh1rocu.touhoulittlemaid.TouhouLittleMaidFabric.HIGHEST, event -> {
                EntityMaid maid = event.getMaid();
                if (maid != null
                    && Boolean.TRUE.equals(mutedMaids.get(maid.getUUID()))
                    && maid.getVehicle() instanceof MahjongSeatEntity) {
                    event.setCanceled(true);
                }
            });
        }

        boolean isMaid(Entity entity) {
            return entity instanceof EntityMaid;
        }

        boolean canInvite(Entity entity, Player requester) {
            if (!(entity instanceof EntityMaid)) {
                return false;
            }
            EntityMaid maid = (EntityMaid) entity;
            if (!maid.isAlive() || !maid.isTame() || maid.isPassenger()) {
                return false;
            }
            if (requester == null) {
                return true;
            }
            return MaidSportsMovement.ownerId(maid) != null && MaidSportsMovement.ownerId(maid).equals(requester.getUUID());
        }

        String displayName(Entity entity) {
            if (entity == null) {
                return "";
            }
            return ParticipantNames.snapshot(entity);
        }

        boolean isBoundAtTable(Entity entity, BlockPos tablePos) {
            if (!(entity instanceof EntityMaid) || tablePos == null) {
                return false;
            }
            EntityMaid maid = (EntityMaid) entity;
            if (!savedStates.containsKey(maid.getUUID())) {
                return false;
            }
            if (!(maid.getVehicle() instanceof MahjongSeatEntity)) {
                return false;
            }
            return tablePos.equals(((MahjongSeatEntity) maid.getVehicle()).getTablePos());
        }

        void onSeated(Entity entity, BlockPos tablePos, int seat) {
            if (!(entity instanceof EntityMaid)) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            boolean alreadySaved = savedStates.containsKey(maid.getUUID());
            savedStates.putIfAbsent(maid.getUUID(),
                new SavedMaidState(maid.isMaidInSittingPose(), maid.isSilent(), seat));
            maid.getNavigation().stop();
            maid.setInSittingPose(false);
            float yaw = MahjongSeatEntity.seatFacingYaw(seat);
            maid.setYRot(yaw);
            maid.setYHeadRot(yaw);
            maid.yBodyRot = yaw;
            if (!alreadySaved) {
                triggerReaction(maid, MahjongMaidEvent.SIT, "chatbubble.ballsports.mahjong.maid.sit");
            }
        }

        void setVoiceMuted(Entity entity, boolean muted) {
            if (!(entity instanceof EntityMaid)) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            UUID id = maid.getUUID();
            if (muted) {
                savedStates.putIfAbsent(id,
                    new SavedMaidState(maid.isMaidInSittingPose(), maid.isSilent(), 0));
                mutedMaids.put(id, Boolean.TRUE);
                maid.setSilent(true);
            } else {
                mutedMaids.remove(id);
                SavedMaidState prev = savedStates.get(id);
                maid.setSilent(prev != null && prev.wasSilent);
            }
        }

        void onDismounted(Entity entity) {
            if (!(entity instanceof EntityMaid)) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            UUID id = maid.getUUID();
            SavedMaidState prev = savedStates.remove(id);
            mutedMaids.remove(id);
            lastBubbleTimeMs.remove(id);
            maid.getNavigation().stop();
            if (prev != null) {
                maid.setInSittingPose(prev.wasSitting);
                maid.setSilent(prev.wasSilent);
            }
            if (maid.isAlive()) {
                pushBubble(maid, "chatbubble.ballsports.mahjong.maid.leave", false, true);
            }
        }

        void onTableBrokenLeave(Entity entity, BlockPos safePos) {
            if (!(entity instanceof EntityMaid)) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            maid.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            maid.fallDistance = 0.0F;
            onDismounted(maid);
        }

        void triggerReaction(Entity entity, MahjongMaidEvent event, String detailKey) {
            if (!(entity instanceof EntityMaid) || !entity.isAlive() || event == null) {
                return;
            }
            EntityMaid maid = (EntityMaid) entity;
            if (maid.getVehicle() instanceof MahjongSeatEntity) {
                float yaw = MahjongSeatEntity.seatFacingYaw(((MahjongSeatEntity) maid.getVehicle()).getSeatIndex());
                maid.setYRot(yaw);
                maid.setYHeadRot(yaw);
                maid.yBodyRot = yaw;
            }

            if (event == MahjongMaidEvent.DRAW || event == MahjongMaidEvent.DISCARD
                || event == MahjongMaidEvent.CHI || event == MahjongMaidEvent.PENG
                || event == MahjongMaidEvent.GANG || event == MahjongMaidEvent.RIICHI
                || event == MahjongMaidEvent.HU) {
                // 清空上一帧极短未过半的挥手冷却（例如高 AI 倍速下摸牌与出牌仅间隔 2~3 ticks），确保动作包稳定下发全追踪客户端
                if (event != MahjongMaidEvent.DRAW) {
                    maid.swinging = false;
                    maid.swingTime = 0;
                }
                maid.swing(InteractionHand.MAIN_HAND, true);
            }

            if (maid.level() instanceof ServerLevel) {
                ServerLevel sw = (ServerLevel) maid.level();
                if (event == MahjongMaidEvent.HU) {
                    spawnMaidParticles(sw, maid, ParticleTypes.HEART, 10, 0.35);
                    spawnMaidParticles(sw, maid, ParticleTypes.HAPPY_VILLAGER, 8, 0.40);
                } else if (event == MahjongMaidEvent.RIICHI || event == MahjongMaidEvent.TENPAI) {
                    spawnMaidParticles(sw, maid, ParticleTypes.END_ROD, 7, 0.28);
                } else if (event == MahjongMaidEvent.CHI || event == MahjongMaidEvent.PENG || event == MahjongMaidEvent.GANG) {
                    spawnMaidParticles(sw, maid, ParticleTypes.NOTE, 5, 0.30);
                } else if (event == MahjongMaidEvent.DEAL_IN) {
                    spawnMaidParticles(sw, maid, ParticleTypes.ANGRY_VILLAGER, 5, 0.30);
                } else if (event == MahjongMaidEvent.SIT) {
                    spawnMaidParticles(sw, maid, ParticleTypes.HEART, 4, 0.25);
                }
            }

            String bubbleKey = resolveBubbleKey(event, detailKey);
            if (!bubbleKey.isEmpty()) {
                boolean urgent = (event == MahjongMaidEvent.HU
                    || event == MahjongMaidEvent.RIICHI
                    || event == MahjongMaidEvent.DEAL_IN
                    || event == MahjongMaidEvent.TENPAI);
                boolean type2 = (event == MahjongMaidEvent.HU
                    || event == MahjongMaidEvent.RIICHI
                    || event == MahjongMaidEvent.DEAL_IN);
                pushBubble(maid, bubbleKey, type2, urgent);
            }
        }

        private static void spawnMaidParticles(ServerLevel sw, EntityMaid maid, ParticleOptions type, int count, double spread) {
            sw.sendParticles(type, maid.getX(), maid.getEyeY() + 0.22, maid.getZ(), count, spread, 0.20, spread, 0.02);
        }

        private void pushBubble(EntityMaid maid, String translationKey, boolean type2, boolean bypassCooldown) {
            long now = System.currentTimeMillis();
            Long prev = lastBubbleTimeMs.get(maid.getUUID());
            if (!bypassCooldown && prev != null && (now - prev.longValue()) < 1600L) {
                return;
            }
            lastBubbleTimeMs.put(maid.getUUID(), Long.valueOf(now));
            Component msg = Component.translatable(translationKey);
            TextChatBubbleData data = type2 ? TextChatBubbleData.type2(msg) : TextChatBubbleData.type1(msg);
            maid.getChatBubbleManager().addChatBubble(data);
        }

        private static String resolveBubbleKey(MahjongMaidEvent event, String detailKey) {
            if (detailKey != null && !detailKey.isEmpty()) {
                return detailKey;
            }
            switch (event) {
                case SIT:
                    return "chatbubble.ballsports.mahjong.maid.sit";
                case CHI:
                    return "chatbubble.ballsports.mahjong.maid.chi";
                case PENG:
                    return "chatbubble.ballsports.mahjong.maid.peng";
                case GANG:
                    return "chatbubble.ballsports.mahjong.maid.gang";
                case RIICHI:
                    return "chatbubble.ballsports.mahjong.maid.riichi";
                case TENPAI:
                    return "chatbubble.ballsports.mahjong.maid.tenpai";
                case HU:
                    return "chatbubble.ballsports.mahjong.maid.hu";
                case DEAL_IN:
                    return "chatbubble.ballsports.mahjong.maid.deal_in";
                default:
                    return "";
            }
        }
    }
}
