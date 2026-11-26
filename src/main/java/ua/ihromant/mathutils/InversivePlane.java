package ua.ihromant.mathutils;

import ua.ihromant.jnauty.GraphData;
import ua.ihromant.jnauty.JNauty;
import ua.ihromant.jnauty.NautyGraph;
import ua.ihromant.mathutils.group.PermutationGroup;
import ua.ihromant.mathutils.nauty.AutomorphismConsumer;
import ua.ihromant.mathutils.nauty.AutomorphismConsumerNew;
import ua.ihromant.mathutils.nauty.NautyAlgo;
import ua.ihromant.mathutils.nauty.NautyAlgoNew;
import ua.ihromant.mathutils.util.FixBS;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.stream.IntStream;

public class InversivePlane implements NautyGraph {
    private final int pointCount;
    private final int[][] lines;
    private final FixBS[] flags;
    private final int[][][] lookup;
    private GraphData gd;

    public InversivePlane(int[][] lines) {
        this(Arrays.stream(lines).mapToInt(arr -> arr[arr.length - 1]).max().orElseThrow() + 1, lines);
    }

    public InversivePlane(int pointCount, int[][] lines) {
        this.pointCount = pointCount;
        this.lines = lines;
        this.flags = IntStream.range(0, lines.length).mapToObj(_ -> new FixBS(pointCount)).toArray(FixBS[]::new);
        for (int i = 0; i < lines.length; i++) {
            int[] line = lines[i];
            for (int pt : line) {
                flags[i].set(pt);
            }
        }
        this.lookup = generateLookup();
    }

    public InversivePlane(FixBS[] incidence) {
        this.flags = incidence;
        int pointCount = 0;
        int lineCount = flags.length;
        this.lines = new int[lineCount][];
        for (int i = 0; i < lineCount; i++) {
            FixBS ln = flags[i];
            int sz = ln.cardinality();
            int[] line = new int[sz];
            int idx = 0;
            for (int pt = ln.nextSetBit(0); pt >= 0; pt = ln.nextSetBit(pt + 1)) {
                line[idx++] = pt;
                pointCount = Math.max(pointCount, pt);
            }
            lines[i] = line;
        }
        pointCount = pointCount + 1;
        this.pointCount = pointCount;
        this.lookup = generateLookup();
    }

    private int[][][] generateLookup() {
        int[][][] result = new int[pointCount][pointCount][pointCount];
        for (int[][] p : result) {
            for (int[] p1 : p) {
                Arrays.fill(p1, -1);
            }
        }
        for (int l = 0; l < lines.length; l++) {
            int[] line = lines[l];
            for (int i = 0; i < line.length; i++) {
                int p1 = line[i];
                for (int j = i + 1; j < line.length; j++) {
                    int p2 = line[j];
                    for (int k = j + 1; k < line.length; k++) {
                        int p3 = line[k];
                        if (result[p1][p2][p3] >= 0) {
                            throw new IllegalStateException();
                        }
                        result[p1][p2][p3] = l;
                        result[p1][p3][p2] = l;
                        result[p2][p1][p3] = l;
                        result[p2][p3][p1] = l;
                        result[p3][p1][p2] = l;
                        result[p3][p2][p1] = l;
                    }
                }
            }
        }
        return result;
    }

    public InversivePlane(InversivePlane prev, int[] newLine) {
        this.pointCount = prev.pointCount;
        int pll = prev.lines.length;
        this.lines = new int[pll + 1][];
        System.arraycopy(prev.lines, 0, this.lines, 0, pll);
        this.lines[pll] = newLine;
        this.flags = new FixBS[pll + 1];
        System.arraycopy(prev.flags, 0, this.flags, 0, pll);
        this.flags[pll] = new FixBS(pointCount);
        for (int p : newLine) {
            flags[pll].set(p);
        }
        this.lookup = generateLookup(); // TODO it can be more performant probably
    }

    public InversivePlane(Inc inc) {
        this(inc.v(), lines(inc));
    }

