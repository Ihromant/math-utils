package ua.ihromant.mathutils.g;

import ua.ihromant.mathutils.QuickFind;
import ua.ihromant.mathutils.group.Group;
import ua.ihromant.mathutils.group.SubGroup;
import ua.ihromant.mathutils.util.FixBS;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public class GSpaceTr {
    private final Group group;
    private final GCosets[] cosets;
    private final int[] oBeg;
    private final int[] orbIdx;
    private final int v;
    private final int k;
    private final int[][] cayley;
    private final OrbitFilter[] projections;
    private final int[] diffMap;
    private final FixBS[][] preImages;
    private final StateTr[][][] statesCache;

    private final int[][] auths;

    public GSpaceTr(int k, Group group, boolean genAuths, int[][] comps) {
        this(k, group.asTable(), genAuths, sgs(group, comps));
    }

    public GSpaceTr(int k, Group group, boolean genAuths, int... comps) {
        this(k, group.asTable(), genAuths, sgs(group, comps));
    }

    private static SubGroup[] sgs(Group gr, int[][] comps) {
        Map<Integer, List<SubGroup>> subGroups = gr.asTable().subsByConjugation();
        //System.out.println(subGroups.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().size())));
        return Arrays.stream(comps).map(pr -> subGroups.get(pr[0]).get(pr[1])).toArray(SubGroup[]::new);
    }

    private static SubGroup[] sgs(Group gr, int... comps) {
        List<SubGroup> subGroups = gr.asTable().subGroups();
        return Arrays.stream(comps).mapToObj(sz -> subGroups.stream().filter(sg -> sg.order() == sz).findAny().orElseThrow()).toArray(SubGroup[]::new);
    }

    public GSpaceTr(int k, Group table, boolean genAuths, SubGroup... subs) {
        this.group = table;
        this.k = k;
        this.cosets = new GCosets[subs.length];
        this.oBeg = new int[subs.length];
        int min = 0;
        for (int i = 0; i < subs.length; i++) {
            oBeg[i] = min;
            GCosets conf = new GCosets(subs[i]);
            this.cosets[i] = conf;
            min = min + conf.cosetCount();
        }
        this.v = min;
        this.orbIdx = new int[v];
        for (int i = 0; i < oBeg.length; i++) {
            int beg = oBeg[i];
            int sz = (i == oBeg.length - 1 ? v : oBeg[i + 1]) - beg;
            for (int j = 0; j < sz; j++) {
                orbIdx[beg + j] = i;
            }
        }
        int gOrd = table.order();
        FixBS inter = new FixBS(gOrd);
        inter.set(0, gOrd);
        for (SubGroup sub : subs) {
            for (int x = 0; x < gOrd; x++) {
                FixBS conj = new FixBS(gOrd);
                for (int h : sub.arr()) {
                    conj.set(table.op(table.inv(x), table.op(h, x)));
                }
                inter.and(conj);
            }
        }
        if (inter.cardinality() != 1) {
            throw new IllegalArgumentException("Non empty intersection " + inter);
        }
        this.cayley = new int[gOrd][v];
        for (int g = 0; g < gOrd; g++) {
            for (int x = 0; x < v; x++) {
                cayley[g][x] = applyByDef(g, x);
            }
        }
        QuickFind qf = new QuickFind(v * v * v);
        this.preImages = new FixBS[v][v];
        for (int x1 = 0; x1 < v; x1++) {
            for (int g = 0; g < gOrd; g++) {
                int gx1 = cayley[g][x1];
                for (int x2 = 0; x2 < v; x2++) {
                    int gx2 = cayley[g][x2];
                    for (int x3 = 0; x3 < v; x3++) {
                        int gx3 = cayley[g][x3];
                        qf.union(to(x1, x2, x3), to(gx1, gx2, gx3));
                    }
                }
                if (preImages[gx1][x1] == null) {
                    preImages[gx1][x1] = new FixBS(gOrd);
                }
                preImages[gx1][x1].set(g);
            }
        }
        FixBS emptyFilter = new FixBS(v * v * v);
        for (int i = 0; i < v; i++) {
            for (int j = 0; j < v; j++) {
                emptyFilter.set(to(i, i, j));
                emptyFilter.set(to(i, j, i));
                emptyFilter.set(to(j, i, i));
            }
        }
        FixBS[] differences = qf.components().stream().filter(c -> !c.intersects(emptyFilter)).toArray(FixBS[]::new);
        this.diffMap = new int[v * v * v];
        int sz = differences.length;
        this.projections = IntStream.range(0, sz)
                .mapToObj(_ -> new OrbitFilter(IntStream.range(0, oBeg.length)
                        .mapToObj(_ -> new FixBS(v * v))
                        .toArray(FixBS[]::new)))
                .toArray(OrbitFilter[]::new);
        for (int i = 0; i < sz; i++) {
            FixBS comp = differences[i];
            for (int val = comp.nextSetBit(0); val >= 0; val = comp.nextSetBit(val + 1)) {
                diffMap[val] = i;
            }
            for (int oi = 0; oi < oBeg.length; oi++) {
                int beg = oBeg[oi];
                int from = beg * v * v;
                int to = (beg + 1) * v * v;
                for (int tr = comp.nextSetBit(from); tr >= 0 && tr < to; tr = comp.nextSetBit(tr + 1)) {
                    projections[i].filters()[oi].set(tr - from);
                }
            }
        }
        for (int i = 0; i < v; i++) {
            for (int j = 0; j < v; j++) {
                diffMap[to(i, i, j)] = -1;
                diffMap[to(i, j, i)] = -1;
                diffMap[to(j, i, i)] = -1;
            }
        }

        OrbitFilter empty = emptyOf();
        this.statesCache = new StateTr[oBeg.length][v][v];
        for (int oi = 0; oi < oBeg.length; oi++) {
            int fst = oBeg[oi];
            for (int snd = fst + 1; snd < v; snd++) {
                for (int trd = snd + 1; trd < v; trd++) {
                    statesCache[oi][snd][trd] = Objects.requireNonNull(
                            new StateTr(FixBS.of(v, fst), FixBS.of(gOrd, 0), new FixBS(sz), new int[sz][], 1)
                                    .acceptElem(this, empty, snd)).acceptElem(this, empty, trd);
                }
            }
        }

        if (genAuths) {
            this.auths = genAuthsNew();
        } else {
            this.auths = new int[0][];
        }
    }

    public int to(int p1, int p2, int p3) {
        return p1 * v * v + p2 * v + p3;
    }

    private int[][] genAuthsNew() {
        List<int[]> auths = Collections.synchronizedList(new ArrayList<>());
        int[][] grAuths = group.auth();
        FixBS availableOrbits = new FixBS(cosets.length);
        availableOrbits.set(0, cosets.length);
        int[] base = new int[v];
        Arrays.fill(base, -1);
        recur(base, 0, availableOrbits, bm -> Arrays.stream(grAuths).forEach(auth -> {
            int[] mapping = bm.clone();
            for (int g = 0; g < group.order(); g++) {
                for (int t : oBeg) {
                    int from = apply(g, t);
                    int to = apply(auth[g], bm[t]);
                    int prev = mapping[from];
                    if (prev < 0) {
                        mapping[from] = to;
                    } else {
                        if (prev != to) {
                            return;
                        }
                    }
                }
            }
            auths.add(mapping);
        }));
        return auths.toArray(int[][]::new);
    }

    private void recur(int[] curr, int orbit, FixBS availableOrbits, Consumer<int[]> cons) {
        if (orbit == cosets.length) {
            cons.accept(curr);
            return;
        }
        GCosets from = cosets[orbit];
        int oLen = from.cosetCount();
        int start = oBeg[orbit];
        for (int orb = availableOrbits.nextSetBit(0); orb >= 0; orb = availableOrbits.nextSetBit(orb + 1)) {
            GCosets coset = cosets[orb];
            if (coset.cosetCount() != oLen) {
                continue;
            }
            FixBS nextAvailable = availableOrbits.copy();
            nextAvailable.clear(orb);
            int beg = oBeg[orb];
            if (orbit < 3) {
                IntStream.range(0, oLen).parallel().forEach(i -> {
                    int[] nextCurr = curr.clone();
                    nextCurr[start] = beg + i;
                    recur(nextCurr, orbit + 1, nextAvailable, cons);
                });
            } else {
                for (int i = 0; i < oLen; i++) {
                    int[] nextCurr = curr.clone();
                    nextCurr[start] = beg + i;
                    recur(nextCurr, orbit + 1, nextAvailable, cons);
                }
            }
        }
    }

    public int v() {
        return v;
    }

    public int k() {
        return k;
    }

    public int gOrd() {
        return group.order();
    }

    public int authLength() {
        return auths.length;
    }

    public int[] auth(int i) {
        return auths[i];
    }

    public OrbitFilter emptyOf() {
        int ol = oBeg.length;
        FixBS[] arr = new FixBS[ol];
        for (int oi = 0; oi < ol; oi++) {
            int beg = oBeg[oi];
            FixBS f = new FixBS(v * v);
            for (int y = 0; y < v; y++) {
                f.set(beg * v + y);
                f.set(y * v + beg);
                f.set(y * v + y);
            }
            arr[oi] = f;
        }
        return new OrbitFilter(arr);
    }

    public int diffLength() {
        return projections.length;
    }

    public OrbitFilter projection(int i) {
        return projections[i];
    }

    public int oBeg(int oIdx) {
        return oBeg[oIdx];
    }

    public int orbIdx(int x) {
        return orbIdx[x];
    }

    public int diffIdx(int x, int y, int z) {
        int xyz = x * v * v + y * v + z;
        return diffMap[xyz];
    }

    public int diffIdx(int xyz) {
        return diffMap[xyz];
    }

    public FixBS preImage(int from, int to) {
        return preImages[to][from];
    }

    public StateTr forInitial(int fst, int snd, int trd) {
        return statesCache[orbIdx[fst]][snd][trd];
    }

    private int applyByDef(int g, int x) {
        int idx = orbIdx[x];
        int g1 = xToG(x);
        return gToX(group.op(g, g1), idx);
    }

    private int xToG(int x) {
        int idx = orbIdx[x];
        int xCos = x - oBeg[idx];
        return cosets[idx].xToG(xCos);
    }

    private int gToX(int g, int orbIdx) {
        return cosets[orbIdx].gToX(g) + oBeg[orbIdx];
    }

    public int apply(int g, int x) {
        return cayley[g][x];
    }

    public Stream<int[]> blocks(FixBS block) {
        Set<FixBS> set = new HashSet<>(2 * group.order());
        List<int[]> res = new ArrayList<>();
        for (int g = 0; g < group.order(); g++) {
            FixBS fbs = new FixBS(v);
            for (int x = block.nextSetBit(0); x >= 0; x = block.nextSetBit(x + 1)) {
                fbs.set(apply(g, x));
            }
            if (set.add(fbs)) {
                res.add(fbs.toArray());
            }
        }
        return res.stream();
    }

    public Stream<int[]> blocks(int[] block) {
        Set<FixBS> set = new HashSet<>(2 * group.order());
        List<int[]> res = new ArrayList<>();
        for (int g = 0; g < group.order(); g++) {
            FixBS fbs = mapBlock(block, g);
            if (set.add(fbs)) {
                res.add(fbs.toArray());
            }
        }
        return res.stream();
    }

    public FixBS mapBlock(FixBS block, int g) {
        FixBS fbs = new FixBS(v);
        for (int x = block.nextSetBit(0); x >= 0; x = block.nextSetBit(x + 1)) {
            fbs.set(apply(g, x));
        }
        return fbs;
    }

    public FixBS mapBlock(int[] block, int g) {
        FixBS fbs = new FixBS(v);
        for (int x : block) {
            fbs.set(apply(g, x));
        }
        return fbs;
    }

    public FixBS evenDiffs() {
        FixBS result = new FixBS(projections.length);
        for (int fst : oBeg) {
            for (int snd = fst + 1; snd < v; snd++) {
                for (int trd = snd + 1; trd < v; trd++) {
                    FixBS fbs = new FixBS(projections.length);
                    fbs.set(diffIdx(fst, snd, trd));
                    fbs.set(diffIdx(fst, trd, snd));
                    fbs.set(diffIdx(snd, fst, trd));
                    fbs.set(diffIdx(snd, trd, fst));
                    fbs.set(diffIdx(trd, fst, snd));
                    fbs.set(diffIdx(trd, snd, fst));
                    if (fbs.cardinality() < 6 || preImage(fst, fst).intersection(preImage(snd, snd)).intersection(preImage(trd, trd)).cardinality() > 1) {
                        result.or(fbs);
                    }
                }
            }
        }
        return result;
    }

    public boolean minimal(FixBS block) {
        return Arrays.stream(auths).parallel().allMatch(auth -> {
            FixBS alt = new FixBS(v);
            for (int el = block.nextSetBit(0); el >= 0; el = block.nextSetBit(el + 1)) {
                alt.set(auth[el]);
            }
            return alt.compareTo(block) >= 0;
        });
    }

    public boolean minimal(StateTr[] states) {
        FixBS[] blocks = Arrays.stream(states).map(StateTr::block).sorted().toArray(FixBS[]::new);
        ex: for (int[] auth : auths) {
            FixBS[] altBlocks = new FixBS[blocks.length];
            for (int i = 0; i < blocks.length; i++) {
                FixBS block = blocks[i];
                FixBS alt = new FixBS(v);
                for (int el = block.nextSetBit(0); el >= 0; el = block.nextSetBit(el + 1)) {
                    alt.set(auth[el]);
                }
                altBlocks[i] = alt;
            }
            Arrays.sort(altBlocks);
            for (int i = 0; i < blocks.length; i++) {
                int cmp = altBlocks[i].compareTo(blocks[i]);
                if (cmp < 0) {
                    return false;
                }
                if (cmp > 0) {
                    continue ex;
                }
            }
        }
        return true;
    }

    public boolean parMinimal(StateTr[] states) {
        FixBS[] blocks = Arrays.stream(states).map(StateTr::block).sorted().toArray(FixBS[]::new);
        return Arrays.stream(auths).parallel().allMatch(auth -> {
            FixBS[] altBlocks = new FixBS[blocks.length];
            for (int i = 0; i < blocks.length; i++) {
                FixBS block = blocks[i];
                FixBS alt = new FixBS(v);
                for (int el = block.nextSetBit(0); el >= 0; el = block.nextSetBit(el + 1)) {
                    alt.set(auth[el]);
                }
                altBlocks[i] = alt;
            }
            Arrays.sort(altBlocks);
            for (int i = 0; i < blocks.length; i++) {
                int cmp = altBlocks[i].compareTo(blocks[i]);
                if (cmp < 0) {
                    return false;
                }
                if (cmp > 0) {
                    return true;
                }
            }
            return true;
        });
    }

    public StateTr[] getStabilized() {
        int b = v * (v - 1) * (v - 2) / k / (k - 1) / (k - 2);
        List<SubGroup> sgs = group.subGroups();

        Map<FixBS, StateTr> states = new ConcurrentHashMap<>();
        sgs.parallelStream().forEach(sg -> {
            if (sg.order() == 1 || group.order() / sg.order() > b) {
                return;
            }
            Consumer<FixBS> cons = fbs -> {
                StateTr state = checkCorrect(fbs, sg.elems());
                if (state != null) {
                    states.putIfAbsent(fbs, state);
                }
            };
            subStabilized(sg, cons);
        });
        return states.values().toArray(StateTr[]::new);
    }

    private List<int[]> cosets(SubGroup sg) {
        List<int[]> cosets = new ArrayList<>();
        ex: for (int x = 0; x < v; x++) {
            FixBS coset = new FixBS(v);
            for (int g : sg.arr()) {
                int app = apply(g, x);
                if (app < x) {
                    continue ex;
                }
                coset.set(app);
            }
            if (coset.cardinality() <= k) {
                cosets.add(coset.toArray());
            }
        }
        return cosets;
    }

    private void subStabilized(SubGroup sg, Consumer<FixBS> cons) {
        List<int[]> cosets = cosets(sg);
        int[] initial = IntStream.range(0, cosets.size()).filter(i -> Arrays.stream(oBeg)
                .anyMatch(ob -> Arrays.binarySearch(cosets.get(i), ob) >= 0)).toArray();
        for (int i : initial) {
            int[] fst = cosets.get(i);
            FixBS fbs = FixBS.of(v, fst);
            if (fst.length == k) {
                cons.accept(fbs);
                continue;
            }
            findStab(cosets, i, fbs, cons);
        }
    }

    private void findStab(List<int[]> cosets, int idx, FixBS state, Consumer<FixBS> cons) {
        int card = state.cardinality();
        if (card == k) {
            cons.accept(state);
            return;
        }
        for (int i = idx + 1; i < cosets.size(); i++) {
            int[] cos = cosets.get(i);
            if (card + cos.length > k) {
                continue;
            }
            FixBS nextSt = state.copy();
            for (int el : cos) {
                nextSt.set(el);
            }
            findStab(cosets, i, nextSt, cons);
        }
    }

    private StateTr checkCorrect(FixBS block, FixBS stab) {
        Map<Integer, FixBS> coveredDiffs = new HashMap<>();
        FixBS diffSet = new FixBS(diffLength());
        FixBS stabilizer = new FixBS(group.order());
        for (int g = 0; g < group.order(); g++) {
            FixBS fbs = mapBlock(block, g);
            int cmp = fbs.compareTo(block);
            if (cmp < 0) {
                return null;
            }
            if (cmp == 0) {
                stabilizer.set(g);
            }
            for (int i = fbs.nextSetBit(0); i >= 0; i = fbs.nextSetBit(i + 1)) {
                for (int j = fbs.nextSetBit(i + 1); j >= 0; j = fbs.nextSetBit(j + 1)) {
                    for (int k = fbs.nextSetBit(j + 1); k >= 0; k = fbs.nextSetBit(k + 1)) {
                        FixBS prev = coveredDiffs.put(i * v * v + j * v + k, fbs);
                        if (prev != null && !prev.equals(fbs)) {
                            return null;
                        }
                        diffSet.set(diffIdx(i, j, k));
                        diffSet.set(diffIdx(i, k, j));
                        diffSet.set(diffIdx(j, i, k));
                        diffSet.set(diffIdx(j, k, i));
                        diffSet.set(diffIdx(k, i, j));
                        diffSet.set(diffIdx(k, j, i));
                    }
                }
            }
        }
        if (!stab.equals(stabilizer)) {
            return null;
        }
        return new StateTr(block, stabilizer, diffSet, new int[0][], block.cardinality());
    }
}
