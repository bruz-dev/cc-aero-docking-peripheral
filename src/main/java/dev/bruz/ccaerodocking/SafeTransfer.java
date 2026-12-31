package dev.bruz.ccaerodocking;

import dev.bruz.ccaerodocking.mixin.MappedSlotAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import dev.ryanhcode.sable.Sable;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

/**
 * The CC default Forge transfer inserts a simulated extraction before performing the actual
 * extraction. For docking operations, debit the source first and only offer actual items.
 * The main server thread serializes all ComputerCraft and normal automation operations.
 */
public final class SafeTransfer {
    public static final int NO_ITEMS = -1;
    public static final int NO_SPACE = -2;
    private static final Logger LOG = LogUtils.getLogger();

    private SafeTransfer() {}

    public static boolean involvesDock(IItemHandler from, IItemHandler to) {
        return root(from) instanceof DockingItemHandler || root(to) instanceof DockingItemHandler;
    }

    private static IItemHandler root(IItemHandler handler) {
        while (handler instanceof MappedSlotAccessor mapped) handler = mapped.ccAero$underlying();
        return handler;
    }

    private record Slot(IItemHandler handler, int index) {
        static Slot of(IItemHandler handler, int index) {
            while (handler instanceof MappedSlotAccessor mapped) {
                index = mapped.ccAero$mapSlot(index);
                handler = mapped.ccAero$underlying();
            }
            return new Slot(handler, index);
        }

        boolean aliases(Slot other) {
            if (handler == other.handler && index == other.index) return true;
            return handler instanceof DockingItemHandler a
                && other.handler instanceof DockingItemHandler b && a.aliases(index, b, other.index);
        }
    }

    private static final TransferKernel<ItemStack> KERNEL = new TransferKernel<>(new TransferKernel.StackOps<>() {
        @Override public int count(ItemStack stack) { return stack.getCount(); }
        @Override public int maxCount(ItemStack stack) { return stack.getMaxStackSize(); }
        @Override public boolean matches(ItemStack a, ItemStack b) { return ItemStack.isSameItemSameComponents(a, b); }
        @Override public ItemStack withCount(ItemStack stack, int count) { return stack.copyWithCount(count); }
    });

    public static int move(IItemHandler from, int fromSlot, IItemHandler to, int maxAmount) {
        Slot source = Slot.of(from, fromSlot);
        DockingItemHandler dock = source.handler instanceof DockingItemHandler a ? a
            : root(to) instanceof DockingItemHandler b ? b : null;
        if (dock == null || !DockingItemHandler.live(dock.owner())) return NO_SPACE;

        ServerLevel level = (ServerLevel) dock.owner().getLevel();
        Vec3 recoveryPosition = Sable.HELPER.projectOutOfSubLevel(level, Vec3.atCenterOf(dock.owner().getBlockPos()));
        return KERNEL.move(new TransferKernel.Port<>() {
            @Override public ItemStack extract(int amount, boolean simulate) {
                // Never retain another handler's mutable stack reference.
                return from.extractItem(fromSlot, amount, simulate).copy();
            }
            @Override public int destinations() { return to.getSlots(); }
            @Override public boolean aliasesSource(int slot) { return source.aliases(Slot.of(to, slot)); }
            @Override public ItemStack insert(int slot, ItemStack stack, boolean simulate) {
                return to.insertItem(slot, stack.copy(), simulate).copy();
            }
            @Override public void recover(ItemStack stack) { SafeTransfer.recover(source, stack, level, recoveryPosition); }
        }, maxAmount);
    }

    private static void recover(Slot source, ItemStack stack, ServerLevel level, Vec3 position) {
        if (stack.isEmpty()) return;
        ItemStack remainder = source.handler instanceof DockingItemHandler dock
            ? dock.restore(source.index, stack.copy())
            : source.handler.insertItem(source.index, stack.copy(), false);
        KERNEL.accepted(stack, remainder);
        if (remainder.isEmpty()) return;

        // Some sided inventories cannot reinsert. Drop the extracted remainder exactly once at
        // the live connector; do not recreate the original full stack or retain an extra copy.
        var entity = new ItemEntity(level, position.x, position.y + 0.5, position.z, remainder.copy());
        entity.setDefaultPickUpDelay();
        if (level.addFreshEntity(entity)) {
            LOG.warn("Dock transfer recovery dropped {} item(s) at {}", remainder.getCount(), position);
        } else {
            LOG.error("Dock transfer recovery could not spawn {} item(s) at {}", remainder.getCount(), position);
        }
    }
}
