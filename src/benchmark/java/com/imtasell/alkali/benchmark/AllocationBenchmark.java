package com.imtasell.alkali.benchmark;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Synthetic microbenchmarks for the three mechanisms Alkali removes.
 *
 * <p><b>This is not an in-game benchmark.</b> It isolates the allocation and CPU
 * cost of the exact code shapes the patches replace, so the effect of a change
 * can be demonstrated on any machine without a Minecraft client. Tick-time
 * measurements belong in {@code docs/BENCHMARKS.md} and require a real world; see
 * the methodology section there.</p>
 *
 * <p>Run with {@code ./gradlew benchmark}. Numbers are reported as cost per
 * operation and, for the collision case, per 1000 block candidates.</p>
 */
public final class AllocationBenchmark {

    private static final int WARMUP_OPS = 300_000;
    private static final int MEASURED_OPS = 2_000_000;

    /** Prevents the JIT from eliminating measured work. */
    private static volatile long sink;

    private AllocationBenchmark() {
    }

    public static void main(String[] args) {
        System.out.println("Alkali synthetic microbenchmarks (JVM " + System.getProperty("java.version") + ")");
        System.out.println("Not an in-game benchmark. Each row compares the vanilla code shape with the Alkali code shape.");
        System.out.println();
        System.out.printf("%-34s %12s %12s %12s %12s%n",
                "case", "vanilla ns", "alkali ns", "vanilla B", "alkali B");

        collisionBoxes();
        emptyPotionIteration();
        emptyEntitySweep();
    }

    /**
     * Models {@code Block.addCollisionBoxToList(pos, entityBox, out, blockBox)}:
     * vanilla allocates the offset box before testing it, Alkali tests first.
     */
    private static void collisionBoxes() {
        // Ten candidates per step: three overlap the entity box, seven do not - a
        // deliberately generous overlap ratio for a real collision query.
        double[][] blockBoxes = new double[10][6];
        for (int i = 0; i < blockBoxes.length; i++) {
            double offset = (i < 3) ? 0.1D : 1.5D + i;
            blockBoxes[i] = new double[]{0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D};
            blockBoxes[i][0] += offset;
            blockBoxes[i][3] += offset;
        }
        double[] entity = {0.25D, 0.0D, 0.25D, 0.75D, 1.8D, 0.75D};
        List<double[]> out = new ArrayList<double[]>(16);

        long[] vanilla = measure(MEASURED_OPS, () -> {
            out.clear();
            for (double[] block : blockBoxes) {
                // vanilla: allocate, then test, then possibly keep
                double[] shifted = offset(block, 0, 0, 0);
                if (intersects(entity, shifted)) {
                    out.add(shifted);
                }
            }
            sink += out.size();
        }, WARMUP_OPS);

        long[] alkali = measure(MEASURED_OPS, () -> {
            out.clear();
            for (double[] block : blockBoxes) {
                if (CollisionPredicate.intersects(entity, block, 0, 0, 0)) {
                    out.add(offset(block, 0, 0, 0));
                }
            }
            sink += out.size();
        }, WARMUP_OPS);

        print("collision box/block candidate", vanilla, alkali);
        double perThousand = 1000.0D / blockBoxes.length;
        System.out.printf("    -> per 1000 candidates: %.1f us vs %.1f us, %.0f B vs %.0f B%n",
                vanilla[0] * perThousand / 1000.0D, alkali[0] * perThousand / 1000.0D,
                vanilla[1] * perThousand, alkali[1] * perThousand);
    }