    private static int[][] lines(Inc inc) {
        int k = 0;
        for (int i = 0; i < inc.v(); i++) {
            if (inc.inc(0, i)) {
                k++;
            }
        }
        int[][] lines = new int[inc.b()][k];
        for (int l = 0; l < inc.b(); l++) {
            int[] newLine = new int[k];
            int idx = 0;
            for (int p = 0; p < inc.v(); p++) {
                if (inc.inc(l, p)) {
                    newLine[idx++] = p;
                }
            }
            lines[l] = newLine;
        }
        return lines;
    }

    public Inc toInc() {
        int b = lines.length;
        Inc res = Inc.empty(pointCount, lines[0].length, b);
        for (int l = 0; l < b; l++) {
            FixBS row = flags[l];
            for (int pt = 0; pt < pointCount; pt++) {
                if (row.get(pt)) {
                    res.set(l, pt);
                }
            }
        }
        return res;
    }

    public int[][] lines() {
        return lines;
    }

    private class BlocksIterator implements Iterator<int[]> {
        private final int[] block;
        private boolean hasNext;

        public BlocksIterator() {
            int ll = lines[0].length;
            this.block = new int[ll];
            int tr = findFirstTriple();
            if (tr < 0) {
                return;
            }
            block[0] = tr / pointCount / pointCount;
            block[1] = tr / pointCount % pointCount;
            block[2] = tr % pointCount;
            for (int i = 3; i < ll; i++) {
                block[i] = i - 3;
            }
            this.hasNext = findNext(ll - 3);
        }

        private int findFirstTriple() {
            int result = -1;
            int minAv = Integer.MAX_VALUE;
            int[][][] available = availableLines();
            for (int i = 0; i < pointCount; i++) {
                int[][] look = lookup[i];
                for (int j = i + 1; j < pointCount; j++) {
                    int[] look1 = look[j];
                    for (int k = j + 1; k < pointCount; k++) {
                        if (look1[k] >= 0) {
                            continue;
                        }
                        int av = available[i][j][k];
                        if (minAv > av) {
                            minAv = av;
                            result = (i * pointCount + j) * pointCount + k;
                        }
                    }
                }
            }
            return result;
        }

        @Override
        public boolean hasNext() {
            return hasNext;
        }

        private boolean findNext(int moreNeeded) {
            int len = block.length - moreNeeded;
            ex: for (int p = Math.max(len == 3 ? 0 : block[len - 1] + 1, block[len]); p < pointCount - moreNeeded + 1; p++) {
                if (p == block[0] || p == block[1] || p == block[2]) {
                    continue;
                }
                int[][] look = lookup[p];
                for (int i = 0; i < len; i++) {
                    int[] look1 = look[block[i]];
                    for (int j = i + 1; j < len; j++) {
                        if (look1[block[j]] >= 0) {
                            continue ex;
                        }
                    }
                }
                block[len] = p;
                if (moreNeeded == 1 || findNext(moreNeeded - 1)) {
                    return true;
                }
            }
            int base = ++block[len - 1] - len + 1;
            for (int i = len; i < block.length; i++) {
                block[i] = base + i;
            }
            return false;
        }

        @Override
        public int[] next() {
            int[] res = block.clone();
            Arrays.sort(res);
            block[block.length - 1]++;
            this.hasNext = findNext(block.length - 3);
            return res;
        }
    }

    public Iterable<int[]> blocks() {
        return BlocksIterator::new;
    }

    public int[][][] availableLines() {
        int[][][] result = new int[pointCount][pointCount][pointCount];
        int ll = lines[0].length;
        int[] curr = new int[ll];
        availableLines(result, curr, ll);
        return result;
    }

