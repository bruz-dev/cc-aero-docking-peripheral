package dev.bruz.ccaerodocking;

import dev.ryanhcode.sable.Sable;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * A stateless, directional view of the native per-connector buffer.
 * A capability may outlive a docking session. Never keep a reference to the peer or its inventory.
 */
public final class DockingItemHandler implements IItemHandler {
    public static final int SEND = 0;
    public static final int RECEIVE = 1;
    private static final int CAPACITY = 64;
    private final DockingConnectorBlockEntity connector;
    private final boolean computerView;

    public DockingItemHandler(DockingConnectorBlockEntity connector) {
        this(connector, false);
    }

    private DockingItemHandler(DockingConnectorBlockEntity connector, boolean computerView) {
        this.connector = Objects.requireNonNull(connector);
        this.computerView = computerView;
    }

    /** The CC slot represents the local receive buffer when read, and the peer when inserted. */
    public DockingItemHandler forComputer() {
        return computerView ? this : new DockingItemHandler(connector, true);
    }

    private boolean readsLocal(int slot) { return computerView || slot == RECEIVE; }
    private boolean writesPeer(int slot) { return computerView || slot == SEND; }

    public DockingConnectorBlockEntity owner() { return connector; }

    /** Don't load chunks, access a removed BE, or use a stale BE after Sable relocates it. */
    public static boolean live(DockingConnectorBlockEntity entity) {
        if (entity.isRemoved() || !(entity.getLevel() instanceof ServerLevel level)) return false;
        if (!level.getServer().isSameThread()) return false;
        BlockPos pos = entity.getBlockPos();
        return level.isLoaded(pos) && level.getBlockEntity(pos) == entity;
    }

    @Nullable
    public DockingConnectorBlockEntity peer() {
        if (!live(connector) || !ready(connector)) return null;
        BlockPos position = connector.otherConnectorPosition;
        if (position == null || position.equals(connector.getBlockPos())) return null;
        ServerLevel level = (ServerLevel) connector.getLevel();
        if (!level.isLoaded(position)) return null;
        if (!(level.getBlockEntity(position) instanceof DockingConnectorBlockEntity other)) return null;
        if (other == connector || !live(other) || !ready(other)
            || other.getLevel() != level || !connector.getBlockPos().equals(other.otherConnectorPosition)
            || other.inventory == connector.inventory) return null;
        var theirSubLevel = Sable.HELPER.getContaining(other);
        var ourSubLevel = Sable.HELPER.getContaining(connector);
        if (!Objects.equals(connector.otherConnectorSubLevelId, theirSubLevel == null ? null : theirSubLevel.getUniqueId())
            || !Objects.equals(other.otherConnectorSubLevelId, ourSubLevel == null ? null : ourSubLevel.getUniqueId())) return null;
        return other;
    }

    private static boolean ready(DockingConnectorBlockEntity entity) {
        return entity.isLocked() && entity.isExtended()
            && entity.getBlockState().hasProperty(BlockStateProperties.POWERED)
            && entity.getBlockState().getValue(BlockStateProperties.POWERED);
    }

    @Override public int getSlots() { return computerView ? 1 : 2; }

    @Override
    public ItemStack getStackInSlot(int slot) {
        Objects.checkIndex(slot, getSlots());
        DockingConnectorBlockEntity target = readsLocal(slot) ? (live(connector) ? connector : null) : peer();
        return target == null ? ItemStack.EMPTY : target.inventory.getItem(0).copy();
    }

    @Override
    public int getSlotLimit(int slot) {
        Objects.checkIndex(slot, getSlots());
        return CAPACITY;
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        Objects.checkIndex(slot, getSlots());
        return writesPeer(slot) && !stack.isEmpty();
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        Objects.checkIndex(slot, getSlots());
        if (!writesPeer(slot) || stack.isEmpty()) return stack;
        DockingConnectorBlockEntity target = peer();
        return target == null ? stack : insertIntoBuffer(target, stack, simulate);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        Objects.checkIndex(slot, getSlots());
        if (!readsLocal(slot) || amount <= 0 || !live(connector)) return ItemStack.EMPTY;
        ItemStack existing = connector.inventory.getItem(0);
        if (existing.isEmpty()) return ItemStack.EMPTY;
        int taken = Math.min(amount, Math.min(existing.getCount(), existing.getMaxStackSize()));
        ItemStack extracted = existing.copyWithCount(taken);
        if (!simulate) write(connector, existing.copyWithCount(existing.getCount() - taken));
        return extracted;
    }

    /** Return rejected cargo to the physical buffer it was removed from, not the outbound slot. */
    ItemStack restore(int slot, ItemStack stack) {
        return readsLocal(slot) && live(connector) ? insertIntoBuffer(connector, stack, false) : stack;
    }

    private static ItemStack insertIntoBuffer(DockingConnectorBlockEntity target, ItemStack incoming, boolean simulate) {
        if (incoming.isEmpty()) return ItemStack.EMPTY;
        ItemStack existing = target.inventory.getItem(0);
        if (!existing.isEmpty() && !ItemStack.isSameItemSameComponents(existing, incoming)) return incoming;
        int space = Math.max(0, Math.min(CAPACITY, incoming.getMaxStackSize()) - existing.getCount());
        int inserted = Math.min(space, incoming.getCount());
        if (inserted == 0) return incoming;
        if (!simulate) write(target, incoming.copyWithCount(existing.getCount() + inserted));
        return inserted == incoming.getCount() ? ItemStack.EMPTY : incoming.copyWithCount(incoming.getCount() - inserted);
    }

    private static void write(DockingConnectorBlockEntity target, ItemStack stack) {
        target.inventory.setItem(0, stack.isEmpty() ? ItemStack.EMPTY : stack);
        // Simulated's SingleSlotContainer#setChanged does not dirty the owning BE.
        target.setChanged();
    }

    /** True if sending to destination would put cargo back in the exact source buffer. */
    boolean aliases(int sourceSlot, DockingItemHandler destination, int destinationSlot) {
        return readsLocal(sourceSlot) && destination.writesPeer(destinationSlot)
            && (connector == destination.connector || destination.peer() == connector);
    }
}
