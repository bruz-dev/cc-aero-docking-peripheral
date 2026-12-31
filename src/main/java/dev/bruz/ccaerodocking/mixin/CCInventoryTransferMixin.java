package dev.bruz.ccaerodocking.mixin;

import dev.bruz.ccaerodocking.SafeTransfer;
import net.neoforged.neoforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Also protects stock chest.pushItems(dock, ...) / chest.pullItems(dock, ...). */
@Mixin(targets = "dan200.computercraft.shared.platform.ForgeItemContainer", remap = false)
abstract class CCInventoryTransferMixin {
    @Inject(method = "move(Lnet/neoforged/neoforge/items/IItemHandler;ILnet/neoforged/neoforge/items/IItemHandler;I)I",
        at = @At("HEAD"), cancellable = true, remap = false)
    private static void ccAero$debitBeforeCredit(IItemHandler from, int fromSlot, IItemHandler to,
                                                int maxAmount, CallbackInfoReturnable<Integer> callback) {
        if (SafeTransfer.involvesDock(from, to)) {
            callback.setReturnValue(SafeTransfer.move(from, fromSlot, to, maxAmount));
        }
    }
}
