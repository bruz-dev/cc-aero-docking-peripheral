package dev.bruz.ccaerodocking.mixin;

import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IComputerAccess;
import dan200.computercraft.shared.peripheral.generic.methods.InventoryMethods;
import dev.bruz.ccaerodocking.DockingItemHandler;
import dev.simulated_team.simulated.compat.computercraft.peripherals.DockingConnectorPeripheral;
import dev.simulated_team.simulated.compat.computercraft.peripherals.SimPeripheral;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.Map;
import java.util.Set;

/** Adds the stock CC inventory API without replacing the peripheral's type, name or wired behavior. */
@Mixin(value = DockingConnectorPeripheral.class, remap = false)
abstract class DockingConnectorPeripheralMixin extends SimPeripheral<DockingConnectorBlockEntity> {
    @Unique private static final InventoryMethods CC_AERO_METHODS = new InventoryMethods();

    protected DockingConnectorPeripheralMixin(DockingConnectorBlockEntity connector) {
        super(connector);
    }

    @Override
    public Set<String> getAdditionalTypes() { return Set.of("inventory"); }

    @Override
    public Object getTarget() { return blockEntity; }

    @Unique
    private DockingItemHandler ccAero$handler() throws LuaException {
        if (!DockingItemHandler.live(blockEntity)) throw new LuaException("Docking connector is no longer available");
        return new DockingItemHandler(blockEntity).forComputer();
    }

    @LuaFunction(mainThread = true)
    public final int size() throws LuaException { return CC_AERO_METHODS.size(ccAero$handler()); }

    @LuaFunction(mainThread = true)
    public final Map<Integer, Map<String, ?>> list() throws LuaException { return CC_AERO_METHODS.list(ccAero$handler()); }

    @LuaFunction(mainThread = true)
    public final Map<?, ?> getItemDetail(int slot) throws LuaException { return CC_AERO_METHODS.getItemDetail(ccAero$handler(), slot); }

    @LuaFunction(mainThread = true)
    public final long getItemLimit(int slot) throws LuaException { return CC_AERO_METHODS.getItemLimit(ccAero$handler(), slot); }

    // Mixin may strip generic parameter signatures (including Optional<Integer>).
    // CC's Lua method generator rejects erased Optional arguments, silently omitting
    // the entire method. Parse IArguments instead; CC still validates and moves items.
    @LuaFunction(mainThread = true)
    public final int pushItems(IComputerAccess computer, IArguments args) throws LuaException {
        return CC_AERO_METHODS.pushItems(ccAero$handler(), computer,
            args.getString(0), args.getInt(1), args.optInt(2), args.optInt(3));
    }

    @LuaFunction(mainThread = true)
    public final int pullItems(IComputerAccess computer, IArguments args) throws LuaException {
        return CC_AERO_METHODS.pullItems(ccAero$handler(), computer,
            args.getString(0), args.getInt(1), args.optInt(2), args.optInt(3));
    }

    /** Optional status: the outbound stack is not part of this connector's own inventory. */
    @LuaFunction(mainThread = true)
    public final Map<?, ?> getOutgoingItemDetail() throws LuaException {
        ccAero$handler(); // Validate this block entity is still live.
        return CC_AERO_METHODS.getItemDetail(new DockingItemHandler(blockEntity), 1);
    }

    @LuaFunction(mainThread = true)
    public final boolean isDocked() throws LuaException { return ccAero$handler().peer() != null; }
}
