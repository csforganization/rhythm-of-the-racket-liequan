package io.github.hiroaaaa.ballsports.core.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public abstract class SportsBlockRenderer<T extends BlockEntity> implements BlockEntityRenderer<T, SportsBlockRenderer.State> {
    public static final class State extends BlockEntityRenderState {
        private SportsGeometry geometry;
    }

    // Multi-block tables can cross the boundary of their anchor's visible section.
    public abstract static class Table<T extends BlockEntity> extends SportsBlockRenderer<T> {
        @Override public final boolean shouldRenderOffScreen() {
            return true;
        }

        @Override public final boolean shouldRender(T table, Vec3 camera) {
            if (!super.shouldRender(table, camera)) return false;
            Frustum frustum = Minecraft.getInstance().gameRenderer.mainCamera().getCullFrustum();
            return frustum == null || frustum.isVisible(getRenderBoundingBox(table));
        }

        protected AABB getRenderBoundingBox(T table) {
            return new AABB(table.getBlockPos()).inflate(2.1D, 1.6D, 2.1D);
        }
    }

    @Override public State createRenderState() {
        return new State();
    }

    @Override
    public final void extractRenderState(T block, State state, float partialTick, Vec3 camera,
                                         ModelFeatureRenderer.CrumblingOverlay damage) {
        BlockEntityRenderer.super.extractRenderState(block, state, partialTick, camera, damage);
        state.geometry = new SportsGeometry();
        render(block, partialTick, new PoseStack(), state.geometry, state.lightCoords, OverlayTexture.NO_OVERLAY);
    }

    protected abstract void render(T block, float partialTick, PoseStack matrices, SportsGeometry geometry, int light, int overlay);

    @Override public final void submit(State state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
        state.geometry.submit(matrices, collector);
    }
}