    private void availableLines(int[][][] dist, int[] arr, int needed) {
        int ll = arr.length;
        int len = ll - needed;
        ex: for (int p = len == 0 ? 0 : arr[len - 1] + 1; p < pointCount; p++) {
            int[][] look = lookup[p];
            for (int i = 0; i < len; i++) {
                int[] look1 = look[arr[i]];
                for (int j = i + 1; j < len; j++) {
                    if (look1[arr[j]] >= 0) {
                        continue ex;
                    }
                }
            }
            arr[len] = p;
            if (needed == 1) {
                for (int i = 0; i < ll; i++) {
                    int a = arr[i];
                    for (int j = i + 1; j < ll; j++) {
                        int b = arr[j];
                        for (int k = j + 1; k < ll; k++) {
                            int c = arr[k];
                            dist[a][b][c]++;
                            dist[a][c][b]++;
                            dist[b][a][c]++;
                            dist[b][c][a]++;
                            dist[c][a][b]++;
                            dist[c][b][a]++;
                        }
                    }
                }
            } else {
                availableLines(dist, arr, needed - 1);
            }
        }
    }

    public int pointCount() {
        return pointCount;
    }

    public int blockCount() {
        return lines.length;
    }

    public boolean flag(int line, int point) {
        return flags[line].get(point);
    }

    public long autCount() {
        AtomicLong counter = new AtomicLong();
        Consumer<int[]> cons = _ -> counter.incrementAndGet();
        AutomorphismConsumerNew aut = new AutomorphismConsumerNew(this, cons);
        NautyAlgoNew.search(this, aut);
        return counter.get();
    }

    public PermutationGroup automorphisms() {
        List<int[]> res = new ArrayList<>();
        Consumer<int[]> cons = res::add;
        AutomorphismConsumer aut = new AutomorphismConsumer(this, cons);
        NautyAlgo.search(this, aut);
        return new PermutationGroup(res.toArray(int[][]::new));
    }

    public Liner derived(int pt) {
        List<int[]> result = new ArrayList<>();
        for (int[] line : lines) {
            int pos = Arrays.binarySearch(line, pt);
            if (pos < 0) {
                continue;
            }
            int[] bl = IntStream.concat(Arrays.stream(line, 0, pos),
                    Arrays.stream(line, pos + 1, line.length).map(i -> i - 1)).toArray();
            result.add(bl);
        }
        return new Liner(pointCount - 1, result.toArray(int[][]::new));
    }

    public Map<Map<Integer, Long>, Integer> fingerprint() {
        Map<Map<Integer, Long>, Integer> result = new HashMap<>();
        for (int pt = 0; pt < pointCount; pt++) {
            Liner lnr = derived(pt);
            Map<Integer, Long> freq = lnr.hyperbolicFreq();
            result.compute(freq, (_, v) -> v == null ? 1 : v + 1);
        }
        return result;
    }