    /**
     * Models {@code EntityLivingBase#updatePotionEffects} for an entity that has no
     * active potion effects, which is the common case.
     */
    private static void emptyPotionIteration() {
        Map<String, String> activePotions = new HashMap<String, String>();

        long[] vanilla = measure(MEASURED_OPS, () -> {
            Iterator<String> iterator = activePotions.keySet().iterator();
            while (iterator.hasNext()) {
                sink += iterator.next().length();
            }
        }, WARMUP_OPS);

        long[] alkali = measure(MEASURED_OPS, () -> {
            Iterator<String> iterator = (activePotions.isEmpty()
                    ? Collections.<String>emptySet()
                    : activePotions.keySet()).iterator();
            while (iterator.hasNext()) {
                sink += iterator.next().length();
            }
        }, WARMUP_OPS);

        print("potion iteration (no effects)", vanilla, alkali);
    }

    /**
     * Models {@code World#updateEntities} on a tick where no entity was unloaded.
     */
    private static void emptyEntitySweep() {
        List<Object> loaded = new ArrayList<Object>(1024);
        for (int i = 0; i < 1024; i++) {
            loaded.add(new Object());
        }
        List<Object> unloaded = new ArrayList<Object>();

        long[] vanilla = measure(MEASURED_OPS / 4, () -> {
            loaded.removeAll(unloaded);
            sink += loaded.size();
        }, WARMUP_OPS / 8);

        long[] alkali = measure(MEASURED_OPS / 4, () -> {
            if (!unloaded.isEmpty()) {
                loaded.removeAll(unloaded);
            }
            sink += loaded.size();
        }, WARMUP_OPS / 8);

        print("entity sweep (1024 loaded, 0 unloaded)", vanilla, alkali);
    }

    // ------------------------------------------------------------------
    // minimal AABB stand-in with the exact arithmetic of AxisAlignedBB
    // ------------------------------------------------------------------

    private static double[] offset(double[] box, int x, int y, int z) {
        return new double[]{box[0] + x, box[1] + y, box[2] + z, box[3] + x, box[4] + y, box[5] + z};
    }

    private static boolean intersects(double[] a, double[] b) {
        return a[0] < b[3] && a[3] > b[0] && a[1] < b[4] && a[4] > b[1] && a[2] < b[5] && a[5] > b[2];
    }

    /** Same predicate as {@code CollisionMath}, inlined on primitives. */
    private static final class CollisionPredicate {
        static boolean intersects(double[] entity, double[] block, int x, int y, int z) {
            return entity[0] < block[3] + (double) x && entity[3] > block[0] + (double) x
                    && entity[1] < block[4] + (double) y && entity[4] > block[1] + (double) y
                    && entity[2] < block[5] + (double) z && entity[5] > block[2] + (double) z;
        }
    }

    // ------------------------------------------------------------------
    // measurement helpers
    // ------------------------------------------------------------------

    private interface Operation {
        void run();
    }

    private static long[] measure(int ops, Operation operation, int warmupOps) {
        for (int i = 0; i < warmupOps; i++) {
            operation.run();
        }

        com.sun.management.ThreadMXBean threads = threads();
        long threadId = Thread.currentThread().getId();

        long bytesBefore = allocated(threads, threadId);
        long start = System.nanoTime();
        for (int i = 0; i < ops; i++) {
            operation.run();
        }
        long elapsed = System.nanoTime() - start;
        long bytes = allocated(threads, threadId) - bytesBefore;

        return new long[]{elapsed / ops, bytes / ops};
    }

    private static com.sun.management.ThreadMXBean threads() {
        java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        if (bean instanceof com.sun.management.ThreadMXBean) {
            com.sun.management.ThreadMXBean hotSpot = (com.sun.management.ThreadMXBean) bean;
            hotSpot.setThreadAllocatedMemoryEnabled(true);
            return hotSpot;
        }
        return null;
    }

    private static long allocated(com.sun.management.ThreadMXBean threads, long threadId) {
        return threads == null ? -1L : threads.getThreadAllocatedBytes(threadId);
    }

    private static void print(String name, long[] vanilla, long[] alkali) {
        System.out.printf("%-34s %12d %12d %12d %12d%n", name, vanilla[0], alkali[0], vanilla[1], alkali[1]);
    }
}
