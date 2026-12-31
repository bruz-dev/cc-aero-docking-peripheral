-- receive <dock peripheral name> <destination chest name>
local args = {...}
assert(args[1] and args[2], "Usage: receive <dock> <destination chest>")
local dock = assert(peripheral.wrap(args[1]), "Dock not found")
assert(peripheral.wrap(args[2]), "Destination chest not found")
local item = dock.getItemDetail(2)
if not item then print("No incoming cargo"); return end
print(("Received %d item(s)"):format(dock.pushItems(args[2], 2, item.count)))
