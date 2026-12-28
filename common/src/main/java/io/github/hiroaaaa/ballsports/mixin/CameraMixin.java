package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.core.client.TableTopDownCamera;
import io.github.hiroaaaa.ballsports.sport.volleyball.client.VolleyClient;
import io.github.hiroaaaa.ballsports.sport.billiards.client.BilliardsAimController;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Smoothly lowers the first-person camera to cue-ball height during billiards bridge stance
 * and returns smoothly to standing eye level upon exit.
 */
@Mixin(Camera.class)
public abstract class CameraMixin {

	@Shadow
	private Level level;

	@Shadow
	private Entity entity;

	@Shadow
	private boolean detached;

	@Shadow
	public abstract Vec3 position();

	@Shadow
	public abstract float yRot();

	@Shadow
	public abstract float xRot();

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	protected abstract void setRotation(float yaw, float pitch);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void ballsports$onCameraUpdate(float tickDelta, CallbackInfo ci) {
		if (!detached && entity == net.minecraft.client.Minecraft.getInstance().player) {
			float dip = VolleyClient.dip(tickDelta);
			if (dip > 0) {
				Vec3 eye = position();
				setPosition(eye.x,eye.y-.26*dip,eye.z);
				setRotation(yRot()+VolleyClient.cameraYaw()*dip,xRot()+3*dip);
				return;
			}
		}
		BilliardsAimController.CameraTarget target = BilliardsAimController.computeCameraOverride(
				this.level, this.entity, this.detached, position(), yRot(), xRot());
		if (target != null) {
			setRotation(target.yaw, target.pitch);
			setPosition(target.pos.x, target.pos.y, target.pos.z);
			return;
		}
		TableTopDownCamera.CameraOverride tabletop = TableTopDownCamera.computeCameraOverride(
				this.level, this.entity, this.detached, position(), yRot(), xRot());
		if (tabletop != null) {
			if (TableTopDownCamera.airExternal()) this.detached=true;
			setRotation(tabletop.yaw, tabletop.pitch);
			setPosition(tabletop.x, tabletop.y, tabletop.z);
		}
	}

	@Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
	private void ballsports$applyTableZoomFov(float partialTicks,
			org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Float> cir) {
		float fov = cir.getReturnValueF();
		float zoom = (float) TableTopDownCamera.applyZoomToFov(fov);
		if (zoom != fov) cir.setReturnValue(zoom);
	}
}
