package dev.bruz.ccaerodocking.mixin;

import dan200.computercraft.api.peripheral.IPeripheral;
import dev.bruz.ccaerodocking.DockingItemHandler;
import net.neoforged.neoforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Apply the same one-slot CC view when another inventory targets a docking peripheral. */
@Mixin(targets = "dan200.computercraft.api.peripheral.ForgePeripheralTargets", remap = false)
abstract class CCInventoryTargetMixin {
    @Inject(method = "getItemHandler(Ldan200/computercraft/api/peripheral/IPeripheral;)Lnet/neoforged/neoforge/items/IItemHandler;",
        at = @At("RETURN"), cancellable = true, remap = false)
    private static void ccAero$computerSlot(IPeripheral peripheral, CallbackInfoReturnable<IItemHandler> callback) {
        if (callback.getReturnValue() instanceof DockingItemHandler dock) {
            callback.setReturnValue(dock.forComputer());
        }
    }
}
