# CC: Aero Docking Peripheral

A NeoForge add-on for Create Aeronautics and CC: Tweaked. Existing docking connectors keep their normal block, physics, redstone, fluid, energy, and wired-network behavior. They also become CC inventory peripherals: no new cargo block, recipe, GUI, or independent storage.

## Target versions

| Dependency | Version |
| --- | --- |
| Minecraft | 1.21.1 |
| Java | JDK 21 |
| NeoForge | 21.1.265 or later in 21.1.x |
| Create Aeronautics (bundled Simulated) | 1.3.3 |
| Create | 6.0.10 |
| Sable | 2.0.4 |
| CC: Tweaked | 1.122.x or 1.123.x (default development version: 1.122.0) |

Simulated is pinned and CC: Tweaked is limited to the 1.122.x–1.123.x release series because the integration depends on internal capability and transfer method signatures. Both CC series share the required transfer implementation; CI builds and exercises the game tests against 1.122.0, 1.123.0, and 1.123.1. Do not widen the range to untested release series without reviewing the mixins. Both client and dedicated server should use the same mod versions.

## Build in IntelliJ IDEA

1. Clone this repository, or use **File > New > Project from Version Control** with `https://github.com/bruz-dev/cc-aero-docking-peripheral.git`.
2. Open the root as a Gradle project, select **Gradle Wrapper** and **JDK 21** for the Gradle JVM.
3. Wait for the first Gradle sync and Minecraft dependency setup (internet access required).
4. Run `./gradlew build` (Windows: `gradlew.bat build`) in the terminal, or run the Gradle *build* task.
5. Copy `build/libs/cc-aero-docking-peripheral-1.0.2.jar` (not the sources JAR) into the instance's `mods` folder with the versions above.

For a dev instance use `./gradlew runClient` or `./gradlew runServer`. The server run may need its EULA accepted locally before launch. All released mod dependencies are downloaded from Modrinth; their JARs are not redistributed in this repository or bundled into the output. The Gradle wrapper is included.

## Inventory behavior

The connector is a directional inventory **interface**, not an ordinary chest. Each physical connector has one native 64-item buffer (or a lower item stack limit). ComputerCraft exposes exactly **one** slot:

| Operation on Lua slot 1 | Behavior |
| --- | --- |
| Read / extract | This connector's receive buffer; cargo can still be collected after undocking. |
| Insert | Send into the paired connector's receive buffer; allowed only while mutually locked. |

Both directions can operate independently, but a given send can never use more than the receiving connector's one stack. `list()` and `getItemDetail(1)` show only locally received cargo. `getOutgoingItemDetail()` separately reports cargo waiting on the peer, or nil if it is empty or unavailable. Do not include outgoing status in stock totals. Native non-CC automation retains the original two-direction slot interface (one insert-only and one extract-only) backed by the very same native buffers.

**Migration from 1.0.1:** use Lua slot 1 for receiving as well as sending. Change previous `pushItems(..., 2, ...)`, `getItemDetail(2)` and chest-side `pullItems(dockName, 2, ...)` calls to slot 1. No saved cargo is moved or copied by the update.

The peripheral type remains `docking_connector`, with additional type `inventory`. Existing `getConnectedName()` remains available.

| Function | Behavior |
| --- | --- |
| `size()` | Returns 1 |
| `list()` | Sparse table of locally received items (slot 1 only) |
| `getItemDetail(slot)` | CC item detail table or nil |
| `getItemLimit(slot)` | Nominal slot capacity 64 (item max stack may be smaller) |
| `pushItems(toName, fromSlot [, limit [, toSlot]])` | Standard CC transfer; returns items moved |
| `pullItems(fromName, fromSlot [, limit [, toSlot]])` | Standard CC transfer; returns items moved |
| `getOutgoingItemDetail()` | Read-only status of the remote receive buffer, or nil |
| `isDocked()` | True only for a currently loaded, reciprocal locked pair |
| `getConnectedName()` | Original Aeronautics ship-name method |

## Wiring two ships

Connect a wired modem to a chest and to the physical connector on each ship, enable the modem's peripheral access, and join the local modems with networking cable. A computer adjacent to a connector can also wrap its side directly; named remote inventories must be reachable through the computer's wired network.

On ship A, replace the example names with the actual local peripherals printed by `peripheral.getNames()`:

```lua
local dock = peripheral.wrap("docking_connector_0")
local source = "minecraft:chest_0"
if dock.isDocked() then
  print(dock.pullItems(source, 1, 32, 1)) -- send A chest slot 1 to B
end
```

On ship B:

