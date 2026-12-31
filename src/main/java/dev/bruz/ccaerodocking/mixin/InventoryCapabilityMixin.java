package dev.bruz.ccaerodocking.mixin;

import dev.bruz.ccaerodocking.DockingItemHandler;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import dev.simulated_team.simulated.neoforge.service.NeoForgeSimInventoryService;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Replace only the docking connector's native item capability. Leave all other capabilities intact. */
@Mixin(targets = "dev.simulated_team.simulated.neoforge.events.SimNeoForgeCommonEvents$ModBusEvents", remap = false)
abstract class InventoryCapabilityMixin {
    @Inject(method = "lambda$registerCapabilities$0", at = @At("HEAD"), cancellable = true, remap = false)
    private static void ccAero$liveDockingHandler(NeoForgeSimInventoryService.InventoryGetterHolder<?> getter,
            BlockEntity entity, Direction side, CallbackInfoReturnable<IItemHandler> callback) {
        if (entity instanceof DockingConnectorBlockEntity connector) {
            callback.setReturnValue(new DockingItemHandler(connector));
        }
    }
}
