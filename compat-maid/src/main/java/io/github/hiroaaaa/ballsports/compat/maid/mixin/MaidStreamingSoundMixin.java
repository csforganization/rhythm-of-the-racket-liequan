package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import com.github.tartaricacid.touhoulittlemaid.client.sound.data.MaidAISoundInstance;
import com.github.tartaricacid.touhoulittlemaid.client.sound.data.MaidSoundInstance;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.hiroaaaa.ballsports.compat.maid.client.MaidVoiceClient;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.io.IOException;
import java.util.function.Consumer;

/** Liequan fires PlaySoundSourceEvent for static samples only. A stream can finish decoding after stop(). */
@Mixin(SoundEngine.class)
public abstract class MaidStreamingSoundMixin {
    @ModifyArg(method = "play", at = @At(value = "INVOKE",
            target = "Ljava/util/concurrent/CompletableFuture;thenAccept(Ljava/util/function/Consumer;)Ljava/util/concurrent/CompletableFuture;",
            ordinal = 1), index = 0)
    private Consumer<AudioStream> ballsports$guardStream(Consumer<AudioStream> start,
            @Local(argsOnly = true) SoundInstance sound, @Local ChannelAccess.ChannelHandle handle) {
        if (!(sound instanceof MaidSoundInstance) && !(sound instanceof MaidAISoundInstance)) return start;
        return stream -> {
            if (stream == null) return;
            if (handle.isStopped()) {
                try {
                    stream.close();
                } catch (IOException ignored) {
                    // The audio device has already released this channel.
                }
                return;
            }
            // Keep stream ownership with the sound engine. Its queue processes these commands in order.
            if (MaidVoiceClient.retired(sound)) handle.execute(channel -> channel.setVolume(0));
            start.accept(stream);
            handle.execute(channel -> {
                if (MaidVoiceClient.retired(sound)) channel.stop();
            });
        };
    }
}
