package io.github.hiroaaaa.ballsports.xiangqi.client;

import io.github.hiroaaaa.ballsports.xiangqi.world.XiangqiSeatEntity;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;

/**
 * Empty renderer for invisible Xiangqi seat entities.
 */
public class XiangqiSeatRenderer extends EntityRenderer<XiangqiSeatEntity, EntityRenderState> {

    public XiangqiSeatRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRender(XiangqiSeatEntity entity, Frustum frustum, double x, double y, double z) {
        return false;
    }

    @Override
    public EntityRenderState createRenderState() {
        return new EntityRenderState();
    }
}
