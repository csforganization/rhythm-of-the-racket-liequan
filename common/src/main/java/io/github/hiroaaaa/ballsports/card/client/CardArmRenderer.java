package io.github.hiroaaaa.ballsports.card.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.hiroaaaa.ballsports.card.CardArmLayout;
import io.github.hiroaaaa.ballsports.core.client.render.SportsGeometry;
import io.github.hiroaaaa.ballsports.core.platform.BallSportsServices;
import io.github.hiroaaaa.ballsports.mixin.ModelPartAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Separate depth targets allow cards to sit between the two arms. */
public final class CardArmRenderer<T extends CardArmRenderer.State> extends PictureInPictureRenderer<T> {
    public abstract static class State implements PictureInPictureRenderState {
        private final ScreenRectangle area;
        final SportsGeometry geometry;

        State(ScreenRectangle area, SportsGeometry geometry) {
            this.area = area;
            this.geometry = geometry;
        }

        @Override public int x0() { return area.left(); }
        @Override public int y0() { return area.top(); }
        @Override public int x1() { return area.right(); }
        @Override public int y1() { return area.bottom(); }
        @Override public float scale() { return 1; }
        @Override public ScreenRectangle bounds() { return area; }
        @Override public ScreenRectangle scissorArea() { return area; }
    }

    public static final class Left extends State {
        Left(ScreenRectangle area, SportsGeometry geometry) { super(area, geometry); }
    }

    public static final class Right extends State {
        Right(ScreenRectangle area, SportsGeometry geometry) { super(area, geometry); }
    }

    private final Class<T> type;

    public CardArmRenderer(Class<T> type) { this.type = type; }

    @Override public Class<T> getRenderStateClass() { return type; }
    @Override protected String getTextureLabel() { return "ballsports:card_arm_" + (type == Left.class ? "left" : "right"); }
    @Override protected float getTranslateY(int height, int scale) { return height * 0.5F; }

    @Override protected void renderToTexture(T state, PoseStack matrices, SubmitNodeCollector collector) {
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
        state.geometry.submit(matrices, collector);
    }

    public static final class Arms {
        private final boolean showcase = BallSportsServices.PLATFORM.isModLoaded("openysm_showcase_client");
        private ArmBounds leftBounds, rightBounds;
        private ModelPart model;
        private boolean slim;

        public void extract(GuiGraphicsExtractor graphics, boolean left, CardArmLayout.Pose pose,
                            int width, int height, float partial) {
            Minecraft client = Minecraft.getInstance();
            LocalPlayer player = client.player;
            if (player == null) return;
            int top = height / 3;
            ScreenRectangle area = new ScreenRectangle(0, top, width, height - top);
            int light = client.getEntityRenderDispatcher().getPackedLightCoords(player, partial);
            float focal = (float) (height * 0.5 / Math.tan(Math.toRadians(CardArmLayout.HAND_FOV * 0.5)));
            PoseStack camera = new PoseStack();
            camera.translate(pose.tx, pose.ty, pose.tz);
            camera.mulPose(Axis.ZP.rotationDegrees(pose.rzDeg));
            camera.mulPose(Axis.XP.rotationDegrees(pose.rxDeg));
            camera.mulPose(Axis.YP.rotationDegrees(pose.ryDeg));
            SportsGeometry geometry = showcase ? customArm(client, player, left, camera, pose, light, focal, top) : null;
            if (geometry == null) {
                geometry = new SportsGeometry();
                camera.translate(left ? -pose.armCenterX : pose.armCenterX, -pose.armLength, 0);
                skinArm(client, player, left, camera, geometry, light, focal, top);
            }
            graphics.guiRenderState.addPicturesInPictureState(left ? new Left(area, geometry) : new Right(area, geometry));
        }

