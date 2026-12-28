package io.github.hiroaaaa.ballsports.compat.maid;

import com.github.tartaricacid.touhoulittlemaid.api.ILittleMaid;
import com.github.tartaricacid.touhoulittlemaid.entity.task.TaskManager;
import io.github.hiroaaaa.ballsports.BallSportsMod;
import io.github.hiroaaaa.ballsports.compat.maid.billiards.MaidBilliardsCompat;
import io.github.hiroaaaa.ballsports.compat.maid.mahjong.MaidMahjongCompat;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.codec.ByteBufCodecs;

/** Discovered by the Liequan little_maid_extension entrypoint, independently of mod init order. */
public final class MaidPingPongExtension implements ILittleMaid {
    public static final AttachmentType<MaidPingPongData> PINGPONG_DATA = AttachmentRegistry.create(
            BallSportsMod.id("pingpong_difficulty"), builder -> builder
                    .persistent(MaidPingPongData.CODEC)
                    .syncWith(ByteBufCodecs.fromCodec(MaidPingPongData.CODEC), AttachmentSyncPredicate.all())
                    .copyOnDeath());

    @Override
    public void addMaidTask(TaskManager manager) {
        manager.add(new MaidBallSportsTask());
    }

    public static void initialize() {
        MaidPingPongCompat.registerCommon(new LiequanMaidBridge());
        MaidMahjongCompat.initDeferred();
        MaidBilliardsCompat.initDeferred();
        MaidGuiGuardCompat.initDeferred();
    }
}
