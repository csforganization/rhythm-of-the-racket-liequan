package io.github.hiroaaaa.ballsports.mixin;

import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(KeyMapping.class)
public interface KeyMappingAccessor {
	@Accessor("clickCount")
	int ballsports$clickCount();

	@Accessor("clickCount")
	void ballsports$clickCount(int clicks);
}
