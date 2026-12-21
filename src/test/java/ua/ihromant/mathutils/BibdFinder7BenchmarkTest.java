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
    public void bench145OtherSample() {
        runOtherSampleBenchmark(145, 6, 100);
    }

    @Test
    public void bench169Sample() {
        runSampleBenchmark(169, 7, 1000);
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
        List<int[]> firstBlocks = findOtherFirstBlocks(v, k, rest, filter, multipliers);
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

    private void runSampleBenchmark(int v, int k, int sampleSize) {
        int blocksNeeded = v / k / (k - 1);
        FixBS filter = BibdFinder7Test.baseFilter(v, k);
        int[] multipliers = Combinatorics.multipliers(v);

        long t0 = System.nanoTime();
        List<int[]> firstBlocks = BibdFinder7Test.findFirstBlocks(v, k, filter, multipliers);
        long t1 = System.nanoTime();

        List<int[]> sample = sampleFirstBlocks(firstBlocks, sampleSize);

        long t2 = System.nanoTime();
        AtomicInteger rawCount = new AtomicInteger();
        BibdFinder7Test.Tst consumer = (_, blockIdx) -> {
            if (blockIdx + 1 == blocksNeeded) {
                rawCount.incrementAndGet();
                return true;
            }
            return false;
        };

        sample.parallelStream().forEach(init -> {
            int[][] design = new int[blocksNeeded][k];
            System.arraycopy(init, 0, design[0], 0, k);
            if (blocksNeeded == 1) {
                rawCount.incrementAndGet();
            } else {
                BibdFinder7Test.State initial = BibdFinder7Test.State.forDesign(v, filter, design, k, 1);
                BibdFinder7Test.calcCycles(initial, 1, 2, 1, consumer);
            }
        });
        long t3 = System.nanoTime();

        double searchSec = (t3 - t2) / 1e9;
        double estFullSec = searchSec * firstBlocks.size() / sample.size();
        System.out.printf("v=%d, k=%d | firstBlocks=%d (%.2fs) | sample=%d | raw=%d | search=%.2fs | estFull=%.1fs (%.1f min)%n",
                v, k, firstBlocks.size(), (t1 - t0) / 1e9,
                sample.size(), rawCount.get(),
                searchSec, estFullSec, estFullSec / 60.0);
    }

    private void runOtherSampleBenchmark(int v, int k, int sampleSize) {
        int rest = v % (k * (k - 1));
        if (rest != 0 && rest != (k - 1) * (k - 1)) {
            throw new IllegalArgumentException("Unsupported rest=" + rest + " for v=" + v + ", k=" + k);
        }
        int blocksNeeded = (v + k) / k / (k - 1);
        FixBS filter = BibdFinder7Test.baseFilter(v, k);
        int[] multipliers = Combinatorics.multipliers(v);

        long t0 = System.nanoTime();
        List<int[]> firstBlocks = findOtherFirstBlocks(v, k, rest, filter, multipliers);
        long t1 = System.nanoTime();

        List<int[]> sample = sampleFirstBlocks(firstBlocks, sampleSize);

        long t2 = System.nanoTime();
        AtomicInteger rawCount = new AtomicInteger();
        BibdFinder7Test.Tst consumer = (_, blockIdx) -> {
            if (blockIdx + 1 == blocksNeeded) {
                rawCount.incrementAndGet();
                return true;
            }
            return false;
        };

        sample.parallelStream().forEach(fst -> {
            int[][] design = new int[blocksNeeded][k];
            design[0] = fst.clone();
            BibdFinder7Test.State initial = BibdFinder7Test.State.forDesign(v, filter, design, k, 1);
            BibdFinder7Test.calcCycles(initial, 1, 2, 1, consumer);
        });
        long t3 = System.nanoTime();

        double searchSec = (t3 - t2) / 1e9;
        double estFullSec = searchSec * firstBlocks.size() / sample.size();
        System.out.printf("other v=%d, k=%d (rest=%d) | firstBlocks=%d (%.2fs) | sample=%d | raw=%d | search=%.2fs | estFull=%.1fs (%.1f min)%n",
                v, k, rest, firstBlocks.size(), (t1 - t0) / 1e9,
                sample.size(), rawCount.get(),
                searchSec, estFullSec, estFullSec / 60.0);
    }

    private static List<int[]> sampleFirstBlocks(List<int[]> firstBlocks, int sampleSize) {
        int n = Math.min(sampleSize, firstBlocks.size());
        List<int[]> pool = new ArrayList<>(firstBlocks);
        Random rnd = new Random(42);
        List<int[]> sample = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            int j = i + rnd.nextInt(pool.size() - i);
            int[] picked = pool.get(j);
            pool.set(j, pool.get(i));
            sample.add(picked);
        }
        return sample;
    }

    private static List<int[]> findOtherFirstBlocks(int v, int k, int rest, FixBS filter, int[] multipliers) {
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
        return firstBlocks;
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

    @Test
    public void benchMultiOrbitV2() {
        run39WithFullBlock();
        run64Merged16();
    }

    private void run39WithFullBlock() {
        int v = 39;
        FixBS filter = new FixBS(v);
        filter.set(13);
        filter.set(26);
        int[][] design = new int[5][];
        design[0] = new int[]{0, 3, 9, 27}; // unique (13,4,1) DS in 3*Z_39
        for (int i = 1; i < 5; i++) {
            design[i] = new int[3];
        }
        long t0 = System.nanoTime();
        AtomicInteger raw = new AtomicInteger();
        BibdFinder7Test.State initial = BibdFinder7Test.State.forDesign(v, filter, design, 4, 1);
        BibdFinder7Test.calcCycles(initial, 1, 2, 1, (des, blockIdx) -> {
            if (!hasAllResidues(des[blockIdx], 3)) {
                return true;
            }
            if (blockIdx + 1 != 5) {
                return false;
            }
            if (raw.incrementAndGet() <= 3) {
                System.out.println("  v=39 found: " + Arrays.deepToString(des));
            }
            return true;
        });
        System.out.printf("v=39, k=4 (39+3*4+1=52) | raw=%d | time=%.2fs%n",
                raw.get(), (System.nanoTime() - t0) / 1e9);
    }

    private void run64Merged16() {
        int v = 64;
        FixBS filter = new FixBS(v);
        filter.set(16);
        filter.set(32);
        filter.set(48);
        int[] mul = Combinatorics.multipliers(v);
        long t0 = System.nanoTime();
        List<int[]> firstBlocks = new ArrayList<>();
        int[] buf = new int[4];
        BibdFinder7Test.State init = BibdFinder7Test.State.forDesign(v, filter, new int[1][4], 4, 0);
        BibdFinder7Test.calcFirstCycles(init, 1, 2, (des, idx) -> {
            int[] block = des[0];
            if (!BibdFinder7Test.isMinimalPrefix(block, idx, mul, v, buf)) {
                return true;
            }
            if (idx != 4) {
                return false;
            }
            if (hasAllResidues(block, 16)) {
                firstBlocks.add(block.clone());
            }
            return true;
        });
        long t1 = System.nanoTime();
        AtomicInteger raw = new AtomicInteger();
        AtomicInteger valid = new AtomicInteger();
        firstBlocks.parallelStream().forEach(fst -> {
            int[][] design = new int[5][4];
            System.arraycopy(fst, 0, design[0], 0, 4);
            BibdFinder7Test.State initial = BibdFinder7Test.State.forDesign(v, filter, design, 4, 1);
            BibdFinder7Test.calcCycles(initial, 1, 2, 1, (des, blockIdx) -> {
                if (!hasAllResidues(des[blockIdx], 16)) {
                    return true;
                }
                if (blockIdx + 1 != 5) {
                    return false;
                }
                raw.incrementAndGet();
                if (canPartitionMod16(des) && valid.incrementAndGet() <= 3) {
                    System.out.println("  v=64 merged found: " + Arrays.deepToString(des));
                }
                return true;
            });
        });
        long t2 = System.nanoTime();
        System.out.printf("v=64, k=5 (64+16+4+1=85) | firstBlocks=%d (%.2fs) | raw=%d | valid=%d | search=%.2fs%n",
                firstBlocks.size(), (t1 - t0) / 1e9, raw.get(), valid.get(), (t2 - t1) / 1e9);
    }

    private static boolean canPartitionMod16(int[][] des) {
        int[] masks = new int[5];
        boolean[] isMod4 = new boolean[5];
        for (int i = 0; i < 5; i++) {
            isMod4[i] = hasAllResidues(des[i], 4);
            int m = 0;
            for (int x : des[i]) {
                m |= 1 << (x & 15);
            }
            masks[i] = m;
        }
        for (int skip = 0; skip < 5; skip++) {
            if (!isMod4[skip]) {
                continue;
            }
            int[] rem = new int[4];
            int p = 0;
            for (int i = 0; i < 5; i++) {
                if (i != skip) {
                    rem[p++] = masks[i];
                }
            }
            if (tile16(rem, 1, rem[0])) {
                return true;
            }
        }
        return false;
    }

    private static boolean tile16(int[] rem, int idx, int used) {
        if (idx == 4) {
            return used == 0xFFFF;
        }
        int base = rem[idx];
        for (int s = 0; s < 16; s++) {
            int shifted = ((base << s) | (base >>> (16 - s))) & 0xFFFF;
            if ((used & shifted) == 0 && tile16(rem, idx + 1, used | shifted)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasAllResidues(int[] block, int mod) {
        int mask = 0;
        for (int val : block) {
            int bit = 1 << (val % mod);
            if ((mask & bit) != 0) {
                return false;
            }
            mask |= bit;
        }
        return true;
    }
}
