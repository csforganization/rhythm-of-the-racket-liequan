package io.github.hiroaaaa.ballsports.mixin;

import io.github.hiroaaaa.ballsports.core.match.MatchBallHelper;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep temporary match balls where the referee can count and reclaim them. */
@Mixin(AbstractContainerMenu.class)
public abstract class MatchBallMenuMixin {
    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void ballsports$keepMatchBall(int slotIndex, int button, ContainerInput input,
                                         Player player, CallbackInfo ci) {
        AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        ItemStack cursor = menu.getCarried();
        if (input == ContainerInput.QUICK_CRAFT && MatchBallHelper.isMatchBall(cursor)) {
            ci.cancel();
            return;
        }
        if (slotIndex < 0 || slotIndex >= menu.slots.size()) return;
        Slot slot = menu.getSlot(slotIndex);
        boolean external = slot.container != player.getInventory();
        ItemStack clicked = slot.getItem();
        if (input == ContainerInput.SWAP && external && (button == 40 || button >= 0 && button < 9)
                && MatchBallHelper.isMatchBall(player.getInventory().getItem(button))) {
            ci.cancel();
        } else if (input == ContainerInput.QUICK_MOVE && !external && menu != player.inventoryMenu
                && MatchBallHelper.isMatchBall(clicked)) {
            ci.cancel();
        } else if (input == ContainerInput.CLONE && MatchBallHelper.isMatchBall(clicked)) {
            ci.cancel();
        } else if (input == ContainerInput.PICKUP) {
            // A bundle can take the ball from either side of a click, even inside the hotbar.
            if (((external || clicked.has(DataComponents.BUNDLE_CONTENTS)) && MatchBallHelper.isMatchBall(cursor))
                    || (cursor.has(DataComponents.BUNDLE_CONTENTS) && MatchBallHelper.isMatchBall(clicked))) {
                ci.cancel();
            }
        }
    }
}
