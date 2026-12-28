package io.github.hiroaaaa.ballsports.core.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * One frame of local-space geometry. Extraction finishes all table reads, including
 * the viewer's private hand, before the render thread consumes this state.
 */
public final class SportsGeometry {
    private final Map<RenderType, Batch> batches = new LinkedHashMap<>();
    private final List<BiConsumer<PoseStack, SubmitNodeCollector>> nodes = new ArrayList<>();

    public VertexConsumer getBuffer(RenderType type) {
        return batches.computeIfAbsent(type, Batch::new);
    }

    /** Reuse only fixed local-space surfaces. Supply the current transform and sampled light on every draw. */
    public void model(PoseStack pose, SportsGeometry model, int light) {
        for (Map.Entry<RenderType, Batch> entry : model.batches.entrySet()) {
            Batch batch = entry.getValue();
            mesh(pose, entry.getKey(), (transform, out) -> batch.render(transform, out, light));
        }
    }

    /** A parametric mesh only needs its transform and scalar inputs in the snapshot. */
    public void mesh(PoseStack pose, RenderType layer, SubmitNodeCollector.CustomGeometryRenderer mesh) {
        Matrix4f local = new Matrix4f(pose.last().pose());
        nodes.add((stack, collector) -> {
            stack.mulPose(local);
            collector.submitCustomGeometry(stack, layer, mesh);
        });
    }

    public void text(String text, float x, float y, int color, Matrix4fc transform, int background, int light) {
        FormattedCharSequence line = Component.literal(text).getVisualOrderText();
        Matrix4f local = new Matrix4f(transform);
        int argb = (color & 0xff000000) == 0 ? 0xff000000 | color : color;
        nodes.add((stack, collector) -> {
            stack.mulPose(local);
            collector.submitText(stack, x, y, line, false, Font.DisplayMode.NORMAL, light, argb, background, 0);
        });
    }

    public void item(PoseStack pose, ItemStack stack, Level level, int light) {
        ItemStackRenderState state = new ItemStackRenderState();
        Minecraft.getInstance().getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.NONE, level, null, 0);
        Matrix4f local = new Matrix4f(pose.last().pose());
        nodes.add((matrices, collector) -> {
            matrices.mulPose(local);
            state.submit(matrices, collector, light, OverlayTexture.NO_OVERLAY, 0);
        });
    }

    public void submit(PoseStack matrices, SubmitNodeCollector collector) {
        for (Map.Entry<RenderType, Batch> entry : batches.entrySet()) {
            if (entry.getValue().size > 0) collector.submitCustomGeometry(matrices, entry.getKey(), entry.getValue());
        }
        for (BiConsumer<PoseStack, SubmitNodeCollector> node : nodes) {
            matrices.pushPose();
            node.accept(matrices, collector);
            matrices.popPose();
        }
    }

    // Keep vertex attributes in primitive arrays. Small card textures only need a handful
    // of quads, whereas a busy mahjong board can span many full pages in the same layer.
    private static final class Batch implements VertexConsumer, SubmitNodeCollector.CustomGeometryRenderer {
        private static final int STRIDE = 11;
        private final List<int[]> pages = new ArrayList<>();
        private final boolean lines;
        private final Vector3f scratch = new Vector3f();
        private int[] page = new int[16 * STRIDE];
        private int size;
        private int cursor = -STRIDE;

        Batch(RenderType type) {
            this.lines = type == RenderTypes.lines();
        }

        @Override public VertexConsumer addVertex(Matrix4fc pose, float x, float y, float z) {
            pose.transformPosition(x, y, z, scratch);
            return addVertex(scratch.x, scratch.y, scratch.z);
        }

        @Override public VertexConsumer setNormal(PoseStack.Pose pose, float x, float y, float z) {
            pose.transformNormal(x, y, z, scratch);
            return setNormal(scratch.x, scratch.y, scratch.z);
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            cursor += STRIDE;
            if (cursor == page.length) {
                pages.add(page);
                page = new int[Math.min(page.length * 4, STRIDE * 1024)];
                cursor = 0;
            }
            size++;
            page[cursor] = Float.floatToRawIntBits(x);
            page[cursor + 1] = Float.floatToRawIntBits(y);
            page[cursor + 2] = Float.floatToRawIntBits(z);
            page[cursor + 3] = -1;
            page[cursor + 6] = OverlayTexture.NO_OVERLAY;
            if (lines) page[cursor + 4] = Float.floatToRawIntBits(2.0F);
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            return setColor(a << 24 | r << 16 | g << 8 | b);
        }

        @Override public VertexConsumer setColor(int argb) {
            page[cursor + 3] = argb;
            return this;
        }

        @Override public VertexConsumer setUv(float u, float v) {
            page[cursor + 4] = Float.floatToRawIntBits(u);
            page[cursor + 5] = Float.floatToRawIntBits(v);
            return this;
        }

        @Override public VertexConsumer setLineWidth(float width) {
            page[cursor + 4] = Float.floatToRawIntBits(width);
            return this;
        }

        @Override public VertexConsumer setUv1(int u, int v) {
            page[cursor + 6] = v << 16 | u;
            return this;
        }

        @Override public VertexConsumer setUv2(int u, int v) {
            page[cursor + 7] = v << 16 | u;
            return this;
        }

        @Override public VertexConsumer setNormal(float x, float y, float z) {
            page[cursor + 8] = Float.floatToRawIntBits(x);
            page[cursor + 9] = Float.floatToRawIntBits(y);
            page[cursor + 10] = Float.floatToRawIntBits(z);
            return this;
        }

        @Override public void render(PoseStack.Pose pose, VertexConsumer out) {
            render(pose, out, -1);
        }

        private void render(PoseStack.Pose pose, VertexConsumer out, int light) {
            // Extraction and submission may overlap. Never write into the snapshot from the draw thread.
            Vector3f vertex = new Vector3f();
            Vector3f normal = new Vector3f();
            for (int[] full : pages) draw(full, full.length, pose, out, light, vertex, normal);
            draw(page, cursor + STRIDE, pose, out, light, vertex, normal);
        }

        private void draw(int[] data, int end, PoseStack.Pose pose, VertexConsumer out, int light,
                          Vector3f vertex, Vector3f normal) {
            for (int i = 0; i < end; i += STRIDE) {
                pose.pose().transformPosition(value(data[i]), value(data[i + 1]), value(data[i + 2]), vertex);
                pose.transformNormal(value(data[i + 8]), value(data[i + 9]), value(data[i + 10]), normal);
                if (lines) {
                    out.addVertex(vertex.x, vertex.y, vertex.z).setColor(data[i + 3])
                            .setNormal(normal.x, normal.y, normal.z).setLineWidth(value(data[i + 4]));
                } else {
                    out.addVertex(vertex.x, vertex.y, vertex.z, data[i + 3], value(data[i + 4]), value(data[i + 5]),
                            data[i + 6], light < 0 ? data[i + 7] : light, normal.x, normal.y, normal.z);
                }
            }
        }

        private static float value(int bits) {
            return Float.intBitsToFloat(bits);
        }
    }
}
