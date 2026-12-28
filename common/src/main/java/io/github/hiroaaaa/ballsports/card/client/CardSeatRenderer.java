package io.github.hiroaaaa.ballsports.card.client;

import io.github.hiroaaaa.ballsports.card.CardSeatEntity;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;

/**
 * 纸牌隐形座位实体的空渲染器（避免客户端缺少 EntityRenderer 报错）。
 */
public class CardSeatRenderer extends EntityRenderer<CardSeatEntity, EntityRenderState> {

    public CardSeatRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        this.shadowRadius = 0.0F;
        this.shadowStrength = 0.0F;
    }

    @Override
    public boolean shouldRender(CardSeatEntity entity, Frustum frustum, double x, double y, double z) {
        return false;
    }

    @Override
    public EntityRenderState createRenderState() {
        return new EntityRenderState();
    }
}
