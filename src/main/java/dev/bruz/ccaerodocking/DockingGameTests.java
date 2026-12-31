package dev.bruz.ccaerodocking;

import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.PeripheralCapability;
import dan200.computercraft.shared.platform.ForgeItemContainer;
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
}
