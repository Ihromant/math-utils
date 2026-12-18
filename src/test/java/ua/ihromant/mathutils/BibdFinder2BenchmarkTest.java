package ua.ihromant.mathutils;

import org.junit.jupiter.api.Test;
import ua.ihromant.mathutils.group.CyclicProduct;
import ua.ihromant.mathutils.group.Group;
import ua.ihromant.mathutils.group.SubGroup;
import ua.ihromant.mathutils.util.FixBS;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class BibdFinder2BenchmarkTest {

    private record BenchCase(Group group, int k, int expectedUnique) {}

    private static final List<BenchCase> FAST_CASES = List.of(
            new BenchCase(new CyclicProduct(5, 5), 3, 3),
            new BenchCase(new CyclicProduct(5, 5), 4, 1),
            new BenchCase(new CyclicProduct(3, 3, 5), 5, 1),
            new BenchCase(new CyclicProduct(7, 7), 4, 12)
    );

    @Test
    public void benchFast() {
        for (BenchCase c : FAST_CASES) {
            runBenchmark(c);
        }
    }

    @Test
    public void bench49k3() {
        runBenchmark(new BenchCase(new CyclicProduct(7, 7), 3, 3862));
    }

    @Test
    public void bench81() {
        runBenchmark(new BenchCase(new CyclicProduct(3, 3, 9), 5, 0));
        runBenchmark(new BenchCase(new CyclicProduct(9, 9), 5, 14));
        runBenchmark(new BenchCase(new CyclicProduct(3, 27), 5, 72));
    }

    @Test
    public void bench121() {
        runBenchmark(new BenchCase(new CyclicProduct(11, 11), 6, 20));
    }

    private void runBenchmark(BenchCase c) {
        Group group = c.group();
        int k = c.k();
        int v = group.order();
        int blocksNeeded = v / k / (k - 1);
        FixBS filter = baseFilter(group, k);
        Group table = group.asTable();
        int[][] auths = group.auth();

        long t0 = System.nanoTime();
        List<int[]> firstBlocks = findFirstBlocks(table, k, filter, auths);
        long t1 = System.nanoTime();

        List<int[][]> rawDesigns = Collections.synchronizedList(new ArrayList<>());
        firstBlocks.parallelStream().forEach(init -> {
            int[][] design = new int[blocksNeeded][k];
            System.arraycopy(init, 0, design[0], 0, k);
            State initial = State.forDesign(table, filter, design, k, 1);
            calcCycles(table, v, initial, st -> rawDesigns.add(st.curr.design));
        });
        long t2 = System.nanoTime();

        long uniqueCount = rawDesigns.parallelStream()
                .filter(des -> isCanonical(des, auths, table))
                .count();
        long t3 = System.nanoTime();

        System.out.printf("%s (v=%d, k=%d) | firstBlocks=%d (%.2fs) | raw=%d | unique=%d | search=%.2fs | filter=%.2fs%n",
                group.name(), v, k,
                firstBlocks.size(), (t1 - t0) / 1e9,
                rawDesigns.size(), uniqueCount,
                (t2 - t1) / 1e9, (t3 - t2) / 1e9);

        if (c.expectedUnique() >= 0) {
            assertEquals(c.expectedUnique(), uniqueCount,
                    "Unique count mismatch for " + group.name() + ", k=" + k);
        }
    }

    private static List<int[]> findFirstBlocks(Group table, int k, FixBS filter, int[][] auths) {
        List<int[]> res = new ArrayList<>();
        int[] mapped = new int[k];
        int[] shifted = new int[k];
        State initial = State.forDesign(table, filter, new int[1][k], k, 0);
        if (isMinimalPrefix(initial.curr.curr(), 2, auths, table, mapped, shifted)) {
            calcFirst(table, table.order(), initial, auths, mapped, shifted, res);
        }
        return res;
    }

    private static void calcFirst(Group table, int v, State state, int[][] auths,
                                  int[] mapped, int[] shifted, List<int[]> out) {
        FixBS whiteList = state.whiteList();
        int nextIdx = state.curr.idx + 1;
        for (int el = whiteList.nextSetBit(state.curr.lastVal()); el >= 0; el = whiteList.nextSetBit(el + 1)) {
            State next = state.acceptElem(table, el, v, st -> {
                int[] block = st.curr.design[0];
                if (isMinimalPrefix(block, block.length, auths, table, mapped, shifted)) {
                    out.add(block);
                }
            });
            if (next != null && isMinimalPrefix(next.curr.curr(), nextIdx, auths, table, mapped, shifted)) {
                calcFirst(table, v, next, auths, mapped, shifted, out);
            }
        }
    }

    private static boolean isMinimalPrefix(int[] block, int len, int[][] auths, Group table,
                                           int[] mapped, int[] shifted) {
        for (int[] auth : auths) {
            for (int i = 0; i < len; i++) {
                mapped[i] = auth[block[i]];
            }
            for (int s = 0; s < len; s++) {
                int inv = table.inv(mapped[s]);
                for (int i = 0; i < len; i++) {
                    int val = table.op(inv, mapped[i]);
                    int j = i;
                    while (j > 0 && shifted[j - 1] > val) {
                        shifted[j] = shifted[j - 1];
                        j--;
                    }
                    shifted[j] = val;
                }
                for (int t = 1; t < len; t++) {
                    int d = shifted[t];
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

    private static boolean isCanonical(int[][] des, int[][] auths, Group gr) {
        for (int[] auth : auths) {
            int[][] mapped = Arrays.stream(des)
                    .map(arr -> minimalTuple(arr, auth, gr))
                    .toArray(int[][]::new);
            Arrays.sort(mapped, Comparator.comparingInt(arr -> arr[1]));
            if (bigger(des, mapped, des.length - 1)) {
                return false;
            }
        }
        return true;
    }

    private static boolean bigger(int[][] design, int[][] candidate, int blockIdx) {
        int i = 0;
        int cmp;
        do {
            cmp = compare(candidate[i], design[i]);
        } while (cmp == 0 && i++ < blockIdx);
        return cmp < 0;
    }

    private static int compare(int[] fst, int[] snd) {
        for (int i = 1; i < fst.length; i++) {
            int dff = fst[i] - snd[i];
            if (dff != 0) {
                return dff;
            }
        }
        return 0;
    }

    private static int[] minimalTuple(int[] tuple, int[] auth, Group gr) {
        int v = gr.order() + 1;
        FixBS base = FixBS.of(v);
        for (int val : tuple) {
            base.set(auth[val]);
        }
        FixBS min = base;
        for (int val = base.nextSetBit(0); val >= 0; val = base.nextSetBit(val + 1)) {
            FixBS cnd = new FixBS(v);
            int inv = gr.inv(val);
            for (int oVal = base.nextSetBit(0); oVal >= 0; oVal = base.nextSetBit(oVal + 1)) {
                cnd.set(gr.op(inv, oVal));
            }
            if (cnd.compareTo(min) < 0) {
                min = cnd;
            }
        }
        return min.toArray();
    }

    // --- Baseline search methods copied verbatim from BibdFinder2CyclicTest ---

    private record Design(int[][] design, int idx, int blockIdx) {

        private Design simpleAdd(int el) {
            int[][] cloned = design.clone();
            int[] last = cloned[blockIdx].clone();
            last[idx] = el;
            cloned[blockIdx] = last;
            return new Design(cloned, idx + 1, blockIdx);
        }

        private int[] curr() {
            return design[blockIdx];
        }

        private boolean tupleFinished() {
            return idx == design[blockIdx].length;
        }

        private boolean lastBlock() {
            return blockIdx + 1 == design.length;
        }

        private int lastVal() {
            return design[blockIdx][idx - 1];
        }

        @Override
        public String toString() {
            return "(" + Arrays.deepToString(design) + ", " + idx + ", " + blockIdx + ")";
        }
    }

    private record State(Design curr, FixBS filter, FixBS whiteList) {
        private static State forDesign(Group group, FixBS baseFilter, int[][] baseDesign, int k, int blockIdx) {
            int v = group.order();
            int[][] nextDesign = baseDesign.clone();
            nextDesign[blockIdx] = new int[k];
            FixBS filter = baseFilter.copy();
            for (int bi = 0; bi < blockIdx; bi++) {
                int[] block = baseDesign[bi];
                for (int i = 0; i < k; i++) {
                    int f = block[i];
                    for (int j = i + 1; j < k; j++) {
                        int s = block[j];
                        filter.set(group.op(f, group.inv(s)));
                        filter.set(group.op(s, group.inv(f)));
                    }
                }
            }
            FixBS whiteList = filter.copy();
            whiteList.flip(1, v);
            Design curr = new Design(nextDesign, 1, blockIdx);
            State state = new State(curr, filter, whiteList);
            return state.acceptElem(group, whiteList.nextSetBit(0), v, st -> {});
        }

        private State acceptElem(Group group, int el, int v, Consumer<State> cons) {
            Design nextCurr = curr.simpleAdd(el);
            boolean tupleFinished = nextCurr.tupleFinished();
            FixBS newFilter = filter.copy();
            FixBS newWhiteList = whiteList.copy();
            int[] nextTuple = nextCurr.curr();
            int idx = curr.idx;
            int invEl = group.inv(el);
            for (int i = 0; i < idx; i++) {
                int val = nextTuple[i];
                int diff = group.op(el, group.inv(val));
                int outDiff = group.op(val, invEl);
                newFilter.set(diff);
                newFilter.set(outDiff);
                if (tupleFinished) {
                    continue;
                }
                for (int rt : group.squareRoots(diff)) {
                    newWhiteList.clear(group.op(val, rt));
                }
                for (int rt : group.squareRoots(outDiff)) {
                    newWhiteList.clear(group.op(el, rt));
                }
                for (int j = 0; j <= idx; j++) {
                    int nv = nextTuple[j];
                    newWhiteList.clear(group.op(nv, diff));
                    newWhiteList.clear(group.op(nv, outDiff));
                }
            }
            State result = new State(nextCurr, newFilter, newWhiteList);
            if (tupleFinished) {
                if (nextCurr.lastBlock()) {
                    cons.accept(result);
                    return null;
                }
                result = result.initiateNextTuple(newFilter, v)
                        .acceptElem(group, newFilter.nextClearBit(1), v, st -> {});
            } else {
                for (int diff = newFilter.nextSetBit(0); diff >= 0; diff = newFilter.nextSetBit(diff + 1)) {
                    newWhiteList.clear(group.op(el, diff));
                }
            }
            return result;
        }

        private State initiateNextTuple(FixBS filter, int v) {
            FixBS nextWhiteList = filter.copy();
            nextWhiteList.flip(1, v);
            return new State(new Design(curr.design, 1, curr.blockIdx + 1), filter, nextWhiteList);
        }
    }

    private static void calcCycles(Group group, int v, State state, Consumer<State> sink) {
        FixBS whiteList = state.whiteList();
        for (int idx = whiteList.nextSetBit(state.curr.lastVal()); idx >= 0; idx = whiteList.nextSetBit(idx + 1)) {
            State next = state.acceptElem(group, idx, v, sink);
            if (next != null) {
                calcCycles(group, v, next, sink);
            }
        }
    }

    private static FixBS baseFilter(Group gr, int k) {
        int v = gr.order();
        FixBS filter = new FixBS(v);
        int rest = v % (k * (k - 1));
        if (rest == k) {
            for (int i = 1; i < v; i++) {
                int ord = gr.order(i);
                if (ord != 1 && k % ord == 0) {
                    filter.set(i);
                }
            }
            if (filter.cardinality() != k - 1) {
                SubGroup sg = gr.subGroups().stream().filter(g -> g.order() == k).findFirst().orElseThrow();
                filter.clear();
                filter.or(sg.elems());
                filter.clear(0);
            }
        }
        if (rest == (k - 1)) {
            for (int i = 1; i < v; i++) {
                int ord = gr.order(i);
                if (ord != 1 && (k - 1) % ord == 0) {
                    filter.set(i);
                }
            }
            if (filter.cardinality() != k - 2) {
                SubGroup sg = gr.subGroups().stream().filter(g -> g.order() == k - 1).findFirst().orElseThrow();
                filter.clear();
                filter.or(sg.elems());
                filter.clear(0);
            }
        }
        return filter;
    }
}
