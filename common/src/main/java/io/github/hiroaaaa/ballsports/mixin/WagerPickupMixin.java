package io.github.hiroaaaa.ballsports.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.hiroaaaa.ballsports.core.util.WagerItems;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemEntity.class)
public abstract class WagerPickupMixin {
    // The owner may still have a full creative inventory when touching a returned stake.
    @WrapOperation(method = "playerTouch", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Inventory;add(Lnet/minecraft/world/item/ItemStack;)Z"))
    private boolean ballsports$keepWagerRemainder(Inventory inventory, ItemStack stack, Operation<Boolean> original) {
        if (inventory.player.hasInfiniteMaterials() && ((ItemEntity) (Object) this).entityTags().contains(WagerItems.DROP_TAG)) {
            return WagerItems.insert(inventory, stack);
        }
        return original.call(inventory, stack);
    }
}
