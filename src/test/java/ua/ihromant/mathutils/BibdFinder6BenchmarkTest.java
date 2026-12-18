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

public class BibdFinder6BenchmarkTest {

    private record BenchCase(int v, int k, int expectedUnique) {}

    private static final List<BenchCase> FAST_CASES = List.of(
            new BenchCase(91, 7, 2),
            new BenchCase(91, 6, 4),
            new BenchCase(85, 5, 170),
            new BenchCase(81, 5, 528),
            new BenchCase(64, 4, 12048),
            new BenchCase(61, 4, 18132)
    );

    @Test
    public void benchFast() {
        for (BenchCase c : FAST_CASES) {
            runBenchmark(c);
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
    public void bench169Winner() {
        int v = 169;
        int k = 7;
        int blocksNeeded = (v - 1) / (k * (k - 1));
        FixBS filter = new FixBS(v);
        filter.set(0);

        int[] winner = {0, 1, 3, 11, 48, 65, 83};
        long t0 = System.nanoTime();
        AtomicInteger rawCount = new AtomicInteger();
        Tst consumer = (design, blockIdx) -> {
            if (blockIdx + 1 == blocksNeeded) {
                rawCount.incrementAndGet();
                System.out.println(Arrays.deepToString(design));
                return true;
            }
            return false;
        };

        int[][] design = new int[blocksNeeded][k];
        System.arraycopy(winner, 0, design[0], 0, k);
        State initial = State.forDesign(v, filter, design, k, 1);
        calcCycles(initial, 1, 2, 1, consumer);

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
        List<int[]> firstBlocks = findFirstBlocks(v, k, filter, multipliers);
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
        Tst consumer = (design, blockIdx) -> {
            if (blockIdx + 1 == blocksNeeded) {
                rawCount.incrementAndGet();
                return true;
            }
            return false;
        };

        sample.parallelStream().forEach(init -> {
            int[][] design = new int[blocksNeeded][k];
            System.arraycopy(init, 0, design[0], 0, k);
            State initial = State.forDesign(v, filter, design, k, 1);
            calcCycles(initial, 1, 2, 1, consumer);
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
        FixBS filter = baseFilter(v, k);
        int[] multipliers = Combinatorics.multipliers(v);

        long t0 = System.nanoTime();
        List<int[]> firstBlocks = findFirstBlocks(v, k, filter, multipliers);
        long t1 = System.nanoTime();

        AtomicInteger rawCount = new AtomicInteger();
        Set<List<FixBS>> unique = ConcurrentHashMap.newKeySet();

        Tst consumer = (design, blockIdx) -> {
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
            State initial = State.forDesign(v, filter, design, k, 1);
            calcCycles(initial, 1, 2, 1, consumer);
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

    private static List<int[]> findFirstBlocks(int v, int k, FixBS filter, int[] mul) {
        List<int[]> res = new ArrayList<>();
        int[] buf = new int[k];
        State base = State.forDesign(v, filter, new int[1][k], k, 0);
        calcFirstCycles(base, 1, 2, (design, idx) -> {
            int[] block = design[0];
            if (!isMinimalPrefix(block, idx, mul, v, buf)) {
                return true;
            }
            if (idx != k) {
                return false;
            }
            res.add(block.clone());
            return true;
        });
        return res;
    }

    private static boolean isMinimalPrefix(int[] block, int len, int[] mul, int v, int[] mapped) {
        for (int m : mul) {
            for (int i = 0; i < len; i++) {
                int val = (block[i] * m) % v;
                int j = i;
                while (j > 0 && mapped[j - 1] > val) {
                    mapped[j] = mapped[j - 1];
                    j--;
                }
                mapped[j] = val;
            }
            for (int s = 0; s < len; s++) {
                int baseVal = mapped[s];
                for (int t = 1; t < len; t++) {
                    int p = s + t;
                    if (p >= len) {
                        p -= len;
                    }
                    int d = mapped[p] - baseVal;
                    if (d < 0) {
                        d += v;
                    }
                    int b = block[t];
                    if (d != b) {
                        if (d < b) {
                            return false;
                        }
                        break;
                    }
                }
            }
        }
        return true;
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
                        .map(arr -> minimalTuple(arr, m, v, k))
                        .toArray(int[][]::new);
                Arrays.sort(mapped, Comparator.comparingInt(arr -> arr[1]));
                if (compare(mapped, minimal) < 0) {
                    minimal = mapped;
                }
            }
            unique.add(Arrays.stream(minimal).map(arr -> FixBS.of(v, arr)).toList());
        }
    }

    // --- Baseline search methods copied verbatim from BibdFinder6Test ---

    @FunctionalInterface
    private interface Tst {
        boolean test(int[][] design, int idx);
    }

    private record State(int v, int k, int[][] design, FixBS[] filters, FixBS[] blackLists) {
        private static State forDesign(int v, FixBS baseFilter, int[][] baseDesign, int k, int blockIdx) {
            int maxDepth = baseDesign.length * k + 1;
            FixBS[] filters = new FixBS[maxDepth];
            FixBS[] blackLists = new FixBS[maxDepth];
            for (int i = 0; i < maxDepth; i++) {
                filters[i] = new FixBS(v);
                blackLists[i] = new FixBS(v);
            }
            filters[0].copyFrom(baseFilter);
            for (int bi = 0; bi < blockIdx; bi++) {
                int[] block = baseDesign[bi];
                for (int i = 0; i < k; i++) {
                    int f = block[i];
                    for (int j = i + 1; j < k; j++) {
                        int s = block[j];
                        filters[0].set(v + f - s);
                        filters[0].set(s - f);
                    }
                }
            }
            blackLists[0].copyFrom(filters[0]);
            State state = new State(v, k, baseDesign, filters, blackLists);
            state.acceptElem(0, blockIdx, filters[0].nextClearBit(1), 1);
            return state;
        }

        private void acceptElem(int depth, int blockIdx, int el, int idx) {
            int[] block = design[blockIdx];
            block[idx] = el;
            FixBS newFilter = filters[depth + 1];
            FixBS newBlackList = blackLists[depth + 1];
            newFilter.copyFrom(filters[depth]);
            newBlackList.copyFrom(blackLists[depth]);
            int invEl = v - el;
            for (int i = 0; i < idx; i++) {
                int val = block[i];
                int diff = el - val;
                int outDiff = invEl + val;
                newFilter.set(diff);
                newFilter.set(outDiff);
                if ((outDiff & 1) == 0) {
                    int mid = el + (outDiff >>> 1);
                    if (mid < v) {
                        newBlackList.set(mid);
                    }
                }
                for (int j = i; j < idx; j++) {
                    int pos = block[j] + outDiff;
                    if (pos >= v) {
                        break;
                    }
                    newBlackList.set(pos);
                }
            }
            newBlackList.or_shifted(newFilter, el);
        }

        private void acceptLast(int depth, int blockIdx, int el, int idx) {
            int[] block = design[blockIdx];
            FixBS newFilter = filters[depth + 1];
            newFilter.copyFrom(filters[depth]);
            int invEl = v - el;
            for (int i = 0; i < idx; i++) {
                int val = block[i];
                int diff = el - val;
                int outDiff = invEl + val;
                newFilter.set(diff);
                newFilter.set(outDiff);
            }
            blackLists[depth + 1].copyFrom(newFilter);
        }
    }

    private static void calcCycles(State state, int depth, int idx, int blockIdx, Tst sink) {
        int v = state.v;
        int k = state.k;
        FixBS filter = state.filters[depth];
        FixBS blackList = state.blackLists[depth];
        int[] currBlock = state.design[blockIdx];
        int nextVal = currBlock[idx - 1] + 1;
        boolean first = idx == 2;
        int midCnt = k - idx - 1;
        boolean last = midCnt == 0;
        int from = 0;
        int minMidSpace = 0;
        while (--midCnt >= 0) {
            from = filter.nextClearBit(from + 1);
            minMidSpace = minMidSpace + from;
        }
        int max;
        if (first) {
            max = (v + nextVal - minMidSpace) / 2;
        } else if (last) {
            max = v - currBlock[2] + currBlock[1];
        } else {
            int lastEl = blackList.previousClearBit(v - currBlock[2] + currBlock[1] - 1);
            int topEl = lastEl;
            for (int r = k - idx - 1; r > 0 && topEl >= nextVal; r--) {
                topEl = blackList.previousClearBit(topEl - 1);
            }
            max = Math.min(topEl, lastEl - minMidSpace) + 1;
        }
        for (int el = blackList.nextClearBit(nextVal); el >= 0 && el < max; el = blackList.nextClearBit(el + 1)) {
            if (last) {
                currBlock[idx] = el;
                if (sink.test(state.design, blockIdx)) {
                    continue;
                }
                state.acceptLast(depth, blockIdx, el, idx);
                int fst = state.filters[depth + 1].nextClearBit(1);
                state.acceptElem(depth + 1, blockIdx + 1, fst, 1);
                calcCycles(state, depth + 2, 2, blockIdx + 1, sink);
            } else {
                int limit = first ? v - el + currBlock[1] : v - currBlock[2] + currBlock[1];
                if (!blackList.hasClearOutsideOrShifted(filter, el, el + 1, limit, k - idx - 1)) {
                    continue;
                }
                state.acceptElem(depth, blockIdx, el, idx);
                calcCycles(state, depth + 1, idx + 1, blockIdx, sink);
            }
        }
    }

    private static void calcFirstCycles(State state, int depth, int idx, Tst sink) {
        int v = state.v;
        int k = state.k;
        FixBS filter = state.filters[depth];
        FixBS blackList = state.blackLists[depth];
        int[] currBlock = state.design[0];
        int nextVal = currBlock[idx - 1] + 1;
        boolean first = idx == 2;
        int midCnt = k - idx - 1;
        int from = 0;
        int minMidSpace = 0;
        while (--midCnt >= 0) {
            from = filter.nextClearBit(from + 1);
            minMidSpace = minMidSpace + from;
        }
        int max = first ? (v + nextVal - minMidSpace) / 2 : v - currBlock[2] + currBlock[1] - minMidSpace;
        for (int el = blackList.nextClearBit(nextVal); el >= 0 && el < max; el = blackList.nextClearBit(el + 1)) {
            state.acceptElem(depth, 0, el, idx);
            int nIdx = idx + 1;
            if (sink.test(state.design, nIdx)) {
                continue;
            }
            calcFirstCycles(state, depth + 1, nIdx, sink);
        }
    }

    private static FixBS baseFilter(int v, int k) {
        FixBS filter = new FixBS(v);
        int rest = v % (k * (k - 1));
        if (rest == k) {
            for (int i = 1; i < v; i++) {
                if (i * k % v == 0) {
                    filter.set(i);
                }
            }
        }
        if (rest == k - 1) {
            for (int i = 1; i < v; i++) {
                if (i * (k - 1) % v == 0) {
                    filter.set(i);
                }
            }
        }
        if (rest == 0) {
            for (int i = 1; i < v; i++) {
                if (i * k % v == 0 || i * (k - 1) % v == 0) {
                    filter.set(i);
                }
            }
        }
        if (rest == (k - 1) * (k - 1)) {
            for (int i = 1; i < v; i++) {
                if (i * (k - 1) % v == 0) {
                    filter.set(i);
                }
            }
        }
        return filter;
    }

    private static int compare(int[][] design, int[][] candidate) {
        for (int i = 0; i < design.length; i++) {
            int cmp = Combinatorics.compareArr(design[i], candidate[i]);
            if (cmp != 0) {
                return cmp;
            }
        }
        return 0;
    }

    private static int[] minimalTuple(int[] tuple, int multiplier, int v, int len) {
        FixBS base = new FixBS(v);
        for (int i = 0; i < len; i++) {
            base.set((tuple[i] * multiplier) % v);
        }
        FixBS min = base;
        for (int val = base.nextSetBit(0); val >= 0; val = base.nextSetBit(val + 1)) {
            FixBS cnd = new FixBS(v);
            for (int oVal = base.nextSetBit(0); oVal >= 0; oVal = base.nextSetBit(oVal + 1)) {
                int diff = oVal - val;
                cnd.set(diff < 0 ? v + diff : diff);
            }
            if (cnd.compareTo(min) < 0) {
                min = cnd;
            }
        }
        return min.toArray();
    }
}
