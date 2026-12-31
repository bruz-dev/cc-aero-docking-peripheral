package dev.bruz.ccaerodocking;

/**
 * Dependency-free, deterministic core of a single-slot transfer. Stack operations are supplied
 * by the caller so the same algorithm can be tested without bootstrapping Minecraft registries.
 * The Port contract is the same as IItemHandler: insertion returns the unaccepted remainder.
 */
final class TransferKernel<S> {
    static final int NO_ITEMS = -1;
    static final int NO_SPACE = -2;

    interface StackOps<S> {
        int count(S stack);
        int maxCount(S stack);
        boolean matches(S a, S b);
        S withCount(S stack, int count);
    }

    interface Port<S> {
        S extract(int amount, boolean simulate);
        int destinations();
        boolean aliasesSource(int slot);
        S insert(int slot, S stack, boolean simulate);
        void recover(S stack);
    }

    private final StackOps<S> stacks;
    TransferKernel(StackOps<S> stacks) { this.stacks = stacks; }

    int move(Port<S> port, int maxAmount) {
        if (maxAmount <= 0) return NO_ITEMS;
        S probe = port.extract(maxAmount, true);
        if (stacks.count(probe) == 0) return NO_ITEMS;
        int remaining = Math.min(maxAmount, Math.min(stacks.count(probe), stacks.maxCount(probe)));
        int moved = 0;
        for (int slot = 0; slot < port.destinations() && remaining > 0; slot++) {
            if (port.aliasesSource(slot)) continue;
            S available = port.extract(remaining, true);
            if (stacks.count(available) == 0 || !stacks.matches(probe, available)) break;
            available = stacks.withCount(available, Math.min(remaining, stacks.count(available)));
            int offer = accepted(available, port.insert(slot, available, true));
            if (offer == 0) continue;

            S actual = port.extract(offer, false);
            if (stacks.count(actual) == 0) break;
            if (!stacks.matches(probe, actual) || stacks.count(actual) > offer) {
                port.recover(actual);
                break;
            }
            S remainder = port.insert(slot, actual, false);
            int delivered = accepted(actual, remainder);
            moved += delivered;
            remaining -= delivered;
            if (stacks.count(remainder) > 0) {
                port.recover(remainder);
                break;
            }
        }
        return moved == 0 ? NO_SPACE : moved;
    }

    int accepted(S offered, S remainder) {
        int returned = stacks.count(remainder);
        if (returned < 0 || returned > stacks.count(offered)
            || (returned != 0 && !stacks.matches(offered, remainder))) {
            throw new IllegalStateException("Item handler returned an invalid insertion remainder");
        }
        return stacks.count(offered) - returned;
    }
}
