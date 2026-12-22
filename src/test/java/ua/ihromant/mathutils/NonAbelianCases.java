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
            new Case(8, 4, 3, 1, 1, 1),        // Q8, v=9, k=3
            new Case(24, 3, 3, 1, 7, 7),       // SL(2,3), v=25, k=3
            new Case(24, 10, 4, 1, 1, 1),      // C3 x D8, v=25, k=4
            new Case(24, 12, 4, 1, 2, 1),      // S4, v=25, k=4
            new Case(27, 3, 4, 1, 2, 2),       // (C3 x C3) : C3, v=28, k=4
            new Case(39, 1, 4, 1, 28, 28),     // C13 : C3, v=40, k=4
            new Case(24, 3, 5, 1, 1, 1)        // SL(2,3), v=25, k=5
    );

    public static final List<Case> MEDIUM = List.of(
            new Case(48, 3, 4, 1, 105, 103),   // (C4 x C4) : C3, v=49, k=4
            new Case(64, 3, 5, 1, 16, 16),     // C8 : C8, v=65, k=5
            new Case(64, 7, 5, 1, 93, 68),     // Q8 : C8, v=65, k=5
            new Case(64, 11, 5, 1, 41, 30),    // (C4 x C2) : (C4 x C2), v=65, k=5
            new Case(64, 238, 5, 1, 78, 78),   // Q8 : Q8, v=65, k=5
            new Case(84, 10, 5, 1, 180, 180),  // C7 x A4, v=85, k=5
            new Case(100, 6, 5, 1, 110, 110),  // C5 x (C5 : C4), v=101, k=5
            new Case(120, 34, 8, 0, 4, 3),     // S5, v=120, k=8
            new Case(126, 3, 6, 0, 1, 1),      // C7 x D18, v=126, k=6
            new Case(168, 42, 7, 7, 1, 1),     // PSL(3,2), v=175, k=7, 7-fixed
            new Case(126, 1, 6, 0, 3, 3)       // C7 : C18, v=126, k=6
    );

    public static final List<Case> HEAVY = List.of(
            new Case(111, 1, 6, 0, 30, 30),    // C37 : C3, v=111, k=6
            new Case(120, 5, 6, 1, 24, 24),    // SL(2,5), v=121, k=6
            new Case(126, 7, 6, 0, 2, 2),      // C3 x (C7 : C6), v=126, k=6
            new Case(125, 3, 6, 1, 20, 20),    // (C5 x C5) : C5, v=126, k=6
            new Case(126, 2, 6, 0, 33, 33)     // C2 x (C7 : C9), v=126, k=6
    );

    public static final List<Case> UNITALS = List.of(
            //new Case(125, 4, 6, 1, 29, 29),    // C25 : C5, v=126, k=6
            new Case(126, 4, 6, 0, 0, 0),      // C9 x D14
            new Case(126, 5, 6, 0, 0, 0),      // D126
            //new Case(126, 8, 6, 0, 129, 129),  // S3 x (C7 : C3)
            new Case(126, 9, 6, 0, 0, 0),      // C7 : (C3 x S3)
            //new Case(126, 10, 6, 0, -1, 900),  // C6 x (C7 : C3)
            new Case(126, 11, 6, 0, 0, 0),     // C3 x C3 x D14
            new Case(126, 12, 6, 0, -1, 74),   // C21 x S3
            new Case(126, 13, 6, 0, 0, 0),     // C3 x D42
            new Case(126, 14, 6, 0, 0, 0),     // C7 x ((C3 x C3) : C2)
            new Case(126, 15, 6, 0, 0, 0)      // (C3 x C3) : D14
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
