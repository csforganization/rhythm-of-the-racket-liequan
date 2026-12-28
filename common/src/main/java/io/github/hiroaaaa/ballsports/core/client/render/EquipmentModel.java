package io.github.hiroaaaa.ballsports.core.client.render;

import io.github.hiroaaaa.ballsports.core.platform.ClientPlatformHelper.ItemColor;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.CuboidItemModelWrapper;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A baked equipment variant. Dynamic dye slots precede the fixed blade palette. */
public final class EquipmentModel implements ItemModel {
    private final ModelRenderProperties properties;
    private final Matrix4fc transform;
    private final List<BakedQuad> quads;
    private final Vector3fc[] extents;
    private final ItemColor colors;
    private final int dynamic;
    private final int[] palette;

    private EquipmentModel(Builder builder) {
        properties = builder.properties;
        transform = new Matrix4f(builder.transform);
        quads = java.util.Collections.unmodifiableList(new ArrayList<>(builder.quads));
        extents = CuboidItemModelWrapper.computeExtents(quads);
        colors = builder.colors;
        dynamic = builder.dynamic;
        palette = new int[builder.fixed.size()];
        builder.fixed.forEach((rgb, index) -> palette[index - dynamic] = rgb);
    }

    @Override
    public void update(ItemStackRenderState output, ItemStack item, ItemModelResolver resolver,
                       ItemDisplayContext display, ClientLevel level, ItemOwner owner, int seed) {
        output.appendModelIdentityElement(this);
        ItemStackRenderState.LayerRenderState layer = output.newLayer();
        if (item.hasFoil()) {
            layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
            output.setAnimated();
            output.appendModelIdentityElement(ItemStackRenderState.FoilType.STANDARD);
        }
        if (properties.particleMaterial().sprite().isAnimated()) output.setAnimated();
        for (int i = 0; i < dynamic; i++) {
            int tint = colors.color(item, i);
            layer.tintLayers().add(tint);
            output.appendModelIdentityElement(tint);
        }
        for (int tint : palette) layer.tintLayers().add(tint);
        layer.setExtents(() -> extents);
        layer.setLocalTransform(transform);
        properties.applyToLayer(layer, display);
        layer.prepareQuadList().addAll(quads);
    }

    public static final class Builder {
        private final ModelRenderProperties properties;
        private final Matrix4fc transform;
        private final ItemColor colors;
        private final int dynamic;
        private final Map<Integer, Integer> fixed = new HashMap<>();
        private final Map<Integer, BakedQuad.MaterialInfo> materials = new HashMap<>();
        private final List<BakedQuad> quads = new ArrayList<>();

        public Builder(ModelRenderProperties properties, Matrix4fc transform, ItemColor colors, int dynamic) {
            this.properties = properties;
            this.transform = transform;
            this.colors = colors;
            this.dynamic = dynamic;
        }

        public TextureAtlasSprite sprite() {
            return properties.particleMaterial().sprite();
        }

        public BakedQuad.MaterialInfo material(int tint, int rgb) {
            int index = tint;
            if (tint < 0 && (rgb & 0xffffff) != 0xffffff) {
                index = fixed.computeIfAbsent(0xff000000 | rgb, ignored -> dynamic + fixed.size());
            }
            return materials.computeIfAbsent(index, key -> BakedQuad.MaterialInfo.of(
                    properties.particleMaterial(), sprite().transparency(), key, true, 0));
        }

        public void add(BakedQuad quad) {
            quads.add(quad);
        }

        public void rectangle(Direction direction, int tint, int rgb, float u0, float v0, float u1, float v1,
                              float x0, float y0, float z0, float x1, float y1, float z1,
                              float x2, float y2, float z2, float x3, float y3, float z3) {
            add(new BakedQuad(new Vector3f(x0, y0, z0), new Vector3f(x1, y1, z1),
                    new Vector3f(x2, y2, z2), new Vector3f(x3, y3, z3),
                    UVPair.pack(u0, v0), UVPair.pack(u1, v0), UVPair.pack(u1, v1), UVPair.pack(u0, v1),
                    direction, material(tint, rgb)));
        }

        public ItemModel build() {
            return new EquipmentModel(this);
        }
    }
}
