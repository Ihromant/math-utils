package ua.ihromant.mathutils;

import org.junit.jupiter.api.Test;
import ua.ihromant.mathutils.group.CyclicProduct;
import ua.ihromant.mathutils.group.Group;
import ua.ihromant.mathutils.group.SubGroup;
import ua.ihromant.mathutils.group.TableGroup;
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
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.stream.Collectors;

public class BibdAbelianFinderTest {

    record ShortBlockOrbit(FixBS filter, int[][] stabAuths) {}

    static FixBS[][] buildMirrorMask(TableGroup table, int k) {
        if (!table.isCommutative()) {
            throw new IllegalArgumentException("Group must be commutative: " + table.name());
        }
        int v = table.order();
        int rest = v % (k * (k - 1));
        if (rest != 1 && rest != k && rest != k - 1) {
            throw new IllegalArgumentException("Unsupported residue v mod k(k-1) = " + rest
                    + " for " + table.name() + ", k=" + k);
        }
        int[][] op = table.table();
        int[] inv = table.inverses();
        FixBS[][] mirrorMask = new FixBS[v][v];
        for (int b1 = 1; b1 < v; b1++) {
            FixBS acc = new FixBS(v);
            int[] opB1 = op[b1];
            for (int el = b1 + 1; el < v; el++) {
                mirrorMask[b1][el] = acc.copy();
                acc.set(opB1[inv[el]]);
            }
        }
        return mirrorMask;
    }

