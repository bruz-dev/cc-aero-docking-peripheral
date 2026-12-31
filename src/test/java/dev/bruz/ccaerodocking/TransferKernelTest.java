package dev.bruz.ccaerodocking;

import org.junit.jupiter.api.Test;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.*;

class TransferKernelTest {
    record Stack(String key, int count, int max) {}
    static final TransferKernel<Stack> KERNEL = new TransferKernel<>(new TransferKernel.StackOps<>() {
        public int count(Stack s) { return s.count; }
        public int maxCount(Stack s) { return s.max; }
        public boolean matches(Stack a, Stack b) { return a.key.equals(b.key); }
        public Stack withCount(Stack s, int count) { return new Stack(s.key, count, s.max); }
    });

    static class Fixture implements TransferKernel.Port<Stack> {
        int source, destination, capacity, recovered;
        int extractAtMost = Integer.MAX_VALUE;
        int realInsertAtMost = Integer.MAX_VALUE;
        int maxStack = 64;
        boolean alias, mismatch, wrongRemainder;
        String key = "iron:components-A";
        Fixture(int source, int destination, int capacity) {
            this.source = source; this.destination = destination; this.capacity = capacity;
        }
        public Stack extract(int amount, boolean simulate) {
            int count = Math.min(source, Math.min(amount, simulate ? Integer.MAX_VALUE : extractAtMost));
            if (!simulate) source -= count;
            return new Stack(key, count, maxStack);
        }
        public int destinations() { return 1; }
        public boolean aliasesSource(int slot) { return alias; }
        public Stack insert(int slot, Stack stack, boolean simulate) {
            int count = mismatch ? 0 : Math.min(stack.count, Math.min(capacity - destination,
                simulate ? Integer.MAX_VALUE : realInsertAtMost));
            if (!simulate) destination += count;
            return new Stack(wrongRemainder ? "wrong" : key, stack.count - count, maxStack);
        }
        public void recover(Stack stack) { recovered += stack.count; source += stack.count; }
        int total() { return source + destination; }
    }

    @Test void transfersOnlyAvailableSpace() {
        Fixture f = new Fixture(40, 60, 64);
        assertEquals(4, KERNEL.move(f, 20)); assertEquals(36, f.source); assertEquals(64, f.destination);
    }

    @Test void simulatedExtractionIsNeverCredited() {
        Fixture f = new Fixture(64, 0, 64); f.extractAtMost = 0;
        assertEquals(TransferKernel.NO_SPACE, KERNEL.move(f, 64)); assertEquals(64, f.source); assertEquals(0, f.destination);
    }

    @Test void shortExtractionCreditsOnlyActualItems() {
        Fixture f = new Fixture(64, 0, 64); f.extractAtMost = 3;
        assertEquals(3, KERNEL.move(f, 64)); assertEquals(61, f.source); assertEquals(3, f.destination);
    }

    @Test void rejectedRemainderReturnsToOriginalSource() {
        Fixture f = new Fixture(64, 0, 64); f.realInsertAtMost = 7;
        assertEquals(7, KERNEL.move(f, 64)); assertEquals(57, f.recovered); assertEquals(64, f.total());
    }

    @Test void rejectAliasAndDistinctComponentsAndFullDestination() {
        Fixture alias = new Fixture(16, 0, 64); alias.alias = true;
        assertEquals(TransferKernel.NO_SPACE, KERNEL.move(alias, 16)); assertEquals(16, alias.source);
        Fixture mismatch = new Fixture(16, 0, 64); mismatch.mismatch = true;
        assertEquals(TransferKernel.NO_SPACE, KERNEL.move(mismatch, 16)); assertEquals(16, mismatch.source);
        Fixture full = new Fixture(16, 64, 64);
        assertEquals(TransferKernel.NO_SPACE, KERNEL.move(full, 16)); assertEquals(80, full.total());
    }

    @Test void boundedByStackLimitAndNonpositiveLimits() {
        Fixture f = new Fixture(64, 0, 64); f.maxStack = 16;
        assertEquals(16, KERNEL.move(f, Integer.MAX_VALUE)); assertEquals(48, f.source);
        assertEquals(TransferKernel.NO_ITEMS, KERNEL.move(f, 0));
        assertEquals(TransferKernel.NO_ITEMS, KERNEL.move(f, -1));
    }

    @Test void invalidRemainderFailsClosed() {
        Fixture f = new Fixture(8, 64, 64); f.wrongRemainder = true;
        assertThrows(IllegalStateException.class, () -> KERNEL.move(f, 8));
        assertEquals(8, f.source);
    }

    @Test void randomizedConservationOverTenThousandTransfers() {
        Random rng = new Random(0xAED0C);
        for (int i = 0; i < 10_000; i++) {
            Fixture f = new Fixture(rng.nextInt(65), rng.nextInt(65), 64);
            f.extractAtMost = rng.nextInt(65); f.realInsertAtMost = rng.nextInt(65);
            int total = f.total(), oldDestination = f.destination, limit = rng.nextInt(80);
            int moved = KERNEL.move(f, limit);
            assertEquals(total, f.total());
            assertEquals(Math.max(0, moved), f.destination - oldDestination);
            assertTrue(f.destination <= 64 && f.source >= 0 && moved <= limit);
        }
    }
}
