package io.github.hiroaaaa.ballsports.compat.maid.mixin;

import net.minecraft.client.resources.sounds.EntityBoundSoundInstance;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityBoundSoundInstance.class)
public interface MaidVoiceEntityAccessor {
	@Accessor("entity")
	Entity ballsports$voiceEntity();
}
