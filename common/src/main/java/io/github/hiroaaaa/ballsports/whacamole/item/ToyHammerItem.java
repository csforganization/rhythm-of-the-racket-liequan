package io.github.hiroaaaa.ballsports.whacamole.item;

import io.github.hiroaaaa.ballsports.whacamole.WhacAMoleMachineBlockEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.ChatFormatting;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * Squeaky rubber toy hammer for Whac-A-Mole.
 * Deals strictly zero damage and never triggers hurt() or entity aggro.
 */
public class ToyHammerItem extends Item {
    private final boolean golden;

    public ToyHammerItem(boolean golden, Properties settings) {
        super(settings);
        this.golden = golden;
    }

    public boolean isGolden() {
        return golden;
    }

    public static boolean isToyHammer(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof ToyHammerItem;
    }

    public static boolean isGoldenHammer(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && stack.getItem() instanceof ToyHammerItem
                && ((ToyHammerItem) stack.getItem()).isGolden();
    }

    @Override
    public boolean canDestroyBlock(ItemStack stack, BlockState state, Level world, BlockPos pos, LivingEntity miner) {
        return false;
    }

    // Sneaking with an item bypasses the block interaction in vanilla.
    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isSecondaryUseActive()) return InteractionResult.PASS;
        net.minecraft.world.level.block.entity.BlockEntity block =
                context.getLevel().getBlockEntity(context.getClickedPos());
        if (!(block instanceof WhacAMoleMachineBlockEntity)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer) ((WhacAMoleMachineBlockEntity) block).cycleMode((ServerPlayer) player);
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player user, LivingEntity entity, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag type) {
        tooltip.accept(Component.translatable(golden ? "item.ballsports.toy_hammer_gold.tip1" : "item.ballsports.toy_hammer_red.tip1")
                .withStyle(golden ? ChatFormatting.GOLD : ChatFormatting.RED));
        tooltip.accept(Component.translatable("item.ballsports.toy_hammer.tip_zero_dmg").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("item.ballsports.toy_hammer.tip_controls").withStyle(ChatFormatting.AQUA));
    }
}
