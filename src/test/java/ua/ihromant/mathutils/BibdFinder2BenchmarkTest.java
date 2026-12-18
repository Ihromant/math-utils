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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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

    //@Test
    public void bench169() {
        runBenchmark(new BenchCase(new CyclicProduct(13, 13), 7, 7));
    }

    @Test
    public void bench169Sample() {
        runSampleBenchmark(new CyclicProduct(13, 13), 7, 1000);
    }

    private void runSampleBenchmark(Group group, int k, int sampleSize) {
        int v = group.order();
        int blocksNeeded = v / k / (k - 1);
        Group table = group.asTable();
        GroupTables gt = GroupTables.of(table, k);
        int[][] auths = group.auth();
        List<ShortBlockOrbit> orbits = shortBlockOrbits(table, k, auths);

        record Task(FixBS filter, int[] init) {}
        long t0 = System.nanoTime();
        List<Task> allTasks = new ArrayList<>();
        for (ShortBlockOrbit orbit : orbits) {
            for (int[] init : findFirstBlocks(gt, k, orbit.filter(), orbit.stabAuths())) {
                allTasks.add(new Task(orbit.filter(), init));
            }
        }
        long t1 = System.nanoTime();

        List<Task> sample = new ArrayList<>(allTasks);
        Collections.shuffle(sample, new java.util.Random(42));
        if (sample.size() > sampleSize) {
            sample = sample.subList(0, sampleSize);
        }

        List<int[][]> rawDesigns = Collections.synchronizedList(new ArrayList<>());
        sample.parallelStream().forEach(task -> {
            int[][] design = new int[blocksNeeded][k];
            System.arraycopy(task.init(), 0, design[0], 0, k);
            State initial = State.forDesign(gt, task.filter(), design, k, 1);
            calcCycles(initial, 1, 2, 1, rawDesigns::add);
        });
        long t2 = System.nanoTime();

        double searchSec = (t2 - t1) / 1e9;
        double estFullSec = searchSec * allTasks.size() / sample.size();
        System.out.printf("%s (v=%d, k=%d, orbits=%d) | firstBlocks=%d (%.2fs) | sample=%d | raw=%d | search=%.2fs | estFull=%.1fs (%.1f min)%n",
                group.name(), v, k, orbits.size(),
                allTasks.size(), (t1 - t0) / 1e9,
                sample.size(), rawDesigns.size(),
                searchSec, estFullSec, estFullSec / 60.0);
    }

    private static int[] buildShortBlock(FixBS filter, int v, int k, int rest) {
        int[] sb = new int[k];
        int pos = 1;
        for (int x = filter.nextSetBit(1); x >= 0; x = filter.nextSetBit(x + 1)) {
            sb[pos++] = x;
        }
        if (rest == k - 1) {
            sb[pos] = v;
        }
        return sb;
    }

    private static List<int[][]> collectCanonicalMirrors(int[][] bDes, int[][] auths, Group table, GroupTables gt) {
        int n = bDes.length;
        int pow = 1 << (n - 1);
        List<int[][]> out = new ArrayList<>();
        for (int mask = 0; mask < pow; mask++) {
            int[][] des = new int[n][];
            des[0] = bDes[0];
            for (int j = 1; j < n; j++) {
                des[j] = (mask & (1 << (j - 1))) == 0 ? bDes[j] : mirrorBlock(bDes[j], gt);
            }
            if (isCanonical(des, auths, table)) {
                out.add(des);
            }
        }
        return out;
    }

    @Test
    public void bench125() {
        runBenchmark(new BenchCase(new CyclicProduct(5, 25), 6, 32));
        runBenchmark(new BenchCase(new CyclicProduct(5, 5, 5), 6, 8));
    }

    @Test
    public void bench126() {
        runBenchmark(new BenchCase(new CyclicProduct(2, 3, 3, 7), 6, 24));
    }

    @Test
    public void bench175Sample() {
        runSampleBenchmark(new CyclicProduct(5, 5, 7), 7, 1000);
    }

    //@Test
    public void bench175() {
        runBenchmark(new BenchCase(new CyclicProduct(5, 5, 7), 7, 3));
    }

    private record GroupTables(int v, int[][] op, int[] inv, int[][] sqRoots, FixBS[][] mirrorMask) {
        private static GroupTables of(Group table, int k) {
            if (!table.isCommutative()) {
                throw new IllegalArgumentException("Group must be commutative: " + table.name());
            }
            int v = table.order();
            int rest = v % (k * (k - 1));
            if (rest != 1 && rest != k && rest != k - 1) {
                throw new IllegalArgumentException("Unsupported residue v mod k(k-1) = " + rest
                        + " for " + table.name() + ", k=" + k);
            }
            int[][] op = new int[v][v];
            int[] inv = new int[v];
            int[][] sqRoots = new int[v][];
            for (int i = 0; i < v; i++) {
                inv[i] = table.inv(i);
                sqRoots[i] = table.squareRoots(i);
                for (int j = 0; j < v; j++) {
                    op[i][j] = table.op(i, j);
                }
            }
            FixBS[][] mirrorMask = new FixBS[v][v];
            for (int b1 = 1; b1 < v; b1++) {
                FixBS acc = new FixBS(v);
                int[] opB1 = op[b1];
                for (int el = b1 + 1; el < v; el++) {
                    mirrorMask[b1][el] = acc.copy();
                    acc.set(opB1[inv[el]]);
                }
            }
            return new GroupTables(v, op, inv, sqRoots, mirrorMask);
        }
    }

    private record ShortBlockOrbit(FixBS filter, int[][] stabAuths) {}

    private static List<ShortBlockOrbit> shortBlockOrbits(Group table, int k, int[][] auths) {
        int v = table.order();
        int rest = v % (k * (k - 1));
        if (rest == 1) {
            return List.of(new ShortBlockOrbit(new FixBS(v), auths));
        }
        List<FixBS> subs = table.subGroups().stream()
                .filter(g -> g.order() == rest)
                .map(SubGroup::elems)
                .toList();
        Set<FixBS> seen = new HashSet<>();
        List<ShortBlockOrbit> orbits = new ArrayList<>();
        for (FixBS sub : subs) {
            if (seen.contains(sub)) {
                continue;
            }
            List<int[]> stab = new ArrayList<>();
            for (int[] auth : auths) {
                FixBS img = new FixBS(v);
                for (int x = sub.nextSetBit(0); x >= 0; x = sub.nextSetBit(x + 1)) {
                    img.set(auth[x]);
                }
                seen.add(img);
                if (img.equals(sub)) {
                    stab.add(auth);
                }
            }
            FixBS filter = sub.copy();
            filter.clear(0);
            orbits.add(new ShortBlockOrbit(filter, stab.toArray(int[][]::new)));
        }
        return orbits;
    }

    private void runBenchmark(BenchCase c) {
        Group group = c.group();
        int k = c.k();
        int v = group.order();
        int blocksNeeded = v / k / (k - 1);
        int rest = v % (k * (k - 1));
        Group table = group.asTable();
        GroupTables gt = GroupTables.of(table, k);
        int[][] auths = group.auth();
        List<ShortBlockOrbit> orbits = shortBlockOrbits(table, k, auths);

        int totalFirstBlocks = 0;
        int totalRaw = 0;
        long uniqueCount = 0;
        long firstNanos = 0;
        long searchNanos = 0;
        long filterNanos = 0;
        List<int[][]> allCanonical = new ArrayList<>();

        for (ShortBlockOrbit orbit : orbits) {
            long t0 = System.nanoTime();
            List<int[]> firstBlocks = findFirstBlocks(gt, k, orbit.filter(), orbit.stabAuths());
            long t1 = System.nanoTime();

            List<int[][]> rawDesigns = Collections.synchronizedList(new ArrayList<>());
            firstBlocks.parallelStream().forEach(init -> {
                int[][] design = new int[blocksNeeded][k];
                System.arraycopy(init, 0, design[0], 0, k);
                State initial = State.forDesign(gt, orbit.filter(), design, k, 1);
                calcCycles(initial, 1, 2, 1, rawDesigns::add);
            });
            long t2 = System.nanoTime();

            List<int[][]> orbitCanonical = rawDesigns.parallelStream()
                    .flatMap(des -> collectCanonicalMirrors(des, orbit.stabAuths(), table, gt).stream())
                    .toList();
            long t3 = System.nanoTime();

            if (rest == k || rest == k - 1) {
                int[] sb = buildShortBlock(orbit.filter(), v, k, rest);
                for (int[][] des : orbitCanonical) {
                    int[][] full = Arrays.copyOf(des, des.length + 1);
                    full[des.length] = sb;
                    allCanonical.add(full);
                }
            } else {
                allCanonical.addAll(orbitCanonical);
            }

            totalFirstBlocks += firstBlocks.size();
            totalRaw += rawDesigns.size();
            uniqueCount += orbitCanonical.size();
            firstNanos += (t1 - t0);
            searchNanos += (t2 - t1);
            filterNanos += (t3 - t2);
        }

        long nonIso = -1;
        if (allCanonical.size() <= 500) {
            nonIso = allCanonical.parallelStream()
                    .map(full -> new FixBS(Liner.byDiffFamily(table, full).graphData().canonical()))
                    .distinct()
                    .count();
        }

        System.out.printf("%s (v=%d, k=%d, orbits=%d) | firstBlocks=%d (%.2fs) | raw=%d | unique=%d | nonIso=%d | search=%.2fs | filter=%.2fs%n",
                group.name(), v, k, orbits.size(),
                totalFirstBlocks, firstNanos / 1e9,
                totalRaw, uniqueCount, nonIso,
                searchNanos / 1e9, filterNanos / 1e9);

        if (c.expectedUnique() >= 0) {
            assertEquals(c.expectedUnique(), uniqueCount,
                    "Unique count mismatch for " + group.name() + ", k=" + k);
        }
    }

    private static List<int[]> findFirstBlocks(GroupTables gt, int k, FixBS filter, int[][] auths) {
        List<int[]> res = new ArrayList<>();
        State initial = State.forDesign(gt, filter, new int[1][k], k, 0);
        int[][][] authsToSmall = buildAuthsToSmall(auths, gt.v, initial.design[0][1]);
        int[] rel = new int[k];
        int[] shifted = new int[k];
        if (isMinimalPrefix(initial.design[0], 2, authsToSmall, gt, rel, shifted)) {
            calcFirst(initial, 1, 2, authsToSmall, rel, shifted, res);
        }
        return res;
    }

    private static int[][][] buildAuthsToSmall(int[][] auths, int v, int b1) {
        int[] counts = new int[v];
        for (int[] auth : auths) {
            for (int d = 1; d < v; d++) {
                if (auth[d] <= b1) {
                    counts[d]++;
                }
            }
        }
        int[][][] res = new int[v][][];
        for (int d = 1; d < v; d++) {
            res[d] = new int[counts[d]][];
            counts[d] = 0;
        }
        for (int[] auth : auths) {
            for (int d = 1; d < v; d++) {
                if (auth[d] <= b1) {
                    res[d][counts[d]++] = auth;
                }
            }
        }
        return res;
    }

    private static void calcFirst(State state, int depth, int idx, int[][][] authsToSmall,
                                  int[] rel, int[] shifted, List<int[]> out) {
        FixBS filter = state.filters[depth];
        FixBS whiteList = state.whiteLists[depth];
        int[] block = state.design[0];
        int rem = state.k - idx - 1;
        boolean last = rem == 0;
        int start = block[idx - 1] + 1;
        int maxEl = state.gt.v;
        if (!last) {
            int top = state.gt.v - 1;
            for (int r = 0; r < rem && top >= start; r++) {
                top = whiteList.previousSetBit(top) - 1;
            }
            if (top < start) {
                return;
            }
            maxEl = top + 1;
        }
        int[][] op = state.gt.op;
        int[] inv = state.gt.inv;
        for (int el = whiteList.nextSetBit(start); el >= 0 && el < maxEl; el = whiteList.nextSetBit(el + 1)) {
            if (idx == 2 && op[block[1]][inv[el]] <= el) {
                continue;
            }
            if (last) {
                block[idx] = el;
                if (isMinimalPrefix(block, state.k, authsToSmall, state.gt, rel, shifted)) {
                    out.add(block.clone());
                }
            } else {
                if (lacksSurvivors(whiteList, filter, op[inv[el]], el + 1, rem)) {
                    continue;
                }
                if (state.acceptElem(depth, 0, el, idx)
                        && isMinimalPrefix(block, idx + 1, authsToSmall, state.gt, rel, shifted)) {
                    calcFirst(state, depth + 1, idx + 1, authsToSmall, rel, shifted, out);
                }
            }
        }
    }

    private static boolean isMinimalPrefix(int[] block, int len, int[][][] authsToSmall, GroupTables gt,
                                           int[] rel, int[] shifted) {
        int[][] op = gt.op;
        int[] invArr = gt.inv;
        int b1 = block[1];
        for (int s = 0; s < len; s++) {
            int[] opInvS = op[invArr[block[s]]];
            for (int m = 0; m < len; m++) {
                rel[m] = opInvS[block[m]];
            }
            for (int i = 0; i < len; i++) {
                if (i == s) {
                    continue;
                }
                int d = rel[i];
                for (int[] auth : authsToSmall[d]) {
                    if (auth[d] < b1) {
                        return false;
                    }
                    for (int m = 0; m < len; m++) {
                        int val = auth[rel[m]];
                        int j = m;
                        while (j > 0 && shifted[j - 1] > val) {
                            shifted[j] = shifted[j - 1];
                            j--;
                        }
                        shifted[j] = val;
                    }
                    for (int t = 1; t < len; t++) {
                        int sv = shifted[t];
                        int bv = block[t];
                        if (sv != bv) {
                            if (sv < bv) {
                                return false;
                            }
                            break;
                        }
                    }
                }
            }
        }
        return true;
    }

    private record State(GroupTables gt, int k, int[][] design, FixBS[] filters, FixBS[] whiteLists, int[][] cands) {
        private static State forDesign(GroupTables gt, FixBS baseFilter, int[][] baseDesign, int k, int blockIdx) {
            int v = gt.v;
            int maxDepth = baseDesign.length * k + 1;
            FixBS[] filters = new FixBS[maxDepth];
            FixBS[] whiteLists = new FixBS[maxDepth];
            int[][] cands = new int[maxDepth][v];
            for (int i = 0; i < maxDepth; i++) {
                filters[i] = new FixBS(v);
                whiteLists[i] = new FixBS(v);
            }
            filters[0].copyFrom(baseFilter);
            int[][] op = gt.op;
            int[] inv = gt.inv;
            for (int bi = 0; bi < blockIdx; bi++) {
                int[] block = baseDesign[bi];
                for (int i = 0; i < k; i++) {
                    int f = block[i];
                    for (int j = i + 1; j < k; j++) {
                        int s = block[j];
                        filters[0].set(op[f][inv[s]]);
                        filters[0].set(op[s][inv[f]]);
                    }
                }
            }
            whiteLists[0].copyFrom(filters[0]);
            whiteLists[0].flip(1, v);
            State state = new State(gt, k, baseDesign, filters, whiteLists, cands);
            int fst = whiteLists[0].nextSetBit(1);
            state.acceptElem(0, blockIdx, fst, 1);
            return state;
        }

        private boolean acceptElem(int depth, int blockIdx, int el, int idx) {
            int[] block = design[blockIdx];
            block[idx] = el;
            FixBS newFilter = filters[depth + 1];
            FixBS newWhiteList = whiteLists[depth + 1];
            newFilter.copyFrom(filters[depth]);
            newWhiteList.copyFrom(whiteLists[depth]);
            int[][] op = gt.op;
            int[] inv = gt.inv;
            int[][] sqRoots = gt.sqRoots;
            int invEl = inv[el];
            int[] opEl = op[el];
            for (int i = 0; i < idx; i++) {
                int val = block[i];
                int diff = opEl[inv[val]];
                int outDiff = op[val][invEl];
                newFilter.set(diff);
                newFilter.set(outDiff);
                int[] opVal = op[val];
                for (int rt : sqRoots[diff]) {
                    newWhiteList.clear(opVal[rt]);
                }
                for (int rt : sqRoots[outDiff]) {
                    newWhiteList.clear(opEl[rt]);
                }
                for (int j = 0; j < idx; j++) {
                    int[] opNv = op[block[j]];
                    newWhiteList.clear(opNv[diff]);
                    newWhiteList.clear(opNv[outDiff]);
                }
            }
            if (idx == 2) {
                newWhiteList.andNot(gt.mirrorMask[block[1]][el]);
            }
            int[] opInvEl = op[invEl];
            int survived = 0;
            for (int x = newWhiteList.nextSetBit(el + 1); x >= 0; x = newWhiteList.nextSetBit(x + 1)) {
                if (newFilter.get(opInvEl[x])) {
                    newWhiteList.clear(x);
                } else {
                    survived++;
                }
            }
            return survived >= k - idx - 1;
        }

        private void acceptLast(int depth, int blockIdx, int el, int idx) {
            int[] block = design[blockIdx];
            FixBS newFilter = filters[depth + 1];
            newFilter.copyFrom(filters[depth]);
            int[][] op = gt.op;
            int[] inv = gt.inv;
            int invEl = inv[el];
            int[] opEl = op[el];
            for (int i = 0; i < idx; i++) {
                int val = block[i];
                newFilter.set(opEl[inv[val]]);
                newFilter.set(op[val][invEl]);
            }
            FixBS nextWhiteList = whiteLists[depth + 1];
            nextWhiteList.copyFrom(newFilter);
            nextWhiteList.flip(1, gt.v);
        }
    }

    private static boolean lacksSurvivors(FixBS whiteList, FixBS filter, int[] opInvEl, int from, int needed) {
        int count = 0;
        for (int x = whiteList.nextSetBit(from); x >= 0; x = whiteList.nextSetBit(x + 1)) {
            if (!filter.get(opInvEl[x]) && ++count == needed) {
                return false;
            }
        }
        return true;
    }

    private static boolean lacksSurvivors(int[] cand, int fromIdx, int len, FixBS filter, int[] opInvEl, int needed) {
        int count = 0;
        for (int j = fromIdx; j < len; j++) {
            if (!filter.get(opInvEl[cand[j]]) && ++count == needed) {
                return false;
            }
            if (len - j - 1 < needed - count) {
                return true;
            }
        }
        return true;
    }

    private static boolean lacksSurvivorsMirror(int[] cand, int fromIdx, int len, FixBS filter,
                                                FixBS mirror, int[] opInvEl, int needed) {
        int count = 0;
        for (int j = fromIdx; j < len; j++) {
            int x = cand[j];
            if (!mirror.get(x) && !filter.get(opInvEl[x]) && ++count == needed) {
                return false;
            }
            if (len - j - 1 < needed - count) {
                return true;
            }
        }
        return true;
    }

    private static void calcCycles(State state, int depth, int idx, int blockIdx, Consumer<int[][]> sink) {
        FixBS filter = state.filters[depth];
        FixBS whiteList = state.whiteLists[depth];
        int[] currBlock = state.design[blockIdx];
        int rem = state.k - idx - 1;
        boolean last = rem == 0;
        int start = currBlock[idx - 1] + 1;

        int[] cand = state.cands[depth];
        int len = 0;
        for (int x = whiteList.nextSetBit(start); x >= 0; x = whiteList.nextSetBit(x + 1)) {
            cand[len++] = x;
        }
        int limit = len - rem;
        if (limit <= 0) {
            return;
        }

        GroupTables gt = state.gt;
        int[][] op = gt.op;
        int[] inv = gt.inv;
        boolean mirrorCheck = idx == 2;
        int b1 = currBlock[1];
        int[] opB1 = mirrorCheck ? op[b1] : null;
        FixBS[] b1Mirrors = mirrorCheck ? gt.mirrorMask[b1] : null;

        for (int i = 0; i < limit; i++) {
            int el = cand[i];
            if (mirrorCheck && opB1[inv[el]] <= el) {
                continue;
            }
            if (last) {
                currBlock[idx] = el;
                if (blockIdx + 1 == state.design.length) {
                    int[][] copy = new int[state.design.length][];
                    for (int b = 0; b < copy.length; b++) {
                        copy[b] = state.design[b].clone();
                    }
                    sink.accept(copy);
                    continue;
                }
                state.acceptLast(depth, blockIdx, el, idx);
                int fst = state.whiteLists[depth + 1].nextSetBit(1);
                if (state.acceptElem(depth + 1, blockIdx + 1, fst, 1)) {
                    calcCycles(state, depth + 2, 2, blockIdx + 1, sink);
                }
            } else {
                if (mirrorCheck) {
                    if (lacksSurvivorsMirror(cand, i + 1, len, filter, b1Mirrors[el], op[inv[el]], rem)) {
                        continue;
                    }
                } else if (lacksSurvivors(cand, i + 1, len, filter, op[inv[el]], rem)) {
                    continue;
                }
                if (state.acceptElem(depth, blockIdx, el, idx)) {
                    calcCycles(state, depth + 1, idx + 1, blockIdx, sink);
                }
            }
        }
    }

    private static long countCanonicalMirrors(int[][] bDes, int[][] auths, Group table, GroupTables gt) {
        int n = bDes.length;
        int pow = 1 << (n - 1);
        long count = 0;
        for (int mask = 0; mask < pow; mask++) {
            int[][] des = new int[n][];
            des[0] = bDes[0];
            for (int j = 1; j < n; j++) {
                des[j] = (mask & (1 << (j - 1))) == 0 ? bDes[j] : mirrorBlock(bDes[j], gt);
            }
            if (isCanonical(des, auths, table)) {
                count++;
            }
        }
        return count;
    }

    private static int[] mirrorBlock(int[] base, GroupTables gt) {
        int k = base.length;
        int[] res = new int[k];
        int b1 = base[1];
        res[0] = 0;
        res[1] = b1;
        int[] opB1 = gt.op[b1];
        int[] inv = gt.inv;
        for (int i = 2; i < k; i++) {
            res[i] = opB1[inv[base[i]]];
        }
        Arrays.sort(res, 2, k);
        return res;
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
}
