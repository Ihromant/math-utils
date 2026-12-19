package ua.ihromant.mathutils;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;
import ua.ihromant.mathutils.group.CyclicGroup;
import ua.ihromant.mathutils.group.Group;
import ua.ihromant.mathutils.util.FixBS;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public class BibdFinder7Test {
    private static final ObjectMapper om = new ObjectMapper();

    record State(int v, int k, int[][] design, FixBS[] filters, FixBS[] blackLists) {
        static State forDesign(int v, FixBS baseFilter, int[][] baseDesign, int k, int blockIdx) {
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
                int len = block.length;
                for (int i = 0; i < len; i++) {
                    int f = block[i];
                    for (int j = i + 1; j < len; j++) {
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

    static void calcCycles(State state, int depth, int idx, int blockIdx, Tst sink) {
        int v = state.v;
        FixBS filter = state.filters[depth];
        FixBS blackList = state.blackLists[depth];
        int[] currBlock = state.design[blockIdx];
        int k = currBlock.length;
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

    static void calcFirstCycles(State state, int depth, int idx, Tst sink) {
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

    static boolean isMinimalPrefix(int[] block, int len, int[] mul, int v, int[] mapped) {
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

    @Test
    public void testCharacteristic() {
        int v = 91;
        int k = 6;
        FixBS filter = baseFilter(v, k);
        int blocksNeeded = v / k / (k - 1);
        int[] mul = Combinatorics.multipliers(v);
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
        System.out.println(res.size());
        res.sort(Comparator.comparing(arr -> evalFunc(v, arr)));
        Tst designConsumer = (design, blockIdx) -> {
            if (blockIdx + 1 != blocksNeeded) {
                return false;
            }
            int idx = Collections.binarySearch(res, design[0], Comparator.comparing(arr -> evalFunc(v, arr)));
            System.out.println(idx + " " + Arrays.deepToString(design));
            return true;
        };
        res.stream().parallel().forEach(init -> {
            int[][] design = new int[blocksNeeded][k];
            System.arraycopy(init, 0, design[0], 0, init.length);
            State initial = State.forDesign(v, filter, design, k, 1);
            calcCycles(initial, 1, 2, 1, designConsumer);
        });
    }

    public static int evalFunc(int v, int[] block) {
        int res = 0;
        for (int i = 0; i < block.length; i++) {
            for (int j = i + 1; j < block.length; j++) {
                int el = block[i];
                int oEl = block[j];
                int diff = oEl - el;
                int outDiff = v - diff;
                res = res + Math.min(diff, outDiff);
            }
        }
        return res;
    }

    static FixBS baseFilter(int v, int k) {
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

    @Test
    public void toConsole() throws IOException {
        Group gr = new CyclicGroup(91);
        int v = gr.order();
        int k = 6;
        File beg = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + "beg.txt");
        try (FileInputStream allFis = new FileInputStream(beg);
             InputStreamReader allIsr = new InputStreamReader(allFis);
             BufferedReader allBr = new BufferedReader(allIsr)) {
            List<List<FixBS>> set = allBr.lines().map(l -> readPartial(l, v)).toList();
            logResultsDepth(System.out, v, k, set.stream().map(st -> st.stream()
                    .map(bs -> bs.stream().toArray()).toArray(int[][]::new)).toList());
        }
    }

    @Test
    public void toFile() throws IOException {
        Group gr = new CyclicGroup(156);
        int v = gr.order();
        int k = 6;
        int rest = v % (k * (k - 1));
        File f = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + ".txt");
        File beg = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + "beg.txt");
        try (FileOutputStream fos = new FileOutputStream(f, true);
             BufferedOutputStream bos = new BufferedOutputStream(fos);
             PrintStream ps = new PrintStream(bos);
             FileInputStream allFis = new FileInputStream(beg);
             InputStreamReader allIsr = new InputStreamReader(allFis);
             BufferedReader allBr = new BufferedReader(allIsr);
             FileInputStream fis = new FileInputStream(f);
             InputStreamReader isr = new InputStreamReader(fis);
             BufferedReader br = new BufferedReader(isr)) {
            Set<List<FixBS>> set = allBr.lines().map(l -> readPartial(l, v)).collect(Collectors.toSet());
            br.lines().forEach(l -> {
                if (l.contains("[[")) {
                    System.out.println(l);
                } else {
                    set.remove(readPartial(l, v));
                }
            });
            if (rest == 0 || rest == (k - 1) * (k - 1)) {
                logResultsOther(ps, v, k, set.stream().map(st -> st.stream()
                        .map(bs -> bs.stream().toArray()).toArray(int[][]::new)).toList());
            } else {
                logResultsDepth(ps, v, k, set.stream().map(st -> st.stream()
                        .map(bs -> bs.stream().toArray()).toArray(int[][]::new)).toList());
            }
        }
    }

    private static List<FixBS> readPartial(String line, int v) {
        String[] sp = line.substring(1, line.length() - 1).split("] \\[");
        return Arrays.stream(sp).map(p -> FixBS.of(v, Arrays.stream(p.split(", ")).mapToInt(Integer::parseInt).toArray())).collect(Collectors.toList());
    }

    static List<int[]> findFirstBlocks(int v, int k, FixBS filter, int[] mul) {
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

    @FunctionalInterface
    interface Tst {
        boolean test(int[][] design, int idx);
    }

    private static void logResultsDepth(PrintStream destination, int v, int k, List<int[][]> unProcessed) {
        System.out.println(v + " " + k);
        System.out.println("Initial size " + unProcessed.size());
        int blocksNeeded = v / k / (k - 1);
        FixBS baseFilter = baseFilter(v, k);
        AtomicInteger counter = new AtomicInteger();
        long time = System.currentTimeMillis();
        Tst designConsumer = (design, blockIdx) -> {
            if (blockIdx + 1 != blocksNeeded) {
                return false;
            }
            counter.incrementAndGet();
            destination.println(Arrays.deepToString(design));
            destination.flush();
            if (destination != System.out) {
                System.out.println(Arrays.deepToString(design));
            }
            return true;
        };
        AtomicInteger cnt = new AtomicInteger();
        unProcessed.stream().parallel().forEach(init -> {
            int[][] design = new int[blocksNeeded][k];
            for (int i = 0; i < init.length; i++) {
                System.arraycopy(init[i], 0, design[i], 0, k);
            }
            State initial = State.forDesign(v, baseFilter, design, k, init.length);
            calcCycles(initial, 1, 2, init.length, designConsumer);
            if (destination != System.out) {
                destination.println(Arrays.stream(init).map(Arrays::toString).collect(Collectors.joining(" ")));
                destination.flush();
            }
            int val = cnt.incrementAndGet();
            if (val % 1000 == 0) {
                System.out.println(val);
            }
        });
        System.out.println("Results: " + counter.get() + ", time elapsed: " + (System.currentTimeMillis() - time));
    }

    @Test
    public void logAllCycles() {
        Group group = new CyclicGroup(91);
        int k = 6;
        logAllCycles(group, k);
    }

    private static void logAllCycles(Group group, int k) {
        System.out.println(group.name() + " " + k);
        int v = group.order();
        FixBS filter = baseFilter(v, k);
        int blocksNeeded = v / k / (k - 1);
        int[][] base = new int[blocksNeeded][k];
        State initial = State.forDesign(v, filter, base, k, 0);
        calcCycles(initial, 1, 2, 0, (design, blockIdx) -> {
            if (blockIdx + 1 != blocksNeeded) {
                return false;
            }
            System.out.println(Arrays.deepToString(design));
            return true;
        });
    }

    @Test
    public void logFirstCycles() {
        int v = 91;
        int k = 6;
        logFirstCycles(v, k, System.out);
    }

    @Test
    public void firstCyclesToFile() throws IOException {
        Group group = new CyclicGroup(225);
        int k = 8;
        File f = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + group.name() + "beg.txt");
        try (FileOutputStream fos = new FileOutputStream(f);
             BufferedOutputStream bos = new BufferedOutputStream(fos);
             PrintStream ps = new PrintStream(bos)) {
            logFirstCycles(group.order(), k, ps);
        }
    }

    private static void logFirstCycles(int v, int k, PrintStream ps) {
        System.out.println(v + " " + k);
        FixBS filter = baseFilter(v, k);
        int[] mul = Combinatorics.multipliers(v);
        int[] buf = new int[k];
        State initial = State.forDesign(v, filter, new int[1][k], k, 0);
        calcFirstCycles(initial, 1, 2, (design, idx) -> {
            int[] block = design[0];
            if (!isMinimalPrefix(block, idx, mul, v, buf)) {
                return true;
            }
            if (idx != k) {
                return false;
            }
            ps.println(Arrays.toString(block));
            return true;
        });
    }

    @Test
    public void firstCyclesToFileOther() throws IOException {
        Group group = new CyclicGroup(60);
        int k = 5;
        int v = group.order();
        int rest = v % (k * (k - 1));
        if (rest != 0 && rest != (k - 1) * (k - 1)) {
            throw new IllegalArgumentException();
        }
        File f = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + group.name() + "beg.txt");
        try (FileOutputStream fos = new FileOutputStream(f);
             BufferedOutputStream bos = new BufferedOutputStream(fos);
             PrintStream ps = new PrintStream(bos)) {
            logFirstCyclesOther(group.order(), k, rest, ps);
        }
    }

    private static void logFirstCyclesOther(int v, int k, int rest, PrintStream ps) {
        System.out.println(v + " " + k);
        FixBS filter = baseFilter(v, k);
        int[] mul = Combinatorics.multipliers(v);
        int[] buf = new int[k - 1];
        State initial = State.forDesign(v, filter, new int[1][k - 1], k - 1, 0);
        calcFirstCycles(initial, 1, 2, (design, idx) -> {
            int[] block = design[0];
            if (!isMinimalPrefix(block, idx, mul, v, buf)) {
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
            } else { // (k - 1) * (k - 1)
                if (restsK1.cardinality() != k - 1) {
                    return true;
                }
            }
            ps.println(Arrays.toString(block));
            ps.flush();
            return true;
        });
    }

    private static void logResultsOther(PrintStream destination, int v, int k, List<int[][]> unProcessed) {
        System.out.println(v + " " + k);
        System.out.println("Initial size " + unProcessed.size());
        int blocksNeeded = (v + k) / k / (k - 1);
        FixBS baseFilter = baseFilter(v, k);
        AtomicInteger counter = new AtomicInteger();
        long time = System.currentTimeMillis();
        Tst designConsumer = (design, blockIdx) -> {
            if (blockIdx + 1 != blocksNeeded) {
                return false;
            }
            counter.incrementAndGet();
            destination.println(Arrays.deepToString(design));
            destination.flush();
            if (destination != System.out) {
                System.out.println(Arrays.deepToString(design));
            }
            return true;
        };
        AtomicInteger cnt = new AtomicInteger();
        unProcessed.stream().parallel().forEach(init -> {
            int[][] design = new int[blocksNeeded][k];
            design[0] = new int[k - 1];
            System.arraycopy(init[0], 0, design[0], 0, k - 1);
            State initial = State.forDesign(v, baseFilter, design, k, init.length);
            calcCycles(initial, 1, 2, init.length, designConsumer);
            if (destination != System.out) {
                destination.println(Arrays.stream(init).map(Arrays::toString).collect(Collectors.joining(" ")));
                destination.flush();
            }
            int val = cnt.incrementAndGet();
            if (val % 1000 == 0) {
                System.out.println(val);
            }
        });
        System.out.println("Results: " + counter.get() + ", time elapsed: " + (System.currentTimeMillis() - time));
    }

    static int compare(int[][] design, int[][] candidate) {
        for (int i = 0; i < design.length; i++) {
            int cmp = Combinatorics.compareArr(design[i], candidate[i]);
            if (cmp != 0) {
                return cmp;
            }
        }
        return 0;
    }

    static int[] minimalTuple(int[] tuple, int multiplier, int v, int len) {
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

    @Test
    public void refine() throws IOException {
        Group gr = new CyclicGroup(151);
        int v = gr.order();
        int k = 6;
        int[] multipliers = Combinatorics.multipliers(v);
        int rest = v % (k * (k - 1));
        boolean slanted = rest > 1;
        boolean fixed = rest == k - 1;
        File refined = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + "ref.txt");
        File unrefined = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + ".txt");
        try (FileInputStream fis = new FileInputStream(unrefined);
             InputStreamReader isr = new InputStreamReader(fis);
             BufferedReader br = new BufferedReader(isr);
             FileOutputStream fos = new FileOutputStream(refined);
             BufferedOutputStream bos = new BufferedOutputStream(fos);
             PrintStream ps = new PrintStream(bos)) {
            Set<List<FixBS>> unique = ConcurrentHashMap.newKeySet();
            br.lines().parallel().forEach(l -> {
                if (!l.contains("[[")) {
                    return;
                }
                int[][] bDes = om.readValue(l, int[][].class);
                int pow = 1 << bDes.length;
                IntStream.range(0, pow).forEach(i -> {
                    int[][] des = IntStream.range(0, bDes.length).mapToObj(j -> {
                        boolean keep = (i & (1 << j)) == 0;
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
                    int cnt = 0;
                    int[][] minimal = des;
                    for (int m : multipliers) {
                        int[][] mapped = Arrays.stream(des).map(arr -> minimalTuple(arr, m, v, k)).toArray(int[][]::new);
                        Arrays.sort(mapped, Comparator.comparingInt(arr -> arr[1]));
                        int cmp = compare(mapped, minimal);
                        if (cmp < 0) {
                            minimal = mapped;
                            cnt = 1;
                        }
                        if (cmp == 0) {
                            cnt++;
                        }
                    }
                    if (!unique.add(Arrays.stream(minimal).map(arr -> FixBS.of(v, arr)).toList())) {
                        return;
                    }
                    int[][] base = Stream.concat(Arrays.stream(minimal), slanted ? Stream.of(
                            IntStream.concat(IntStream.range(0, fixed ? (k - 1) : k)
                                            .map(idx -> idx * gr.order() / (fixed ? (k - 1) : k)),
                                    fixed ? IntStream.of(gr.order()) : IntStream.empty()).toArray()) : Stream.empty()).toArray(int[][]::new);
                    System.out.println(cnt + " " + Liner.byDiffFamily(fixed ? gr.order() + 1 : gr.order(), base).hyperbolicFreq() + " " + Arrays.deepToString(base));
                    ps.println(Arrays.deepToString(minimal));
                });
            });
        }
    }

    @Test
    public void refineOther() throws IOException {
        Group gr = new CyclicGroup(120);
        int v = gr.order();
        int k = 6;
        int rest = v % (k * (k - 1));
        int[] multipliers = Combinatorics.multipliers(v);
        if (rest != 0 && rest != (k - 1) * (k - 1)) {
            throw new IllegalArgumentException();
        }
        File unrefined = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + ".txt");
        try (FileInputStream fis = new FileInputStream(unrefined);
             InputStreamReader isr = new InputStreamReader(fis);
             BufferedReader br = new BufferedReader(isr)) {
            Set<List<FixBS>> unique = ConcurrentHashMap.newKeySet();
            br.lines().forEach(l -> {
                if (!l.contains("[[")) {
                    return;
                }
                int[][] bDes = om.readValue(l, int[][].class);
                int pow = 1 << (bDes.length - 1);
                IntStream.range(0, pow).forEach(i -> {
                    int[][] des = IntStream.range(0, bDes.length).mapToObj(j -> {
                        boolean keep = j == 0 || (i & (1 << (j - 1))) == 0;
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
                    int cnt = 0;
                    int[][] minimal = des;
                    for (int m : multipliers) {
                        int[][] mapped = Arrays.stream(des).map(arr -> minimalTuple(arr, m, v, arr.length)).toArray(int[][]::new);
                        Arrays.sort(mapped, Comparator.comparingInt(arr -> arr[1]));
                        int cmp = compare(mapped, minimal);
                        if (cmp < 0) {
                            minimal = mapped;
                            cnt = 1;
                        }
                        if (cmp == 0) {
                            cnt++;
                        }
                    }
                    if (!unique.add(Arrays.stream(minimal).map(arr -> FixBS.of(v, arr)).toList())) {
                        return;
                    }
                    Liner lnr = rest == 0 ? getLinerRest0(des, v, k) : getLinerRestK1K1(des, v, k);
                    System.out.println(cnt + " " + lnr.hyperbolicFreq() + " " + Arrays.deepToString(des));
                });
            });
        }
    }

    private Liner getLinerRestK1K1(int[][] des, int v, int k) {
        Set<int[]> lines = new TreeSet<>(Combinatorics::compareArr);
        IntStream.range(1, des.length).forEach(j -> {
            IntStream.range(0, v).forEach(m -> {
                lines.add(Arrays.stream(des[j]).map(p -> (p + m) % v).sorted().toArray());
            });
        });
        int[] fst = des[0];
        int[] slanted = IntStream.range(0, k - 1).map(j -> v * j / (k - 1)).toArray();
        IntStream.range(0, v).forEach(j -> {
            int[] fstTr = new int[k];
            int[] slantedTr = new int[k];
            for (int m = 0; m < k - 1; m++) {
                fstTr[m] = (fst[m] + j) % v;
                slantedTr[m] = (slanted[m] + j) % v;
            }
            fstTr[k - 1] = v + (j % (k - 1));
            slantedTr[k - 1] = v + k - 1;
            Arrays.sort(fstTr);
            Arrays.sort(slantedTr);
            lines.add(fstTr);
            lines.add(slantedTr);
        });
        lines.add(IntStream.range(0, k).map(j -> j + v).toArray());
        return new Liner(v + k, lines.toArray(int[][]::new));
    }

    private static Liner getLinerRest0(int[][] des, int v, int k) {
        FixBS rests = new FixBS(k);
        for (int val : des[0]) {
            rests.set(val % k);
        }
        Set<int[]> lines = new TreeSet<>(Combinatorics::compareArr);
        IntStream.range(1, des.length).forEach(j -> {
            IntStream.range(0, v).forEach(m -> {
                lines.add(Arrays.stream(des[j]).map(p -> (p + m) % v).sorted().toArray());
            });
        });
        boolean fullOrbit = rests.cardinality() == k - 1;
        int unused = rests.nextClearBit(0);
        int[] fst = IntStream.concat(Arrays.stream(des[0]), IntStream.of(v + (fullOrbit ? unused : 0))).toArray();
        int[] slanted = IntStream.concat(IntStream.range(0, k - 1).map(j -> v * j / (k - 1)), IntStream.of(fullOrbit ? v : v + k - 1)).toArray();
        IntStream.range(0, v).forEach(j -> {
            lines.add(IntStream.range(0, k).map(m -> (v * m / k + j) % v).sorted().toArray());
            int[] fstTr = new int[k];
            int[] slantedTr = new int[k];
            for (int m = 0; m < k - 1; m++) {
                fstTr[m] = (fst[m] + j) % v;
                slantedTr[m] = (slanted[m] + j) % v;
            }
            fstTr[k - 1] = v + (((fullOrbit ? unused : 0) + j) % (fullOrbit ? k : k - 1));
            slantedTr[k - 1] = fullOrbit ? v + (j % k) : v + k - 1;
            Arrays.sort(fstTr);
            Arrays.sort(slantedTr);
            lines.add(fstTr);
            lines.add(slantedTr);
        });
        lines.add(IntStream.range(0, k).map(j -> j + v).toArray());
        return new Liner(v + k, lines.toArray(int[][]::new));
    }
}