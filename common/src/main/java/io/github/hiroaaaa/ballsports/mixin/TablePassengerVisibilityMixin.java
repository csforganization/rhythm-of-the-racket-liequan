package io.github.hiroaaaa.ballsports.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelExtractor.class)
public abstract class TablePassengerVisibilityMixin {
    @ModifyReturnValue(method = "isEntityVisible", at = @At("RETURN"))
    private boolean ballsports$keepBoardClear(boolean visible, Entity entity) {
        return visible && !TableTopDownCamera.hidesTablePassenger(entity);
    }
}
