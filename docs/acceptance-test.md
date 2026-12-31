# In-game acceptance checklist

Use a disposable world on the pinned mod versions before installing on an existing ship. These are manual test cases, not claims of completed Minecraft testing.

## Setup
Two moving Sable sublevels, each with a docking connector, switch or redstone source, chest, computer and enabled wired modems. Position connectors facing one another and verify both are locked. Name both ships. Use known item totals and count actual chest stacks, the two native receiving buffers (Lua slot 1 per connector), player inventories and any drops.

| Test | Expected |
| --- | --- |
| Peripheral discovery | Type docking_connector, additional inventory type, 8 new methods visible, original getConnectedName works. |
| Undocked | size=1, isDocked=false, send returns 0; previously received cargo remains extractable. |
| Lock both | isDocked=true both ends; transfer starts only now. |
| Basic A to B | A sends 32, B receives exactly 32, stock sum unchanged. |
| Reverse and simultaneous scripts | Both independently transfer; no stack created. |
| Partial destination | Send to buffer with only 4 spaces; returns 4, remaining stock stays in source. |
| Full destination | Returns 0, unchanged stacks. |
| Components | Try two differently named tools/enchanted books or other distinct components. No merging or changing components. |
| Item max stack | Test eggs (16) and non-stackable items (1). |
| Invalid slot | 0, 2 and remote out-of-range indices produce Lua errors without mutation. |
| Limits | Negative/zero moves return 0; huge limit respects stack maximum. |
| No destination | Missing name/non-inventory reports standard CC error. |
| Alias | A's slot 1 -> B's slot 1 (same underlying buffer) returns 0, no mutation; direct self also cannot duplicate. |
| Chest-side transfer | chest.pushItems(dock, ...) and chest.pullItems(dock, ...) work. Test explicit target slots and omitted target slot. |
| Disconnect during repeated sends | Toggle power while running scripts; after unlock no new deposits, incoming cargo recoverable. |
| Re-dock to another ship | No access to previous peer from cached peripheral or item capability. |
| Chunk unload | Old calls cannot force-load or touch unloaded partners; after reload mutual lock required. |
| Restart world | Both incoming buffers survive orderly save/restart. No new cargo created. |
| Break / replace connector | Old peripheral cannot access new entity; native inventory drops once. |
| Assemble / disassemble | Repeat with non-empty incoming buffer, confirm Sable moves it without extra drops/copies. |
| Simulated insertion / automation | Use funnel or hopper: component identity, directionality and count must match CC. Verify fluid, FE and wired CC bridging still work. |
| Simultaneous CC and hopper | Over multiple ticks total count (including drops) remains constant. |

For each step, preserve the source/recipient counts and returned moved count. Inspect the server log for mixin errors or recovery drops. Re-run the above after any upstream version change.