        // Use the normal arm hook so Showcase decides whether this side has an active model.
        // The card table supplies the pose and never requests a held item or a background.
        private SportsGeometry customArm(Minecraft client, LocalPlayer player, boolean left, PoseStack camera,
                                         CardArmLayout.Pose pose, int light, float focal, int top) {
            AvatarRenderer<?> renderer = client.getEntityRenderDispatcher().getPlayerRenderer(player);
            ArmMeshes meshes = new ArmMeshes(camera.last(), left ? leftBounds : rightBounds, focal, top);
            PoseStack local = new PoseStack();
            if (left) renderer.renderLeftHand(local, meshes, light, player.getSkin().body().texturePath(),
                    player.isModelPartShown(PlayerModelPart.LEFT_SLEEVE));
            else renderer.renderRightHand(local, meshes, light, player.getSkin().body().texturePath(),
                    player.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE));
            ArmBounds bounds = meshes.bounds;
            if (left) leftBounds = bounds;
            else rightBounds = bounds;
            if (bounds == null || !bounds.usable()) return null;
            bounds.align(camera, left ? pose.armCenterX : -pose.armCenterX, pose.armLength);
            return meshes.geometry;
        }

        private void skinArm(Minecraft client, LocalPlayer player, boolean left, PoseStack camera,
                             SportsGeometry geometry, int light, float focal, int top) {
            boolean narrow = player.getSkin().model() == PlayerModelType.SLIM;
            if (model == null || narrow != slim) {
                slim = narrow;
                model = client.getEntityModels().bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER);
            }
            VertexConsumer out = geometry.getBuffer(RenderTypes.entityCutout(player.getSkin().body().texturePath()));
            String side = left ? "left" : "right";
            ModelPart arm = model.getChild(side + "_arm");
            arm.zRot = left ? -0.1F : 0.1F;
            arm.translateAndRotate(camera);
            project(arm, camera.last(), out, light, focal, top);
            if (player.isModelPartShown(left ? PlayerModelPart.LEFT_SLEEVE : PlayerModelPart.RIGHT_SLEEVE)) {
                project(arm.getChild(side + "_sleeve"), camera.last(), out, light, focal, top);
            }
        }

        // Project each skin vertex at the same FOV as the first-person hand pass.
        private static void project(ModelPart part, PoseStack.Pose camera, VertexConsumer out, int light, float focal, int top) {
            Vector3f point = new Vector3f();
            Vector3f normal = new Vector3f();
            for (ModelPart.Cube cube : ((ModelPartAccessor) (Object) part).ballsports$getCuboids()) {
                for (ModelPart.Polygon face : cube.polygons) {
                    camera.transformNormal(face.normal(), normal);
                    for (ModelPart.Vertex vertex : face.vertices()) {
                        camera.pose().transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), point);
                        float scale = focal / Math.max(0.05F, -point.z);
                        out.addVertex(point.x * scale, -point.y * scale - top * 0.5F, -point.z * 64.0F)
                                .setColor(-1).setUv(vertex.u(), vertex.v()).setOverlay(OverlayTexture.NO_OVERLAY)
                                .setLight(light).setNormal(normal.x, -normal.y, -normal.z);
                    }
                }
            }
        }
    }

    private static final class ArmMeshes extends SubmitNodeStorage {
        private final SportsGeometry geometry = new SportsGeometry();
        private final PoseStack.Pose wrist;
        private final ArmBounds previous;
        private final float focal;
        private final int top;
        private ArmBounds bounds;

        ArmMeshes(PoseStack.Pose wrist, ArmBounds previous, float focal, int top) {
            this.wrist = wrist;
            this.previous = previous;
            this.focal = focal;
            this.top = top;
        }

        @Override public void submitCustomGeometry(PoseStack matrices, RenderType type, CustomGeometryRenderer mesh) {
            if (bounds == null) {
                bounds = previous != null && previous.material == type && previous.usable() ? previous : new ArmBounds(type);
            }
            if (bounds != previous) mesh.render(matrices.last(), bounds);
            PoseStack.Pose wrist = this.wrist;
            Matrix4f local = new Matrix4f(matrices.last().pose());
            float focal = this.focal;
            int top = this.top;
            geometry.mesh(new PoseStack(), type, (gui, out) -> {
                PoseStack.Pose camera = wrist.copy();
                camera.mulPose(local);
                mesh.render(camera, new ProjectedArm(gui, out, focal, top));
            });
        }

        @Override public void submitModelPart(ModelPart arm, PoseStack poses, RenderType type, int light,
                                              int overlay, TextureAtlasSprite sprite) {
            // The skin fallback uses a private model and handles the sleeve itself.
        }
    }

    // Measure each side in model space on material changes. Keep authored proportions
    // for ordinary sleeves, including long ones that extend behind the camera.
    static final class ArmBounds implements VertexConsumer {
        private final RenderType material;
        final Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        final Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);
        private final Vector3f tip = new Vector3f();

        ArmBounds(RenderType material) { this.material = material; }

        boolean usable() {
            return min.isFinite() && max.isFinite() && max.y > min.y && (max.x > min.x || max.z > min.z);
        }

        void align(PoseStack camera, float x, float y) {
            float margin = 0.25F;
            if (min.x <= x + margin && max.x >= x - margin && min.y <= y + margin && max.y >= y - margin
                    && min.z <= margin && max.z >= -margin) {
                camera.translate(-x, -y, 0);
                return;
            }
            // For offset, angled sleeves the bounding box centre can sit outside the
            // hand. Anchor the last point along the arm to the edge of the cards.
            float span = Math.max(max.x - min.x, max.z - min.z);
            float scale = Math.min(1, Math.min(0.9F / (max.y - min.y), 0.48F / span));
            camera.translate(0, 0.05F, 0);
            camera.scale(scale, scale, scale);
            camera.translate(-tip.x, -tip.y, -tip.z);
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            if (y > max.y) tip.set(x, y, z);
            min.set(Math.min(min.x, x), Math.min(min.y, y), Math.min(min.z, z));
            max.set(Math.max(max.x, x), Math.max(max.y, y), Math.max(max.z, z));
            return this;
        }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setColor(int argb) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setLineWidth(float width) { return this; }
    }

    // Project into the arm's own depth target as vertices are drawn. Large model sleeves
    // stay in the model renderer's mesh instead of being copied into a second vertex array.
    static final class ProjectedArm implements VertexConsumer {
        private final PoseStack.Pose gui;
        private final VertexConsumer out;
        private final Vector3f scratch = new Vector3f();
        private final float focal;
        private final float depth;
        private final int top;

        ProjectedArm(PoseStack.Pose gui, VertexConsumer out, float focal, int top) {
            this.gui = gui;
            this.out = out;
            this.focal = focal;
            // Put the hand's near plane on the PiP depth clip plane, independent of GUI scale.
            this.depth = 1000.0F * 0.05F / gui.pose().m22();
            this.top = top;
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            float inverse = 1.0F / Math.max(0.025F, -z);
            float scale = focal * inverse;
            gui.pose().transformPosition(x * scale, -y * scale - top * 0.5F, depth * inverse, scratch);
            out.addVertex(scratch.x, scratch.y, scratch.z);
            return this;
        }
        // GUI Y points down. The picture-in-picture transform reverses the depth axis.
        @Override public VertexConsumer setNormal(float x, float y, float z) {
            gui.transformNormal(x, -y, -z, scratch);
            out.setNormal(scratch.x, scratch.y, scratch.z);
            return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) { out.setColor(r, g, b, a); return this; }
        @Override public VertexConsumer setColor(int argb) { out.setColor(argb); return this; }
        @Override public VertexConsumer setUv(float u, float v) { out.setUv(u, v); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { out.setUv1(u, v); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { out.setUv2(u, v); return this; }
        @Override public VertexConsumer setLineWidth(float width) { out.setLineWidth(width); return this; }
    }
}
