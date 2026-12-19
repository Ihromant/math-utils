package ua.ihromant.mathutils;

import org.junit.jupiter.api.Test;
import ua.ihromant.mathutils.util.FixBS;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class BibdFinder7BenchmarkTest {

    private record BenchCase(int v, int k, int expectedUnique) {}

    private static final List<BenchCase> FAST_CASES = List.of(
            new BenchCase(91, 7, 2),
            new BenchCase(91, 6, 4),
            new BenchCase(85, 5, 170),
            new BenchCase(81, 5, 528),
            new BenchCase(64, 4, 12048),
            new BenchCase(61, 4, 18132)
    );

    private static final List<BenchCase> ONE_ROT_CASES = List.of(
            new BenchCase(8, 3, 1),       // C8,  S(2,3,9)
            new BenchCase(26, 3, 36),     // C26, S(2,3,27)
            new BenchCase(32, 3, 242),    // C32, S(2,3,33)
            new BenchCase(15, 4, 1),      // C15, S(2,4,16)
            new BenchCase(39, 4, 2),      // C39, S(2,4,40)
            new BenchCase(51, 4, 166),    // C51, S(2,4,52)
            new BenchCase(63, 4, 18532),  // C63, S(2,4,64)
            new BenchCase(24, 5, 1),      // C24, S(2,5,25)
            new BenchCase(64, 5, 4),      // C64, S(2,5,65)
            new BenchCase(84, 5, 1072)    // C84, S(2,5,85)
    );

    private static final List<BenchCase> OTHER_CASES = List.of(
            new BenchCase(33, 4, 4),
            new BenchCase(60, 5, 4),
            new BenchCase(120, 6, 24)
    );

    @Test
    public void benchFast() {
        for (BenchCase c : FAST_CASES) {
            runBenchmark(c);
        }
    }

    @Test
    public void benchOneRotational() {
        for (BenchCase c : ONE_ROT_CASES) {
            runBenchmark(c);
        }
    }

    @Test
    public void benchOther() {
        for (BenchCase c : OTHER_CASES) {
            runOtherBenchmark(c);
        }
    }

    @Test
    public void bench121() {
        runBenchmark(new BenchCase(121, 6, 48));
    }

    @Test
    public void bench126() {
        runBenchmark(new BenchCase(126, 6, 64));
    }

    @Test
    public void bench125OneRot() {
        runBenchmark(new BenchCase(125, 6, 8)); // C125, S(2,6,126)
    }

    @Test
    public void bench145Other() {
        runOtherBenchmark(new BenchCase(145, 6, -1));
    }

    @Test
    public void bench169Winner() {
        int v = 169;
        int k = 7;
        int blocksNeeded = (v - 1) / (k * (k - 1));
        FixBS filter = new FixBS(v);
        filter.set(0);

        int[] winner = {0, 1, 3, 11, 48, 65, 83};
        long t0 = System.nanoTime();
        AtomicInteger rawCount = new AtomicInteger();
        BibdFinder7Test.Tst consumer = (design, blockIdx) -> {
            if (blockIdx + 1 == blocksNeeded) {
                rawCount.incrementAndGet();
                System.out.println(Arrays.deepToString(design));
                return true;
            }
            return false;
        };

        int[][] design = new int[blocksNeeded][k];
        System.arraycopy(winner, 0, design[0], 0, k);
        BibdFinder7Test.State initial = BibdFinder7Test.State.forDesign(v, filter, design, k, 1);
        BibdFinder7Test.calcCycles(initial, 1, 2, 1, consumer);

        double searchSec = (System.nanoTime() - t0) / 1e9;
        System.out.printf("v=%d, k=%d winner | raw=%d | search=%.2fs%n", v, k, rawCount.get(), searchSec);
    }

    @Test
    public void bench169Sample() {
        int v = 169;
        int k = 7;
        int blocksNeeded = (v - 1) / (k * (k - 1));
        FixBS filter = new FixBS(v);
        filter.set(0);
        int[] multipliers = Combinatorics.multipliers(v);

        long t0 = System.nanoTime();
        List<int[]> firstBlocks = BibdFinder7Test.findFirstBlocks(v, k, filter, multipliers);
        double firstSec = (System.nanoTime() - t0) / 1e9;

        int sampleSize = Math.min(1000, firstBlocks.size());
        List<int[]> pool = new ArrayList<>(firstBlocks);
        Random rnd = new Random(42);
        List<int[]> sample = new ArrayList<>(sampleSize);
        for (int i = 0; i < sampleSize; i++) {
            int j = i + rnd.nextInt(pool.size() - i);
            int[] picked = pool.get(j);
            pool.set(j, pool.get(i));
            sample.add(picked);
        }

        long t1 = System.nanoTime();
        AtomicInteger rawCount = new AtomicInteger();
        BibdFinder7Test.Tst consumer = (design, blockIdx) -> {
            if (blockIdx + 1 == blocksNeeded) {
                rawCount.incrementAndGet();
                return true;
            }
            return false;
        };

        sample.parallelStream().forEach(init -> {
            int[][] design = new int[blocksNeeded][k];
            System.arraycopy(init, 0, design[0], 0, k);
            BibdFinder7Test.State initial = BibdFinder7Test.State.forDesign(v, filter, design, k, 1);
            BibdFinder7Test.calcCycles(initial, 1, 2, 1, consumer);
        });

        double searchSec = (System.nanoTime() - t1) / 1e9;
        System.out.printf("v=%d, k=%d sample=%d/%d (firstBlocks=%.2fs) | raw=%d | search=%.2fs | estFull=%.1fh%n",
                v, k, sample.size(), firstBlocks.size(), firstSec, rawCount.get(), searchSec,
                searchSec * firstBlocks.size() / sample.size() / 3600.0);
    }

    private void runBenchmark(BenchCase c) {
        int v = c.v();
        int k = c.k();
        int blocksNeeded = v / k / (k - 1);
        FixBS filter = BibdFinder7Test.baseFilter(v, k);
        int[] multipliers = Combinatorics.multipliers(v);

        long t0 = System.nanoTime();
        List<int[]> firstBlocks = BibdFinder7Test.findFirstBlocks(v, k, filter, multipliers);
        long t1 = System.nanoTime();

        AtomicInteger rawCount = new AtomicInteger();
        Set<List<FixBS>> unique = ConcurrentHashMap.newKeySet();

        BibdFinder7Test.Tst consumer = (design, blockIdx) -> {
            if (blockIdx + 1 != blocksNeeded) {
                return false;
            }
            rawCount.incrementAndGet();
            addRefined(design, v, k, multipliers, unique);
            return true;
        };

        firstBlocks.parallelStream().forEach(init -> {
            int[][] design = new int[blocksNeeded][k];
            System.arraycopy(init, 0, design[0], 0, k);
            if (blocksNeeded == 1) {
                rawCount.incrementAndGet();
                addRefined(design, v, k, multipliers, unique);
            } else {
                BibdFinder7Test.State initial = BibdFinder7Test.State.forDesign(v, filter, design, k, 1);
                BibdFinder7Test.calcCycles(initial, 1, 2, 1, consumer);
            }
        });
        long t2 = System.nanoTime();

        System.out.printf(
                "v=%d, k=%d | firstBlocks=%d (%.2fs) | raw=%d | unique=%d | search=%.2fs | total=%.2fs%n",
                v, k,
                firstBlocks.size(), (t1 - t0) / 1e9,
                rawCount.get(), unique.size(),
                (t2 - t1) / 1e9, (t2 - t0) / 1e9
        );

        if (c.expectedUnique() >= 0) {
            assertEquals(c.expectedUnique(), unique.size(),
                    "Unique difference families mismatch for v=" + v + ", k=" + k);
        }
    }

    private void runOtherBenchmark(BenchCase c) {
        int v = c.v();
        int k = c.k();
        int rest = v % (k * (k - 1));
        if (rest != 0 && rest != (k - 1) * (k - 1)) {
            throw new IllegalArgumentException("Unsupported rest=" + rest + " for v=" + v + ", k=" + k);
        }
        int blocksNeeded = (v + k) / k / (k - 1);
        FixBS filter = BibdFinder7Test.baseFilter(v, k);
        int[] multipliers = Combinatorics.multipliers(v);

        long t0 = System.nanoTime();
        List<int[]> firstBlocks = new ArrayList<>();
        int[] buf = new int[k - 1];
        BibdFinder7Test.State init = BibdFinder7Test.State.forDesign(v, filter, new int[1][k - 1], k - 1, 0);
        BibdFinder7Test.calcFirstCycles(init, 1, 2, (design, idx) -> {
            int[] block = design[0];
            if (!BibdFinder7Test.isMinimalPrefix(block, idx, multipliers, v, buf)) {
                return true;
            }
            if (idx != k - 1) {
                return false;
            }
            FixBS restsK = new FixBS(k);
            FixBS restsK1 = new FixBS(k);
            for (int val : block) {
                restsK.set(val % k);
                restsK1.set(val % (k - 1));
            }
            if (rest == 0) {
                if (restsK.cardinality() != k - 1 && restsK1.cardinality() != k - 1) {
                    return true;
                }
            } else if (restsK1.cardinality() != k - 1) {
                return true;
            }
            firstBlocks.add(block.clone());
            return true;
        });
        long t1 = System.nanoTime();

        AtomicInteger rawCount = new AtomicInteger();
        Set<List<FixBS>> unique = ConcurrentHashMap.newKeySet();

        BibdFinder7Test.Tst consumer = (design, blockIdx) -> {
            if (blockIdx + 1 != blocksNeeded) {
                return false;
            }
            rawCount.incrementAndGet();
            addRefinedOther(design, v, k, multipliers, unique);
            return true;
        };

        firstBlocks.parallelStream().forEach(fst -> {
            int[][] design = new int[blocksNeeded][k];
            design[0] = fst.clone();
            BibdFinder7Test.State initial = BibdFinder7Test.State.forDesign(v, filter, design, k, 1);
            BibdFinder7Test.calcCycles(initial, 1, 2, 1, consumer);
        });
        long t2 = System.nanoTime();

        System.out.printf(
                "other v=%d, k=%d (rest=%d) | firstBlocks=%d (%.2fs) | raw=%d | unique=%d | search=%.2fs | total=%.2fs%n",
                v, k, rest,
                firstBlocks.size(), (t1 - t0) / 1e9,
                rawCount.get(), unique.size(),
                (t2 - t1) / 1e9, (t2 - t0) / 1e9
        );

        if (c.expectedUnique() >= 0) {
            assertEquals(c.expectedUnique(), unique.size(),
                    "Unique difference families mismatch for other v=" + v + ", k=" + k);
        }
    }

    private static void addRefined(int[][] bDes, int v, int k, int[] multipliers, Set<List<FixBS>> unique) {
        int pow = 1 << bDes.length;
        for (int i = 0; i < pow; i++) {
            int mask = i;
            int[][] des = IntStream.range(0, bDes.length).mapToObj(j -> {
                boolean keep = (mask & (1 << j)) == 0;
                int[] base = bDes[j];
                if (keep) {
                    return base;
                }
                int[] res = new int[k];
                res[1] = base[1];
                for (int idx = 2; idx < k; idx++) {
                    res[k - idx + 1] = base[1] + v - base[idx];
                }
                return res;
            }).toArray(int[][]::new);

            int[][] minimal = des;
            for (int m : multipliers) {
                int[][] mapped = Arrays.stream(des)
                        .map(arr -> BibdFinder7Test.minimalTuple(arr, m, v, k))
                        .toArray(int[][]::new);
                Arrays.sort(mapped, Comparator.comparingInt(arr -> arr[1]));
                if (BibdFinder7Test.compare(mapped, minimal) < 0) {
                    minimal = mapped;
                }
            }
            unique.add(Arrays.stream(minimal).map(arr -> FixBS.of(v, arr)).toList());
        }
    }

    private static void addRefinedOther(int[][] bDes, int v, int k, int[] multipliers, Set<List<FixBS>> unique) {
        int pow = 1 << (bDes.length - 1);
        for (int i = 0; i < pow; i++) {
            int mask = i;
            int[][] des = IntStream.range(0, bDes.length).mapToObj(j -> {
                boolean keep = j == 0 || (mask & (1 << (j - 1))) == 0;
                int[] base = bDes[j];
                if (keep) {
                    return base;
                }
                int[] res = new int[k];
                res[1] = base[1];
                for (int idx = 2; idx < k; idx++) {
                    res[k - idx + 1] = base[1] + v - base[idx];
                }
                return res;
            }).toArray(int[][]::new);

            int[][] minimal = des;
            for (int m : multipliers) {
                int[][] mapped = Arrays.stream(des)
                        .map(arr -> BibdFinder7Test.minimalTuple(arr, m, v, arr.length))
                        .toArray(int[][]::new);
                Arrays.sort(mapped, Comparator.comparingInt(arr -> arr[1]));
                if (BibdFinder7Test.compare(mapped, minimal) < 0) {
                    minimal = mapped;
                }
            }
            unique.add(Arrays.stream(minimal).map(arr -> FixBS.of(v, arr)).toList());
        }
    }
}
