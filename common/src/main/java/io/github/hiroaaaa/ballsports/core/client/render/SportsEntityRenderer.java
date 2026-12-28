package io.github.hiroaaaa.ballsports.core.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Entity;

public abstract class SportsEntityRenderer<T extends Entity> extends EntityRenderer<T, SportsEntityRenderer.State> {
    public static final class State extends EntityRenderState {
        private SportsGeometry geometry;
    }

    protected SportsEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override public State createRenderState() {
        return new State();
    }

    @Override public final void extractRenderState(T entity, State state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        state.geometry = new SportsGeometry();
        render(entity, entity.getYRot(), partialTick, new PoseStack(), state.geometry, state.lightCoords);
    }

    protected abstract void render(T entity, float yaw, float partialTick, PoseStack matrices, SportsGeometry geometry, int light);

    @Override public final void submit(State state, PoseStack matrices, SubmitNodeCollector collector, CameraRenderState camera) {
        state.geometry.submit(matrices, collector);
        super.submit(state, matrices, collector, camera);
    }
}