    public List<InversivePlane> paraModifications() {
        GraphData gd = graphData();
        int b = blockCount();
        int v = pointCount;
        int k = lines[0].length;
        int r1 = ((v - 1) * (v - 2)) / ((k - 1) * (k - 2));
        int r2 = (v - 2) / (k - 2);
        int c1 = r1 - 1 - (k - 1) * (r2 - 1);
        int m = (v - k) / (k - 2);
        int numEdges = k * (k - 1) / 2;
        int n1 = k * c1;
        int n2 = numEdges * m;

        // Precompute edges of K_k
        int[] edgeU = new int[numEdges];
        int[] edgeV = new int[numEdges];
        int eIdx = 0;
        for (int u = 0; u < k; u++) {
            for (int w = u + 1; w < k; w++) {
                edgeU[eIdx] = u;
                edgeV[eIdx] = w;
                eIdx++;
            }
        }

        FixBS orbBlocks = new FixBS(b);
        for (int i = v; i < b + v; i++) {
            orbBlocks.set(gd.orbits()[i] - v);
        }

        List<InversivePlane> result = new ArrayList<>();
        Arrays.stream(orbBlocks.toArray()).parallel().forEach(bn -> {
            int[] B = lines[bn];
            FixBS bMask = flags[bn];

            int[] b1Idx = new int[n1];
            FixBS[] b1Trunc = new FixBS[n1];
            int[] b2Idx = new int[n2];
            FixBS[] b2Trunc = new FixBS[n2];

            int cnt1 = 0;
            int cnt2 = 0;
            for (int i = 0; i < b; i++) {
                if (i == bn) continue;
                int inter = bMask.intersection(flags[i]).cardinality();
                if (inter == 1) {
                    b1Idx[cnt1] = i;
                    FixBS trunc = flags[i].copy();
                    trunc.andNot(bMask);
                    b1Trunc[cnt1] = trunc;
                    cnt1++;
                } else if (inter == 2) {
                    b2Idx[cnt2] = i;
                    FixBS trunc = flags[i].copy();
                    trunc.andNot(bMask);
                    b2Trunc[cnt2] = trunc;
                    cnt2++;
                }
            }

            // Precompute B1 compatibility: |L_a' ∩ L_b'| <= 1
            boolean[][] compat = new boolean[n1][n1];
            for (int i = 0; i < n1; i++) {
                for (int j = i + 1; j < n1; j++) {
                    if (b1Trunc[i].intersection(b1Trunc[j]).cardinality() <= 1) {
                        compat[i][j] = compat[j][i] = true;
                    }
                }
            }

            // --- STEP 1: Find all resolutions of B2' ---
            Graph g2 = new Graph(n2);
            for (int i = 0; i < n2; i++) {
                for (int j = i + 1; j < n2; j++) {
                    if (!b2Trunc[i].intersects(b2Trunc[j])) {
                        g2.connect(i, j);
                    }
                }
            }
            List<FixBS> pClasses = new ArrayList<>();
            JNauty.instance().maximalCliques(g2, m, a -> pClasses.add(new FixBS(a)));

            int nPC = pClasses.size();
            Graph gRes = new Graph(nPC);
            for (int i = 0; i < nPC; i++) {
                for (int j = i + 1; j < nPC; j++) {
                    if (!pClasses.get(i).intersects(pClasses.get(j))) {
                        gRes.connect(i, j);
                    }
                }
            }
            List<FixBS> resolutions = new ArrayList<>();
            JNauty.instance().maximalCliques(gRes, numEdges, a -> resolutions.add(new FixBS(a)));

            // --- STEP 2: Map parallel classes to edges of K_k ---
            for (FixBS res : resolutions) {
                int[] resClasses = res.toArray();

                boolean[][] conflict = new boolean[numEdges][numEdges];
                for (int i = 0; i < numEdges; i++) {
                    int[] blocksI = pClasses.get(resClasses[i]).toArray();
                    for (int j = i + 1; j < numEdges; j++) {
                        int[] blocksJ = pClasses.get(resClasses[j]).toArray();
                        outer: for (int a : blocksI) {
                            for (int c : blocksJ) {
                                if (b2Trunc[a].intersection(b2Trunc[c]).cardinality() >= 2) {
                                    conflict[i][j] = conflict[j][i] = true;
                                    break outer;
                                }
                            }
                        }
                    }
                }

                int[] perm = new int[numEdges];
                boolean[] used = new boolean[numEdges];
                perm[0] = 0;
                used[0] = true;

                mapEdges(1, numEdges, edgeU, edgeV, conflict, perm, used, () -> {
                    @SuppressWarnings("unchecked")
                    List<FixBS>[] b2TruncByPt = IntStream.range(0, k)
                            .mapToObj(_ -> new ArrayList<FixBS>()).toArray(List[]::new);

                    for (int e = 0; e < numEdges; e++) {
                        int u = edgeU[e], w = edgeV[e];
                        for (int bi : pClasses.get(resClasses[perm[e]]).toArray()) {
                            b2TruncByPt[u].add(b2Trunc[bi]);
                            b2TruncByPt[w].add(b2Trunc[bi]);
                        }
                    }

                    // --- STEP 3: Partition B1' ---
                    solveB1(k, c1, n1, b1Trunc, compat, b2TruncByPt, chosen -> {
                        FixBS[] altInc = Arrays.stream(flags).map(FixBS::copy).toArray(FixBS[]::new);
                        for (int idx : b1Idx) altInc[idx].andNot(bMask);
                        for (int idx : b2Idx) altInc[idx].andNot(bMask);

                        for (int e = 0; e < numEdges; e++) {
                            int ptU = B[edgeU[e]], ptV = B[edgeV[e]];
                            for (int bi : pClasses.get(resClasses[perm[e]]).toArray()) {
                                altInc[b2Idx[bi]].set(ptU);
                                altInc[b2Idx[bi]].set(ptV);
                            }
                        }
                        for (int p = 0; p < k; p++) {
                            if (chosen[p] != null) {
                                for (int idx : chosen[p].toArray()) {
                                    altInc[b1Idx[idx]].set(B[p]);
                                }
                            }
                        }

                        InversivePlane altSys = new InversivePlane(altInc);
                        synchronized (result) {
                            result.add(altSys);
                        }
                    });
                });
            }
        });
        return result;
    }