```lua
local dock = peripheral.wrap("docking_connector_1")
local destination = "minecraft:chest_1"
print(dock.pushItems(destination, 1, 32)) -- collect from B's inbound buffer
```

Standard chest-side calls work too: `chest.pushItems(dockName, 1, 32, 1)` and `chest.pullItems(dockName, 1, 32)`. You can find all names using `peripheral.getNames()` and inspect methods using `peripheral.getMethods(name)`.

See [examples](examples/) for reusable Lua programs.

## Safety design

- The add-on updates the native receiving block entity's actual inventory; there are no ghost items or separately persisted copies.
- Every handler operation resolves the current peer, checks both loaded block entity identities, locked/extended/powered state, reciprocal coordinates and sublevel identifiers. Cached NeoForge capabilities never retain an old peer or load chunks.
- All Lua inventory methods execute on the server thread; simulations never mutate storage. Extracted and returned stacks are copies; item identity includes every component, with real item stack limits respected.
- CC's transfer path is intercepted **only** for docking operations, including chest-side calls. It debits real source items before inserting, avoids self/paired aliases in both the native and CC slot views, and returns any rejected remainder to the source. If a sided inventory cannot accept the remainder back, it is dropped once at a Sable-projected dock position.
- Native block entity dirty marking is performed on each actual buffer mutation. Aeronautics already saves, moves and drops its native inventory.
- Required mixins fail during loading if the pinned upstream targets change rather than silently exposing a partial implementation.

These guarantees apply to normal, contract-compliant inventory implementations and synchronous server execution. A server process crash between independent chunk saves, external mods that violate their inventory contract, forced NBT edits, or upstream physics/assembly bugs cannot be made impossible by a peripheral add-on. Back up worlds before testing.

## Verification

Run `./gradlew test` for the deterministic transfer-kernel test suite. It includes short or failed extraction, partial acceptance, incompatible components, full buffers, aliases and 10,000 randomized item-conservation cases. See [in-game acceptance checklist](docs/acceptance-test.md) for the Minecraft/Sable integration tests required before deployment.

Source compatibility was inspected against the exact released Aeronautics and CC binaries. The transfer kernel's eight JUnit tests pass in isolation. **Previously verified on CC 1.123.1:** Gradle compilation, all eight JUnit tests (including 10,000 randomized transfers), JAR packaging, and both actual NeoForge server integration tests passed in [GitHub Actions run #4](https://github.com/bruz-dev/cc-aero-docking-peripheral/actions/runs/52964586714). One game test exercises a same-grid connector pair, the native capability, CC transfer methods, explicit-slot alias rejection, components and undocking. The second assembles two distinct Sable sublevels, verifies cargo survives assembly and old references cannot extract it, transfers real cargo between the ships, and verifies the other direction's buffer is unchanged. Run `./gradlew runGameTestServer` to repeat these tests using CC 1.122.0, or use `-Pcc_version_id=vNI1YrHg` for CC 1.123.1. The [current CI workflow](https://github.com/bruz-dev/cc-aero-docking-peripheral/actions/workflows/build.yml) checks all three released versions in the supported series. An additional GameTest exercises CC’s actual generated method bindings, including optional arguments, one-slot reporting, full-buffer refusal, self/paired alias rejection, and chest-side transfers. The remaining manual acceptance cases (including orderly reload, configuration-specific wiring and long-running multiplayer stress) are recommended before deployment.

## Upstream references

- [Aeronautics 1.3.3](https://modrinth.com/mod/create-aeronautics/version/demX2roU)
- [Simulated docking connector source](https://github.com/Creators-of-Aeronautics/Simulated-Project/tree/main/simulated/common/src/main/java/dev/simulated_team/simulated/content/blocks/docking_connector)
- [Simulated existing CC peripheral](https://github.com/Creators-of-Aeronautics/Simulated-Project/blob/main/simulated/common/src/main/java/dev/simulated_team/simulated/compat/computercraft/peripherals/DockingConnectorPeripheral.java)
- [CC inventory Lua documentation](https://tweaked.cc/generic_peripheral/inventory.html)
- [CC 1.123.1 transfer implementation](https://github.com/cc-tweaked/CC-Tweaked/blob/v1.21.1-1.123.1/projects/forge/src/main/java/dan200/computercraft/shared/platform/ForgeItemContainer.java)
- [NeoForge item capabilities](https://docs.neoforged.net/docs/1.21.1/inventories/capabilities/)
- [ModDevGradle](https://github.com/neoforged/ModDevGradle)

Not affiliated with Create, the Simulated Team, Sable, or CC: Tweaked.
