package dev.bruz.ccaerodocking;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import dan200.computercraft.shared.platform.ForgeItemContainer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.simulated_team.simulated.content.blocks.docking_connector.DockingConnectorBlockEntity;
import dev.simulated_team.simulated.index.SimBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.Set;
import java.util.List;
import java.util.stream.Collectors;
import java.util.Arrays;

/** Exercises actual block entities, mixin discovery, native capabilities and CC's transfer path. */
@GameTestHolder(AeroDockingMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DockingGameTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void cargoRoundTrip(GameTestHelper helper) {
        BlockPos aPos = new BlockPos(2, 1, 2);
        BlockPos bPos = new BlockPos(5, 1, 2);
        var block = SimBlocks.DOCKING_CONNECTOR.get();
        helper.setBlock(aPos, block.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(bPos, block.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST));
        DockingConnectorBlockEntity a = helper.getBlockEntity(aPos);
        DockingConnectorBlockEntity b = helper.getBlockEntity(bPos);
        helper.assertTrue(a != null && b != null, "Docking block entities must exist");

        var local = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(aPos), Direction.UP);
        var remote = helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, helper.absolutePos(bPos), Direction.UP);
        helper.assertTrue(local instanceof DockingItemHandler && remote instanceof DockingItemHandler, "Native docking capabilities must use the live handler");
        DockingItemHandler aHandler = (DockingItemHandler) local;
        DockingItemHandler bHandler = (DockingItemHandler) remote;

        var peripheral = helper.getLevel().getCapability(PeripheralCapability.get(), helper.absolutePos(aPos), Direction.UP);
        helper.assertTrue(peripheral != null && peripheral.getAdditionalTypes().contains("inventory"), "Inventory trait must be discoverable");
        helper.assertTrue("docking_connector".equals(peripheral.getType()) && peripheral.getTarget() == a, "Original peripheral type and real target");
        Set<String> methods = Arrays.stream(peripheral.getClass().getMethods())
            .filter(method -> method.isAnnotationPresent(LuaFunction.class))
            .map(java.lang.reflect.Method::getName).collect(Collectors.toSet());
        helper.assertTrue(methods.containsAll(Set.of("size", "list", "getItemDetail", "getItemLimit", "pushItems", "pullItems", "getConnectedName", "isDocked")), "Lua API methods must survive mixin transformation");

        helper.assertTrue(!aHandler.insertItem(0, new ItemStack(Items.IRON_INGOT, 8), false).isEmpty(), "Undocked connector must reject cargo");

        helper.setBlock(aPos.west(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(bPos.east(), Blocks.REDSTONE_BLOCK);

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(a.isExtended() && b.isExtended(), "Wait for both connectors to extend"))
            .thenExecute(() -> {
                if (aHandler.peer() == null) a.pairTo(b);
                helper.assertTrue(aHandler.peer() == b && bHandler.peer() == a, "Pair must be mutually locked");
                ItemStack cargo = new ItemStack(Items.IRON_INGOT, 32);
                cargo.set(DataComponents.CUSTOM_NAME, Component.literal("Test cargo"));
                ItemStackHandler source = new ItemStackHandler(1);
                source.setStackInSlot(0, cargo.copy());

                // Calls stock CC's transfer implementation. An explicit destination slot
                // uses its private MappedSlotWrapper, exercising the alias/accessor mixin.
                var dest = new ForgeItemContainer(aHandler).singleSlot(0);
                int sent = new ForgeItemContainer(source).moveTo(0, dest, 20);
                helper.assertTrue(sent == 20 && source.getStackInSlot(0).getCount() == 12, "Exactly 20 items debited from source");
                helper.assertTrue(bHandler.getStackInSlot(1).getCount() == 20 &&
                    ItemStack.isSameItemSameComponents(cargo, bHandler.getStackInSlot(1)), "Exact components and count in remote buffer");

                // Do not merge equally named item types with different data components.
                helper.assertTrue(aHandler.insertItem(0, new ItemStack(Items.IRON_INGOT, 1), false).getCount() == 1, "Component mismatch must reject insertion");
                helper.assertTrue(bHandler.getStackInSlot(1).getCount() == 20, "Rejected insertion must leave buffer unchanged");

                var sameBuffer = new ForgeItemContainer(aHandler).singleSlot(0);
                int aliased = new ForgeItemContainer(bHandler).moveTo(1, sameBuffer, 3);
                helper.assertTrue(aliased < 0 && bHandler.getStackInSlot(1).getCount() == 20, "Paired alias must not move an item to itself");

                // Cache the capability, then break the connection. Native incoming cargo
                // remains recoverable, but the former sender cannot access the remote buffer.
                a.unDock();
                b.unDock();
                helper.assertTrue(aHandler.peer() == null && aHandler.getStackInSlot(0).isEmpty(), "Cached capability can't access old peer");
                helper.assertTrue(aHandler.insertItem(0, cargo, false).getCount() == 32, "Undocked send must not alter remote inventory");
                ItemStackHandler destination = new ItemStackHandler(1);
                int received = new ForgeItemContainer(bHandler).moveTo(1, new ForgeItemContainer(destination), 64);
                helper.assertTrue(received == 20 && bHandler.getStackInSlot(1).isEmpty(), "Undocked receiver can drain real cargo");
                helper.assertTrue(destination.getStackInSlot(0).getCount() + source.getStackInSlot(0).getCount() == 32, "Conservation across round trip");
            }).thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void movingShipCargo(GameTestHelper helper) {
        BlockPos aPos = new BlockPos(2, 2, 2);
        BlockPos bPos = new BlockPos(5, 2, 2);
        var level = helper.getLevel();
        var block = SimBlocks.DOCKING_CONNECTOR.get();
        helper.setBlock(aPos, block.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(bPos, block.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.WEST));
        DockingConnectorBlockEntity oldA = helper.getBlockEntity(aPos);
        oldA.inventory.setItem(0, new ItemStack(Items.DIAMOND, 5));
        oldA.setChanged();
        var oldHandler = new DockingItemHandler(oldA);
        helper.setBlock(aPos.west(), Blocks.REDSTONE_BLOCK);
        helper.setBlock(bPos.east(), Blocks.REDSTONE_BLOCK);

        BlockPos aWorld = helper.absolutePos(aPos);
        BlockPos bWorld = helper.absolutePos(bPos);
        var aBlocks = List.of(aWorld, aWorld.west());
        var bBlocks = List.of(bWorld, bWorld.east());
        var shipA = SubLevelAssemblyHelper.assembleBlocks(level, aWorld, aBlocks, BoundingBox3i.from(aBlocks));
        var shipB = SubLevelAssemblyHelper.assembleBlocks(level, bWorld, bBlocks, BoundingBox3i.from(bBlocks));
        shipA.setName("Test ship A");
        shipB.setName("Test ship B");
        BlockPos aPlot = shipA.getPlot().getCenterBlock();
        BlockPos bPlot = shipB.getPlot().getCenterBlock();

        helper.assertTrue(level.getBlockEntity(aPlot) instanceof DockingConnectorBlockEntity, "Ship A connector moved into plot");
        helper.assertTrue(level.getBlockEntity(bPlot) instanceof DockingConnectorBlockEntity, "Ship B connector moved into plot");
        var a = (DockingConnectorBlockEntity) level.getBlockEntity(aPlot);
        var b = (DockingConnectorBlockEntity) level.getBlockEntity(bPlot);
        helper.assertTrue(Sable.HELPER.getContaining(a) == shipA && Sable.HELPER.getContaining(b) == shipB && shipA != shipB, "Two distinct moving sublevels");
        helper.assertTrue(!DockingItemHandler.live(oldA) && oldHandler.extractItem(1, 5, false).isEmpty(), "Pre-assembly reference cannot extract relocated cargo");
        var aHandler = (DockingItemHandler) level.getCapability(Capabilities.ItemHandler.BLOCK, aPlot, Direction.UP);
        var bHandler = (DockingItemHandler) level.getCapability(Capabilities.ItemHandler.BLOCK, bPlot, Direction.UP);
        helper.assertTrue(aHandler != null && bHandler != null, "Both assembled connectors have item capabilities");
        helper.assertTrue(aHandler.getStackInSlot(1).getCount() == 5 && aHandler.getStackInSlot(1).is(Items.DIAMOND), "Native item buffer survives assembly");

        helper.startSequence()
            .thenWaitUntil(() -> helper.assertTrue(a.isExtended() && b.isExtended(), "Wait for ship connectors to extend"))
            .thenExecute(() -> {
                if (!a.hasOtherConnector()) a.pairTo(b);
            })
            .thenWaitUntil(() -> helper.assertTrue(aHandler.peer() == b && bHandler.peer() == a, "Wait for reciprocal locked sublevels"))
            .thenExecute(() -> {
                var source = new ItemStackHandler(1);
                source.setStackInSlot(0, new ItemStack(Items.COPPER_INGOT, 27));
                int sent = new ForgeItemContainer(source).moveTo(0, new ForgeItemContainer(aHandler).singleSlot(0), 27);
                helper.assertTrue(sent == 27 && source.getStackInSlot(0).isEmpty(), "Debit 27 copper from ship A source");
                helper.assertTrue(bHandler.getStackInSlot(1).getCount() == 27, "Credit exactly 27 to ship B native buffer");
                var destination = new ItemStackHandler(1);
                int received = new ForgeItemContainer(bHandler).moveTo(1, new ForgeItemContainer(destination), 27);
                helper.assertTrue(received == 27 && bHandler.getStackInSlot(1).isEmpty(), "Drain the remote ship buffer");
                helper.assertTrue(destination.getStackInSlot(0).is(Items.COPPER_INGOT) && destination.getStackInSlot(0).getCount() == 27, "Copper conserved across distinct sublevels");
                helper.assertTrue(aHandler.getStackInSlot(1).getCount() == 5, "Opposite-direction buffer undisturbed");
                a.unDock();
                b.unDock();
                helper.assertTrue(aHandler.peer() == null && bHandler.peer() == null, "Cached sublevel handlers lose access after undocking");
            }).thenSucceed();
    }
}
