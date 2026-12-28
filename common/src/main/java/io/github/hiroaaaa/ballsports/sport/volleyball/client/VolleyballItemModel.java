package io.github.hiroaaaa.ballsports.sport.volleyball.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.hiroaaaa.ballsports.core.client.render.SportsGeometry;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.function.Consumer;

/** Keep the GUI sprite, but display a ball in hands, on the ground and in frames. */
public final class VolleyballItemModel implements SpecialModelRenderer<Void> {
    private static final float RADIUS = 0.32F;
    private static final Vector3fc[] EXTENTS = {new Vector3f(0.5F - RADIUS), new Vector3f(0.5F + RADIUS)};

    public static ItemModel bake(ItemModel icon, ModelRenderProperties properties, Matrix4fc transform) {
        VolleyballItemModel ball = new VolleyballItemModel();
        return (state, stack, resolver, display, level, owner, seed) -> {
            if (display == ItemDisplayContext.GUI) {
                icon.update(state, stack, resolver, display, level, owner, seed);
                return;
            }
            state.appendModelIdentityElement(ball);
            ItemStackRenderState.LayerRenderState layer = state.newLayer();
            layer.setExtents(() -> EXTENTS);
            layer.setLocalTransform(transform);
            properties.applyToLayer(layer, display);
            layer.setupSpecialModel(ball, null);
        };
    }

    @Override public void submit(Void unused, PoseStack pose, SubmitNodeCollector collector, int light,
                                 int overlay, boolean foil, int outlineColor) {
        pose.pushPose();
        pose.translate(0.5F, 0.5F, 0.5F);
        SportsGeometry geometry = new SportsGeometry();
        VolleyballRenderer.sphere(new PoseStack(), geometry, light, RADIUS);
        geometry.submit(pose, collector);
        pose.popPose();
    }

    @Override public void getExtents(Consumer<Vector3fc> consumer) {
        for (Vector3fc point : EXTENTS) consumer.accept(point);
    }

    @Override public Void extractArgument(ItemStack stack) {
        return null;
    }
}
