package dev.orozar.runtime.scheduler;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bounded lock-free multi-producer / single-consumer ring using Java 25
 * {@link VarHandle} acquire/release operations. Worldgen worker threads never
 * block on GPU fences; the dispatcher is the sole consumer.
 */
public final class MpscRingQueue<E> {

    private static final VarHandle SLOTS =
            MethodHandles.arrayElementVarHandle(Object[].class);

    private final Object[] slots;
    private final int mask;
    private final AtomicInteger tail = new AtomicInteger();
    private final AtomicInteger head = new AtomicInteger();

    public MpscRingQueue(int capacity) {
        if (capacity <= 0 || (capacity & (capacity - 1)) != 0) {
            throw new IllegalArgumentException("capacity must be a positive power of two");
        }
        this.slots = new Object[capacity];
        this.mask = capacity - 1;
    }

    /** Non-blocking enqueue. Returns false when the ring is full. */
    @SuppressWarnings("unchecked")
    public boolean offer(E item) {
        if (item == null) {
            throw new NullPointerException("item");
        }
        int index = tail.getAndIncrement();
        if (index - head.get() >= slots.length) {
            tail.decrementAndGet();
            return false;
        }
        while ((Cell<E>) SLOTS.getVolatile(slots, index & mask) != null) {
            Thread.onSpinWait();
        }
        SLOTS.setRelease(slots, index & mask, new Cell<>(item));
        return true;
    }

    /** Single-consumer poll. Returns null when no batch is available. */
    @SuppressWarnings("unchecked")
    public E poll() {
        Cell<E> cell = (Cell<E>) SLOTS.getAcquire(slots, head.get() & mask);
        if (cell == null) {
            return null;
        }
        SLOTS.setRelease(slots, head.get() & mask, null);
        head.incrementAndGet();
        return cell.item;
    }

    public int size() {
        return Math.max(0, tail.get() - head.get());
    }

    public boolean isEmpty() {
        return size() == 0;
    }

    public int capacity() {
        return slots.length;
    }

    private record Cell<E>(E item) {
    }
}
