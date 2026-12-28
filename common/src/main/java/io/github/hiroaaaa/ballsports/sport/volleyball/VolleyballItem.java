package io.github.hiroaaaa.ballsports.sport.volleyball;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;

import net.minecraft.world.entity.player.Player;


import net.minecraft.world.level.Level;

public final class VolleyballItem extends Item {
    public VolleyballItem(Properties properties) { super(properties.stacksTo(1)); }

    @Override
    public InteractionResult use(Level world, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!world.isClientSide() && !VolleyballEntity.toss(player,stack))
            return InteractionResult.FAIL;
        return InteractionResult.SUCCESS;
    }

    @Override
    public void inventoryTick(ItemStack stack, net.minecraft.server.level.ServerLevel world, Entity entity, net.minecraft.world.entity.EquipmentSlot slot) {
        if (!world.isClientSide()) MatchBallHelper.tickValidateHeldStack(stack,world,entity);
    }
}