    public List<InversivePlane> paraModificationsAlt() {
        List<InversivePlane> result = Collections.synchronizedList(new ArrayList<>());
        int v = pointCount;
        GraphData gd = graphData();
        int b = blockCount();
        FixBS orbBlocks = new FixBS(b);
        for (int i = v; i < b + v; i++) {
            orbBlocks.set(gd.orbits()[i] - v);
        }

        Map<Integer, List<int[]>> permCache = new ConcurrentHashMap<>();

        Arrays.stream(orbBlocks.toArray()).parallel().forEach(bi -> {
            int[] base = lines[bi];
            int k = base.length;
            int[] pos = new int[v];               // position of a point inside b, or -1
            Arrays.fill(pos, -1);
            for (int i = 0; i < k; i++) {
                pos[base[i]] = i;
            }

            // ---- groups: the blocks meeting b in 1 or 2 points --------------------------------------
            List<Integer> gl = new ArrayList<>();
            for (int j = 0; j < b; j++) {
                if (j == bi) continue;
                for (int p : lines[j]) {
                    if (pos[p] >= 0) { gl.add(j); break; }
                }
            }
            int n = gl.size();
            int[] blk = gl.stream().mapToInt(Integer::intValue).toArray();
            int[] tr = new int[n];                // original trace, as bitmask over positions in b
            int[][] out = new int[n][];           // outside part
            List<List<Integer>> through = new ArrayList<>();   // point x -> groups whose outside part has x
            for (int x = 0; x < v; x++) through.add(new ArrayList<>());
            for (int g = 0; g < n; g++) {
                int[] o = new int[k];
                int c = 0;
                for (int p : lines[blk[g]]) {
                    if (pos[p] >= 0) {
                        tr[g] |= 1 << pos[p];
                    } else {
                        o[c++] = p;
                        through.get(p).add(g);
                    }
                }
                out[g] = Arrays.copyOf(o, c);
                Arrays.sort(out[g]);
                if (Integer.bitCount(tr[g]) > 2) {
                    throw new IllegalArgumentException("blocks " + bi + " and " + blk[g] + " share >2 points");
                }
            }

            // "twins": for k = 4 two 2-point blocks {x,y,p,q}, {x,y,p',q'} can have the same outside part;
            // swapping their traces gives the same design, so the outside part gets an id
            Map<String, Integer> outIds = new HashMap<>();
            int[] outId = new int[n];
            for (int g = 0; g < n; g++) {
                outId[g] = outIds.computeIfAbsent(Arrays.toString(out[g]), _ -> outIds.size());
            }

            // |o(g) ∩ o(h)|, counted via the points they share
            byte[][] io = new byte[n][n];
            for (int x = 0; x < v; x++) {
                List<Integer> t = through.get(x);
                for (int a = 0; a < t.size(); a++) {
                    for (int c = a + 1; c < t.size(); c++) {
                        int g = t.get(a), h = t.get(c);
                        io[g][h]++;
                        io[h][g]++;
                    }
                }
            }

            // ---- vertices: (group, candidate trace) -------------------------------------------------
            int[] singles = new int[k];
            for (int p = 0; p < k; p++) singles[p] = 1 << p;
            int[] pairs = new int[k * (k - 1) / 2];
            for (int p = 0, c = 0; p < k; p++) {
                for (int q = p + 1; q < k; q++) pairs[c++] = (1 << p) | (1 << q);
            }
            int total = 0;
            for (int g = 0; g < n; g++) total += Integer.bitCount(tr[g]) == 1 ? k : pairs.length;
            int[] vg = new int[total];            // vertex -> group
            int[] vm = new int[total];            // vertex -> trace mask
            int[] origV = new int[n];             // group -> vertex carrying the original trace
            FixBS[] dom = new FixBS[n];         // group -> its candidate vertices
            for (int g = 0, u = 0; g < n; g++) {
                dom[g] = new FixBS(total);
                for (int m : Integer.bitCount(tr[g]) == 1 ? singles : pairs) {
                    vg[u] = g;
                    vm[u] = m;
                    if (m == tr[g]) origV[g] = u;
                    dom[g].set(u++);
                }
            }

            // ---- symmetry breaking: pin the blocks through an outside pair {x,y} --------------------
            // choose {x,y} with the fewest 2-point blocks through it (residual symmetry 2^m)
            int bestX = -1, bestY = -1, bestM = Integer.MAX_VALUE;
            int[] cnt2 = new int[v];
            for (int x = 0; x < v && bestM > 0; x++) {
                if (pos[x] >= 0) continue;
                Arrays.fill(cnt2, 0);
                for (int g : through.get(x)) {
                    if (Integer.bitCount(tr[g]) == 2) {
                        for (int y : out[g]) cnt2[y]++;
                    }
                }
                for (int y = x + 1; y < v; y++) {
                    if (pos[y] < 0 && cnt2[y] < bestM) {
                        bestM = cnt2[y];
                        bestX = x;
                        bestY = y;
                    }
                }
            }
            Map<Integer, List<int[]>> pinnedPairs = new HashMap<>();   // outside id -> pinned 2-point traces
            if (bestX >= 0) {
                for (int g : through.get(bestX)) {
                    if (Arrays.binarySearch(out[g], bestY) >= 0) {
                        dom[g].clear();
                        dom[g].set(origV[g]);
                        if (Integer.bitCount(tr[g]) == 2) {
                            pinnedPairs.computeIfAbsent(outId[g], _ -> new ArrayList<>()).add(new int[]{
                                    Integer.numberOfTrailingZeros(tr[g]), 31 - Integer.numberOfLeadingZeros(tr[g])});
                        }
                    }
                }
            }

            // ---- compatibility graph ----------------------------------------------------------------
            FixBS[] adj = new FixBS[total];
            for (int u = 0; u < total; u++) adj[u] = new FixBS(total);
            for (int u = 0; u < total; u++) {
                for (int w = u + 1; w < total; w++) {
                    int g = vg[u], h = vg[w];
                    if (g != h && Integer.bitCount(vm[u] & vm[w]) + io[g][h] <= 2
                            && (outId[g] != outId[h] || (vm[u] < vm[w]) == (tr[g] < tr[h]))) {  // twin order
                        adj[u].set(w);
                        adj[w].set(u);
                    }
                }
            }

            // ---- arc consistency: drop a candidate if some other block has no compatible candidate ----
            boolean changed = true;
            while (changed) {
                changed = false;
                for (int g = 0; g < n; g++) {
                    for (int u = dom[g].nextSetBit(0); u >= 0; u = dom[g].nextSetBit(u + 1)) {
                        for (int h = 0; h < n; h++) {
                            if (h != g && !adj[u].intersects(dom[h])) {
                                dom[g].clear(u);
                                changed = true;
                                break;
                            }
                        }
                    }
                    if (dom[g].isEmpty()) return;   // cannot happen: the original survives
                }
            }

            int[] fixed = new int[n];             // forced trace, or -1 if still free
            List<Integer> freeL = new ArrayList<>();
            for (int g = 0; g < n; g++) {
                if (dom[g].cardinality() == 1) {
                    fixed[g] = vm[dom[g].nextSetBit(0)];
                } else {
                    fixed[g] = -1;
                    freeL.add(g);
                }
            }
            if (freeL.isEmpty()) return;    // only the original design
            int[] free = freeL.stream().mapToInt(Integer::intValue).toArray();

            // ---- relabellings of b still to be factored out ----------------------------------------
            // relabellings of b that keep the pinned blocks (as a set): singletons stay fixed, each pinned
            // pair may be flipped, and pinned twins may be exchanged. Results are compared modulo these.
            List<int[]> perms = new ArrayList<>();
            perms.add(IntStream.range(0, k).toArray());
            for (List<int[]> cls : pinnedPairs.values()) {
                List<int[]> next = new ArrayList<>();
                for (int[] base0 : perms) {
                    for (int[] pi : permCache.computeIfAbsent(cls.size(),
                            sz -> Combinatorics.permutations(IntStream.range(0, sz).toArray()).toList())) {
                        for (int flip = 0; flip < 1 << cls.size(); flip++) {
                            int[] pm = base0.clone();
                            for (int i = 0; i < cls.size(); i++) {
                                int[] from = cls.get(i), to = cls.get(pi[i]);
                                boolean f = (flip >> i & 1) == 1;
                                pm[from[0]] = f ? to[1] : to[0];
                                pm[from[1]] = f ? to[0] : to[1];
                            }
                            next.add(pm);
                        }
                    }
                }
                perms = next;
            }
            List<int[]> relabels = perms;
            Set<Key> seen = new HashSet<>();
            seen.add(canonical(tr, outId, relabels, k));       // the original design is not reported
            Consumer<int[]> onSolution = s -> {   // s = chosen vertex ids, one per free block
                int[] asg = fixed.clone();
                for (int u : s) asg[vg[u]] = vm[u];
                if (!seen.add(canonical(asg, outId, relabels, k))) return;
                int[][] nb = new int[b][];
                for (int j = 0; j < b; j++) nb[j] = lines[j].clone();
                for (int g = 0; g < n; g++) {
                    int[] b2 = Arrays.copyOf(out[g], k);
                    int c = out[g].length;
                    for (int p = 0; p < k; p++) {
                        if ((asg[g] >> p & 1) == 1) b2[c++] = base[p];
                    }
                    Arrays.sort(b2);
                    nb[blk[g]] = b2;
                }
                result.add(new InversivePlane(nb));
            };

            FixBS all = new FixBS(total);
            for (int g : free) all.or(dom[g]);
            int[] verts = all.stream().toArray();
            int[] idx = new int[total];
            for (int i = 0; i < verts.length; i++) idx[verts[i]] = i;
            Graph gr = new Graph(verts.length);
            for (int i = 0; i < verts.length; i++) {
                FixBS nb = adj[verts[i]].copy();
                nb.and(all);
                for (int w = nb.nextSetBit(verts[i] + 1); w >= 0; w = nb.nextSetBit(w + 1)) {
                    gr.connect(i, idx[w]);
                }
            }
            JNauty.instance().maximalCliques(gr, free.length, a -> {
                int[] c = new FixBS(a).toArray();
                int[] s = new int[c.length];
                for (int i = 0; i < c.length; i++) s[i] = verts[c[i]];
                onSolution.accept(s);
            });
        });
        return result;
    }

