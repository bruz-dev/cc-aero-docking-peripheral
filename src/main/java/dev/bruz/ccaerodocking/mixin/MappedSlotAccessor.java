package dev.bruz.ccaerodocking.mixin;

import net.neoforged.neoforge.items.IItemHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/** CC 1.122–1.123's private single-slot/rotated view. Needed to recognize aliases through toSlot. */
@Mixin(targets = "dan200.computercraft.shared.platform.ForgeItemContainer$MappedSlotWrapper", remap = false)
public interface MappedSlotAccessor {
    @Accessor("handler") IItemHandler ccAero$underlying();
    @Invoker("mapSlot") int ccAero$mapSlot(int slot);
}
