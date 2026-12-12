package dev.orozar.runtime;

import dev.orozar.runtime.parity.Interval;
import dev.orozar.runtime.parity.IntervalGuard;
import dev.orozar.runtime.scheduler.MpscRingQueue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/** GPU-free verification of the Step 4 scheduler and parity guard. */
public final class RuntimeSelfTest {

    private RuntimeSelfTest() {
    }

    public static void main(String[] args) throws Exception {
        ringQueue();
        intervalArithmetic();
        System.out.println("[RuntimeSelfTest] ALL CHECKS PASSED");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static void ringQueue() throws Exception {
        MpscRingQueue<Integer> queue = new MpscRingQueue<>(1024);
        int producers = 4;
        int perProducer = 200;
        CountDownLatch done = new CountDownLatch(producers);
        AtomicInteger rejected = new AtomicInteger();

        for (int p = 0; p < producers; p++) {
            final int base = p * perProducer;
            Thread thread = new Thread(() -> {
                for (int i = 0; i < perProducer; i++) {
                    if (!queue.offer(base + i)) {
                        rejected.incrementAndGet();
                        Thread.onSpinWait();
                        i--;
                    }
                }
                done.countDown();
            });
            thread.start();
        }
        done.await();

        AtomicInteger consumed = new AtomicInteger();
        Integer value;
        while ((value = queue.poll()) != null) {
            consumed.incrementAndGet();
        }
        check(rejected.get() == 0, "unexpected rejection: " + rejected.get());
        check(consumed.get() == producers * perProducer,
                "lost tasks: " + consumed.get() + " of " + producers * perProducer);
        check(queue.isEmpty(), "queue must drain empty");
    }

    private static void intervalArithmetic() {
        Interval positive = Interval.point(2.0).add(Interval.point(3.0));
        IntervalGuard guard = new IntervalGuard(0.00025);
        check(guard.canSkip(positive), "strictly positive cell must skip");
        guard.record(positive);

        Interval straddling = new Interval(-1.0, 1.0);
        check(!guard.canSkip(straddling), "zero-straddling cell must repair");
        guard.record(straddling);
        guard.recordRepair(3);

        check(guard.skippedCells() == 1, "skip counter");
        check(guard.ambiguousCells() == 1, "ambiguous counter");
        check(guard.repairedVoxels() == 3, "repair counter");
        check(guard.skipRate() == 0.5, "skip rate");

        Interval product = Interval.point(2.0).mul(new Interval(-1.0, 3.0));
        check(product.min() == -2.0 && product.max() == 6.0, "interval multiplication");
        check(new Interval(-3.0, 1.0).abs().min() == 0.0, "abs across zero");
    }
}