    static List<ShortBlockOrbit> shortBlockOrbits(Group table, int k, int[][] auths) {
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

    static List<int[]> findFirstBlocks(TableGroup table, FixBS[][] mirrorMask, int k, FixBS filter, int[][] auths) {
        List<int[]> res = new ArrayList<>();
        State initial = State.forDesign(table, mirrorMask, filter, new int[1][k], k, 0);
        int[][][] authsToSmall = buildAuthsToSmall(auths, table.order(), initial.design[0][1]);
        int[] rel = new int[k];
        int[] shifted = new int[k];
        if (isMinimalPrefix(initial.design[0], 2, authsToSmall, table, rel, shifted)) {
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
        int maxEl = state.table.order();
        if (!last) {
            int top = state.table.order() - 1;
            for (int r = 0; r < rem && top >= start; r++) {
                top = whiteList.previousSetBit(top) - 1;
            }
            if (top < start) {
                return;
            }
            maxEl = top + 1;
        }
        int[][] op = state.table.table();
        int[] inv = state.table.inverses();
        for (int el = whiteList.nextSetBit(start); el >= 0 && el < maxEl; el = whiteList.nextSetBit(el + 1)) {
            if (idx == 2 && op[block[1]][inv[el]] <= el) {
                continue;
            }
            if (last) {
                block[idx] = el;
                if (isMinimalPrefix(block, state.k, authsToSmall, state.table, rel, shifted)) {
                    out.add(block.clone());
                }
            } else {
                if (lacksSurvivors(whiteList, filter, op[inv[el]], el + 1, rem)) {
                    continue;
                }
                if (state.acceptElem(depth, 0, el, idx)
                        && isMinimalPrefix(block, idx + 1, authsToSmall, state.table, rel, shifted)) {
                    calcFirst(state, depth + 1, idx + 1, authsToSmall, rel, shifted, out);
                }
            }
        }
    }

    private static boolean isMinimalPrefix(int[] block, int len, int[][][] authsToSmall, TableGroup table,
                                           int[] rel, int[] shifted) {
        int[][] op = table.table();
        int[] invArr = table.inverses();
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

    record State(TableGroup table, FixBS[][] mirrorMask, int k, int[][] design,
                 FixBS[] filters, FixBS[] whiteLists, int[][] cands) {
        static State forDesign(TableGroup table, FixBS[][] mirrorMask, FixBS baseFilter,
                               int[][] baseDesign, int k, int blockIdx) {
            int v = table.order();
            int maxDepth = baseDesign.length * k + 1;
            FixBS[] filters = new FixBS[maxDepth];
            FixBS[] whiteLists = new FixBS[maxDepth];
            int[][] cands = new int[maxDepth][v];
            for (int i = 0; i < maxDepth; i++) {
                filters[i] = new FixBS(v);
                whiteLists[i] = new FixBS(v);
            }
            filters[0].copyFrom(baseFilter);
            int[][] op = table.table();
            int[] inv = table.inverses();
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
            State state = new State(table, mirrorMask, k, baseDesign, filters, whiteLists, cands);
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
            int[][] op = table.table();
            int[] inv = table.inverses();
            int[][] sqRoots = table.squareRoots();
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
                newWhiteList.andNot(mirrorMask[block[1]][el]);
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
            int[][] op = table.table();
            int[] inv = table.inverses();
            int invEl = inv[el];
            int[] opEl = op[el];
            for (int i = 0; i < idx; i++) {
                int val = block[i];
                newFilter.set(opEl[inv[val]]);
                newFilter.set(op[val][invEl]);
            }
            FixBS nextWhiteList = whiteLists[depth + 1];
            nextWhiteList.copyFrom(newFilter);
            nextWhiteList.flip(1, table.order());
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

    static void calcCycles(State state, int depth, int idx, int blockIdx, Consumer<int[][]> sink) {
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

        int[][] op = state.table.table();
        int[] inv = state.table.inverses();
        boolean mirrorCheck = idx == 2;
        int b1 = currBlock[1];
        int[] opB1 = mirrorCheck ? op[b1] : null;
        FixBS[] b1Mirrors = mirrorCheck ? state.mirrorMask[b1] : null;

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

    static int[] buildShortBlock(FixBS filter, int v, int k, int rest) {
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

    static List<int[][]> collectCanonicalMirrors(int[][] bDes, int[][] auths, TableGroup table) {
        int n = bDes.length;
        int pow = 1 << (n - 1);
        List<int[][]> out = new ArrayList<>();
        for (int mask = 0; mask < pow; mask++) {
            int[][] des = new int[n][];
            des[0] = bDes[0];
            for (int j = 1; j < n; j++) {
                des[j] = (mask & (1 << (j - 1))) == 0 ? bDes[j] : mirrorBlock(bDes[j], table);
            }
            if (isCanonical(des, auths, table)) {
                out.add(des);
            }
        }
        return out;
    }

    private static int[] mirrorBlock(int[] base, TableGroup table) {
        int k = base.length;
        int[] res = new int[k];
        int b1 = base[1];
        res[0] = 0;
        res[1] = b1;
        int[] opB1 = table.table()[b1];
        int[] inv = table.inverses();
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
        int v = gr.order();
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

    // --- File / console workflows ---

    @Test
    public void firstCyclesToFile() throws IOException {
        Group gr = new CyclicProduct(13, 13);
        int k = 7;
        TableGroup table = gr.asTable();
        FixBS[][] mirrorMask = buildMirrorMask(table, k);
        List<ShortBlockOrbit> orbits = shortBlockOrbits(table, k, gr.auth());
        for (int o = 0; o < orbits.size(); o++) {
            ShortBlockOrbit orbit = orbits.get(o);
            String suffix = orbits.size() > 1 ? "-o" + o : "";
            File f = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + suffix + "beg.txt");
            try (FileOutputStream fos = new FileOutputStream(f);
                 BufferedOutputStream bos = new BufferedOutputStream(fos);
                 PrintStream ps = new PrintStream(bos)) {
                List<int[]> firstBlocks = findFirstBlocks(table, mirrorMask, k, orbit.filter(), orbit.stabAuths());
                for (int[] block : firstBlocks) {
                    ps.println(Arrays.toString(block));
                }
                System.out.println(gr.name() + suffix + " firstBlocks=" + firstBlocks.size());
            }
        }
    }

    @Test
    public void toConsole() throws IOException {
        Group gr = new CyclicProduct(11, 11);
        int v = gr.order();
        int k = 6;
        TableGroup table = gr.asTable();
        FixBS[][] mirrorMask = buildMirrorMask(table, k);
        List<ShortBlockOrbit> orbits = shortBlockOrbits(table, k, gr.auth());
        for (int o = 0; o < orbits.size(); o++) {
            String suffix = orbits.size() > 1 ? "-o" + o : "";
            File beg = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + suffix + "beg.txt");
            try (FileInputStream allFis = new FileInputStream(beg);
                 InputStreamReader allIsr = new InputStreamReader(allFis);
                 BufferedReader allBr = new BufferedReader(allIsr)) {
                Set<List<FixBS>> set = allBr.lines().map(l -> readPartial(l, v)).collect(Collectors.toSet());
                logResultsDepth(System.out, table, mirrorMask, orbits.get(o).filter(), k, set.stream().map(st -> st.stream()
                        .map(bs -> bs.stream().toArray()).toArray(int[][]::new)).toList());
            }
        }
    }

    @Test
    public void toFile() throws IOException {
        Group gr = new CyclicProduct(13, 13);
        int v = gr.order();
        int k = 7;
        TableGroup table = gr.asTable();
        FixBS[][] mirrorMask = buildMirrorMask(table, k);
        List<ShortBlockOrbit> orbits = shortBlockOrbits(table, k, gr.auth());
        for (int o = 0; o < orbits.size(); o++) {
            String suffix = orbits.size() > 1 ? "-o" + o : "";
            File f = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + suffix + ".txt");
            File beg = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + suffix + "beg.txt");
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
                logResultsDepth(ps, table, mirrorMask, orbits.get(o).filter(), k, set.stream().map(st -> st.stream()
                        .map(bs -> bs.stream().toArray()).toArray(int[][]::new)).toList());
            }
        }
    }

    private static List<FixBS> readPartial(String line, int v) {
        String[] sp = line.substring(1, line.length() - 1).split("] \\[");
        return Arrays.stream(sp).map(p -> FixBS.of(v, Arrays.stream(p.split(", ")).mapToInt(Integer::parseInt).toArray())).collect(Collectors.toList());
    }

    private static void logResultsDepth(PrintStream destination, TableGroup table, FixBS[][] mirrorMask,
                                        FixBS baseFilter, int k, List<int[][]> unProcessed) {
        int v = table.order();
        System.out.println(table.name() + " " + k);
        System.out.println("Initial size " + unProcessed.size());
        int blocksNeeded = v / k / (k - 1);
        AtomicInteger counter = new AtomicInteger();
        long time = System.currentTimeMillis();
        Consumer<int[][]> designConsumer = design -> {
            counter.incrementAndGet();
            String str = Arrays.deepToString(design);
            destination.println(str);
            destination.flush();
            if (destination != System.out) {
                System.out.println(str);
            }
        };
        AtomicInteger cnt = new AtomicInteger();
        unProcessed.stream().parallel().forEach(init -> {
            if (init.length == blocksNeeded) {
                designConsumer.accept(init);
            } else {
                int[][] design = new int[blocksNeeded][k];
                for (int i = 0; i < init.length; i++) {
                    System.arraycopy(init[i], 0, design[i], 0, k);
                }
                State initial = State.forDesign(table, mirrorMask, baseFilter, design, k, init.length);
                calcCycles(initial, 1, 2, init.length, designConsumer);
            }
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
    public void filter() throws IOException {
        Group gr = new CyclicProduct(13, 13);
        int v = gr.order();
        int k = 7;
        int rest = v % (k * (k - 1));
        TableGroup table = gr.asTable();
        buildMirrorMask(table, k);
        List<ShortBlockOrbit> orbits = shortBlockOrbits(table, k, gr.auth());
        for (int o = 0; o < orbits.size(); o++) {
            ShortBlockOrbit orbit = orbits.get(o);
            String suffix = orbits.size() > 1 ? "-o" + o : "";
            File refined = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + suffix + "ref.txt");
            File unrefined = new File("/home/ihromant/maths/diffSets/nbeg", k + "-" + gr.name() + suffix + ".txt");
            int[] sb = (rest == k || rest == k - 1) ? buildShortBlock(orbit.filter(), v, k, rest) : null;
            AtomicInteger ai = new AtomicInteger();
            try (FileInputStream fis = new FileInputStream(unrefined);
                 InputStreamReader isr = new InputStreamReader(fis);
                 BufferedReader br = new BufferedReader(isr);
                 FileOutputStream fos = new FileOutputStream(refined);
                 BufferedOutputStream bos = new BufferedOutputStream(fos);
                 PrintStream ps = new PrintStream(bos)) {
                br.lines().forEach(l -> {
                    if (!l.contains("[[")) {
                        return;
                    }
                    String[] sp = l.substring(2, l.length() - 2).split("], \\[");
                    int[][] bDes = Arrays.stream(sp)
                            .map(pt -> Arrays.stream(pt.split(", ")).mapToInt(Integer::parseInt).toArray())
                            .toArray(int[][]::new);
                    for (int[][] des : collectCanonicalMirrors(bDes, orbit.stabAuths(), table)) {
                        int[][] full = sb == null ? des : Arrays.copyOf(des, des.length + 1);
                        if (sb != null) {
                            full[des.length] = sb;
                        }
                        System.out.println(Liner.byDiffFamily(table, full).hyperbolicFreq() + " " + Arrays.deepToString(full));
                        ps.println(Arrays.deepToString(des));
                        ai.incrementAndGet();
                    }
                });
                System.out.println(gr.name() + suffix + " unique=" + ai.get());
            }
        }
    }
}
