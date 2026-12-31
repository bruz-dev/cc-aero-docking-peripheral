-- send <dock peripheral name> <source chest name> [maximum per slot]
local args = {...}
assert(args[1] and args[2], "Usage: send <dock> <source chest> [limit]")
local dock = assert(peripheral.wrap(args[1]), "Dock not found")
local source = assert(peripheral.wrap(args[2]), "Source chest not found")
local limit = tonumber(args[3]) or 64
if not dock.isDocked() then print("Dock is not locked"); return end
local total = 0
for slot, item in pairs(source.list()) do
    if not dock.isDocked() then break end
    local moved = dock.pullItems(args[2], slot, math.min(limit, item.count), 1)
    total = total + moved
end
print(("Sent %d item(s)"):format(total))
