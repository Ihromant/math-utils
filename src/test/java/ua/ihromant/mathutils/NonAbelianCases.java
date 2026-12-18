package ua.ihromant.mathutils;

import ua.ihromant.mathutils.group.GapGroup;
import ua.ihromant.mathutils.group.Group;
import ua.ihromant.mathutils.group.GroupIndex;
import ua.ihromant.mathutils.util.FixBS;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

public final class NonAbelianCases {
    public record Case(int ord, int idx, int k, int fixed, int expectedDf, int expectedIso) {}

    @FunctionalInterface
    public interface Solver {
        void solve(Group group, int fixed, int k, Consumer<FixBS[]> sink);
    }

    public static final List<Case> FAST = List.of(
            new Case(8, 4, 3, 1, 1, 1),      // Q8, v=9, k=3
            new Case(24, 3, 3, 1, 7, 7),     // SL(2,3), v=25, k=3
            new Case(24, 10, 4, 1, 1, 1),    // C3 x D8, v=25, k=4
            new Case(24, 12, 4, 1, 2, 1),    // S4, v=25, k=4
            new Case(27, 3, 4, 1, 2, 2),     // (C3 x C3) : C3, v=28, k=4
            new Case(39, 1, 4, 1, 28, -1),   // C13 : C3, v=40, k=4
            new Case(24, 3, 5, 1, 1, 1)      // SL(2,3), v=25, k=5
    );

    public static final List<Case> MEDIUM = List.of(
            new Case(64, 3, 5, 1, 16, 16),   // C8 : C8, v=65, k=5
            new Case(64, 7, 5, 1, 93, 68)    // Q8 : C8, v=65, k=5
    );

    public static final List<Case> HEAVY = List.of(
            new Case(111, 1, 6, 0, -1, 30),  // C37 : C3, v=111, k=6
            new Case(126, 1, 6, 0, -1, 3),   // C7 : C18, v=126, k=6
            new Case(126, 3, 6, 0, -1, 1)    // C7 x D18, v=126, k=6
    );

    public static void runSuite(String label, List<Case> cases, Solver solver) throws IOException {
        double totalSec = 0;
        for (Case c : cases) {
            GapGroup gg = GroupIndex.gapGroup(c.ord, c.idx);
            Group group = gg.group();
            AtomicInteger dfCount = new AtomicInteger();
            Set<FixBS> canons = ConcurrentHashMap.newKeySet();
            long t0 = System.nanoTime();
            solver.solve(group, c.fixed, c.k, base -> {
                dfCount.incrementAndGet();
                Liner lnr = generateLiner(group, c.fixed, c.k, base);
                canons.add(lnr.smallCanon());
            });
            double sec = (System.nanoTime() - t0) / 1e9;
            totalSec += sec;
            System.out.printf("%s (%d,%d) %-18s k=%d fix=%d | DF=%-4d Iso=%-4d | %.3fs%n",
                    label, c.ord, c.idx, group.name(), c.k, c.fixed, dfCount.get(), canons.size(), sec);
            if (c.expectedDf >= 0) {
                assertEquals(c.expectedDf, dfCount.get(), label + " DF mismatch for " + group.name());
            }
            if (c.expectedIso >= 0) {
                assertEquals(c.expectedIso, canons.size(), label + " Iso mismatch for " + group.name());
            }
        }
        System.out.printf("%s TOTAL: %.3fs%n", label, totalSec);
    }

    public static Liner generateLiner(Group table, int fixed, int k, FixBS[] base) {
        List<int[]> lines = new ArrayList<>();
        int ord = table.order();
        int fixedCounter = ord;
        int v = ord + fixed;
        for (FixBS arr : base) {
            Set<FixBS> set = new HashSet<>(ord);
            List<int[]> res = new ArrayList<>();
            boolean sh = arr.cardinality() == k - 1;
            for (int i = 0; i < ord; i++) {
                FixBS fbs = new FixBS(v);
                for (int el = arr.nextSetBit(0); el >= 0; el = arr.nextSetBit(el + 1)) {
                    if (el >= ord) {
                        sh = true;
                        continue;
                    }
                    fbs.set(table.op(i, el));
                }
                if (sh) {
                    fbs.set(fixedCounter);
                }
                if (set.add(fbs)) {
                    res.add(fbs.toArray());
                }
            }
            lines.addAll(res);
            if (sh) {
                fixedCounter++;
            }
        }
        if (fixed == k) {
            lines.add(IntStream.range(ord, v).toArray());
        }
        return new Liner(v, lines.toArray(int[][]::new));
    }
}