    /** The modified blocks as sorted (outside id, trace) codes, minimized over the relabellings. */
    private static Key canonical(int[] asg, int[] outId, List<int[]> perms, int k) {
        int[] best = null;
        for (int[] pm : perms) {
            int[] img = new int[asg.length];
            for (int g = 0; g < asg.length; g++) {
                int m = 0;
                for (int p = 0; p < k; p++) {
                    if ((asg[g] >> p & 1) == 1) m |= 1 << pm[p];
                }
                img[g] = outId[g] << k | m;
            }
            Arrays.sort(img);
            if (best == null || Arrays.compare(img, best) < 0) best = img;
        }
        return new Key(best);
    }

    private record Key(int[] a) {
        @Override public boolean equals(Object o) { return o instanceof Key(int[] a1) && Arrays.equals(a, a1); }
        @Override public int hashCode() { return Arrays.hashCode(a); }
    }

    private void mapEdges(int pos, int numEdges, int[] edgeU, int[] edgeV,
                          boolean[][] conflict, int[] perm, boolean[] used, Runnable onValid) {
        if (pos == numEdges) {
            onValid.run();
            return;
        }
        int u = edgeU[pos], v = edgeV[pos];
        for (int c = 0; c < numEdges; c++) {
            if (used[c]) continue;
            boolean ok = true;
            for (int prev = 0; prev < pos; prev++) {
                if (edgeU[prev] == u || edgeU[prev] == v || edgeV[prev] == u || edgeV[prev] == v) {
                    if (conflict[perm[prev]][c]) {
                        ok = false;
                        break;
                    }
                }
            }
            if (ok) {
                perm[pos] = c;
                used[c] = true;
                mapEdges(pos + 1, numEdges, edgeU, edgeV, conflict, perm, used, onValid);
                used[c] = false;
            }
        }
    }

    private void solveB1(int k, int c1, int n1, FixBS[] b1Trunc, boolean[][] compat, List<FixBS>[] b2TruncByPt, Consumer<FixBS[]> onSolution) {
        if (c1 == 0) {
            onSolution.accept(new FixBS[k]);
            return;
        }

        List<FixBS> allCliques = new ArrayList<>();
        List<Integer> cliqueOwner = new ArrayList<>();

        for (int p = 0; p < k; p++) {
            List<Integer> adm = new ArrayList<>();
            for (int i = 0; i < n1; i++) {
                boolean ok = true;
                for (FixBS mTrunc : b2TruncByPt[p]) {
                    if (b1Trunc[i].intersection(mTrunc).cardinality() >= 2) {
                        ok = false;
                        break;
                    }
                }
                if (ok) adm.add(i);
            }
            if (adm.size() < c1) return;

            Graph gp = new Graph(adm.size());
            for (int i = 0; i < adm.size(); i++) {
                for (int j = i + 1; j < adm.size(); j++) {
                    if (compat[adm.get(i)][adm.get(j)]) {
                        gp.connect(i, j);
                    }
                }
            }

            List<FixBS> pCliques = new ArrayList<>();
            JNauty.instance().maximalCliques(gp, c1, a -> {
                FixBS set = new FixBS(a);
                FixBS mapped = new FixBS(n1);
                for (int idx = set.nextSetBit(0); idx >= 0; idx = set.nextSetBit(idx + 1)) {
                    mapped.set(adm.get(idx));
                }
                pCliques.add(mapped);
            });
            if (pCliques.isEmpty()) return;

            for (FixBS cl : pCliques) {
                allCliques.add(cl);
                cliqueOwner.add(p);
            }
        }

        int ncl = allCliques.size();
        Graph gFinal = new Graph(ncl);
        for (int i = 0; i < ncl; i++) {
            for (int j = i + 1; j < ncl; j++) {
                if (!cliqueOwner.get(i).equals(cliqueOwner.get(j)) && !allCliques.get(i).intersects(allCliques.get(j))) {
                    gFinal.connect(i, j);
                }
            }
        }

        List<FixBS> pList = new ArrayList<>();
        JNauty.instance().maximalCliques(gFinal, k, a -> pList.add(new FixBS(a)));

        for (FixBS sol : pList) {
            FixBS[] chosen = new FixBS[k];
            for (int clIdx : sol.toArray()) {
                chosen[cliqueOwner.get(clIdx)] = allCliques.get(clIdx);
            }
            onSolution.accept(chosen);
        }
    }

    @Override
    public int vCount() {
        return pointCount + lines.length;
    }

    @Override
    public int vColor(int idx) {
        return idx < pointCount ? 0 : 1;
    }

    @Override
    public boolean edge(int a, int b) {
        if (a < pointCount) {
            return b >= pointCount && flags[b - pointCount].get(a);
        } else {
            return b < pointCount && flags[a - pointCount].get(b);
        }
    }

    public GraphData graphData() {
        if (gd == null) {
            gd = JNauty.instance().traces(this);
        }
        return gd;
    }
}
