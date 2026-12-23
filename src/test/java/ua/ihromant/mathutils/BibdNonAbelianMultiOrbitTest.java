package ua.ihromant.mathutils;

import org.junit.jupiter.api.Test;
import ua.ihromant.mathutils.group.GapGroup;
import ua.ihromant.mathutils.group.Group;
import ua.ihromant.mathutils.group.GroupIndex;
import ua.ihromant.mathutils.group.SubGroup;
import ua.ihromant.mathutils.group.TableGroup;
import ua.ihromant.mathutils.util.FixBS;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public class BibdNonAbelianMultiOrbitTest {

    public record MultiOrbitDesign(FixBS[] finiteBlocks, FixBS fixedBlock, FixBS mixedBlock, int[] cosetOf) {}

    @Test
    public void testOrder105() throws IOException {
        runCase(105, 1, 6);
    }

    @Test
    public void testOrder135() throws IOException {
        for (int idx = 1; idx <= 5; idx++) {
            runCase(135, idx, 6);
        }
    }

    private static void runCase(int ord, int idx, int k) throws IOException {
        GapGroup gg = GroupIndex.gapGroup(ord, idx);
        Group group = gg.group();
        TableGroup table = group.asTable();
        AtomicInteger dfCount = new AtomicInteger();
        Set<FixBS> canons = ConcurrentHashMap.newKeySet();
        long t0 = System.nanoTime();
        solve(table, k, des -> {
            dfCount.incrementAndGet();
            Liner lnr = generateLiner(table, k, des);
            canons.add(lnr.smallCanon());
        });
        double sec = (System.nanoTime() - t0) / 1e9;
        System.out.printf("MultiOrbit (%d,%d) %-18s k=%d (orbits %d,%d,1) | DF=%-4d Iso=%-4d | %.3fs%n",
                ord, idx, group.name(), k, ord, k - 1, dfCount.get(), canons.size(), sec);
    }

    public static Liner generateLiner(TableGroup table, int k, MultiOrbitDesign des) {
        int ord = table.order();
        int v = ord + k;
        int fixedPt = ord + k - 1;
        List<int[]> lines = new ArrayList<>();

        for (FixBS block : des.finiteBlocks()) {
            Set<FixBS> set = new HashSet<>(ord);
            for (int i = 0; i < ord; i++) {
                FixBS fbs = new FixBS(v);
                for (int el = block.nextSetBit(0); el >= 0; el = block.nextSetBit(el + 1)) {
                    fbs.set(table.op(i, el));
                }
                if (set.add(fbs)) {
                    lines.add(fbs.toArray());
                }
            }
        }

        Set<FixBS> fixedSet = new HashSet<>(ord);
        for (int i = 0; i < ord; i++) {
            FixBS fbs = new FixBS(v);
            for (int el = des.fixedBlock().nextSetBit(0); el >= 0; el = des.fixedBlock().nextSetBit(el + 1)) {
                fbs.set(table.op(i, el));
            }
            fbs.set(fixedPt);
            if (fixedSet.add(fbs)) {
                lines.add(fbs.toArray());
            }
        }

        int[] cosetOf = des.cosetOf();
        Set<FixBS> mixedSet = new HashSet<>(ord);
        for (int i = 0; i < ord; i++) {
            FixBS fbs = new FixBS(v);
            for (int el = des.mixedBlock().nextSetBit(0); el >= 0; el = des.mixedBlock().nextSetBit(el + 1)) {
                fbs.set(table.op(i, el));
            }
            fbs.set(ord + cosetOf[i]);
            if (mixedSet.add(fbs)) {
                lines.add(fbs.toArray());
            }
        }

        lines.add(IntStream.range(ord, v).toArray());
        return new Liner(v, lines.toArray(int[][]::new));
    }

    private record InitialClique(StabState fixedBlock, StabState[] shortBlocks, int[][] stab) {}

    private record MixedTask(InitialClique ic, FixBS baseFilter, FixBS mixedBlock, int[][] mStab, int bn) {}

    private record FirstBlockTask(MixedTask mt, FixBS baseFilter, int[] firstBlock) {}

    private static void solve(TableGroup table, int k, Consumer<MultiOrbitDesign> cons) {
        int ord = table.order();
        int mk = k - 1;
        int mixedDiffs = mk * (mk - 1);
        int mod = k * (k - 1);
        int[][] allAuths = table.auth();
        List<SubGroup> normalSubs = canonicalNormalSubgroups(table, mk, allAuths);
        if (normalSubs.isEmpty()) {
            return;
        }
        FixBS orderTwo = orderTwo(table);
        StabState[] fixedShorts = getFixedShorts(k, table);
        if (fixedShorts.length == 0) {
            return;
        }
        Arrays.sort(fixedShorts, Comparator.comparing(StabState::block));
        StabState[] stabilized = getStabilizedAlt(k, table);
        Arrays.sort(stabilized, Comparator.comparing(StabState::block));
        FixBS[][] sqMask = buildSqMask(table);
        int[] trivial = IntStream.range(0, ord).toArray();

        for (SubGroup normalSub : normalSubs) {
            long t0 = System.nanoTime();
            int[][] nAuths = stabilizerOfSubgroup(normalSub.elems(), allAuths, ord);
            FixBS[] cosets = normalSub.rightCosets();
            int[] cosetOf = new int[ord];
            for (int ci = 0; ci < cosets.length; ci++) {
                for (int x = cosets[ci].nextSetBit(0); x >= 0; x = cosets[ci].nextSetBit(x + 1)) {
                    cosetOf[x] = ci;
                }
            }
            int[][] authOnStab = buildAuthOnStab(stabilized, nAuths, table);

            AtomicLong rawCliques = new AtomicLong();
            AtomicLong passedFilter = new AtomicLong();
            List<InitialClique> initial = Collections.synchronizedList(new ArrayList<>());

            for (StabState fixedSt : fixedShorts) {
                int[] shStabIdx = canonicalSingleBlockStab(fixedSt.block, nAuths, table);
                if (shStabIdx == null) {
                    continue;
                }
                FixBS afterShort = orderTwo.diff(fixedSt.filter);
                int shortCard = fixedSt.fCard;
                if (ord - 1 - shortCard >= mixedDiffs
                        && (ord - 1 - shortCard - mixedDiffs) % mod == 0
                        && afterShort.isEmpty()) {
                    initial.add(new InitialClique(fixedSt, new StabState[0], selectAuths(nAuths, shStabIdx)));
                }
                int[] suitable = IntStream.range(0, stabilized.length)
                        .filter(i -> !stabilized[i].filter.intersects(fixedSt.filter))
                        .toArray();
                if (suitable.length == 0) {
                    continue;
                }
                for (int pos = 0; pos < suitable.length; pos++) {
                    int fstIdx = suitable[pos];
                    if (!isMinimalInOrbit(fstIdx, shStabIdx, authOnStab)) {
                        continue;
                    }
                    StabState fst = stabilized[fstIdx];
                    FixBS fstOrd2 = afterShort.diff(fst.filter);
                    int fstCrd = shortCard + fst.fCard;
                    if (ord - 1 - fstCrd >= mixedDiffs
                            && (ord - 1 - fstCrd - mixedDiffs) % mod == 0
                            && fstOrd2.isEmpty()) {
                        int[] cliqueStabIdx = cliqueStabilizer(new int[]{fstIdx}, 1, shStabIdx, authOnStab);
                        if (cliqueStabIdx != null) {
                            initial.add(new InitialClique(fixedSt, new StabState[]{fst},
                                    selectAuths(nAuths, cliqueStabIdx)));
                        }
                    }
                    int[] suitableOne = Arrays.stream(suitable, pos + 1, suitable.length)
                            .filter(j -> !fst.filter.intersects(stabilized[j].filter))
                            .toArray();
                    if (suitableOne.length == 0) {
                        continue;
                    }
                    int[] fstStabIdx = Arrays.stream(shStabIdx)
                            .filter(a -> authOnStab[a][fstIdx] == fstIdx)
                            .toArray();
                    IntStream.range(0, suitableOne.length).parallel().forEach(pos2 -> {
                        int sndIdx = suitableOne[pos2];
                        if (!isMinimalInOrbit(sndIdx, fstStabIdx, authOnStab)) {
                            return;
                        }
                        StabState snd = stabilized[sndIdx];
                        FixBS sndOrd2 = fstOrd2.diff(snd.filter);
                        int sndCrd = fstCrd + snd.fCard;
                        if (ord - 1 - sndCrd >= mixedDiffs
                                && (ord - 1 - sndCrd - mixedDiffs) % mod == 0
                                && sndOrd2.isEmpty()) {
                            int[] cliqueStabIdx = cliqueStabilizer(new int[]{fstIdx, sndIdx}, 2, shStabIdx, authOnStab);
                            if (cliqueStabIdx != null) {
                                initial.add(new InitialClique(fixedSt, new StabState[]{fst, snd},
                                        selectAuths(nAuths, cliqueStabIdx)));
                            }
                        }
                        int[] suitableTwo = Arrays.stream(suitableOne, pos2 + 1, suitableOne.length)
                                .filter(j -> !snd.filter.intersects(stabilized[j].filter))
                                .toArray();
                        int m = suitableTwo.length;
                        if (m == 0) {
                            return;
                        }
                        FixBS[] compat = new FixBS[m];
                        for (int i = 0; i < m; i++) {
                            FixBS ci = new FixBS(m);
                            FixBS fi = stabilized[suitableTwo[i]].filter;
                            for (int j = i + 1; j < m; j++) {
                                if (!fi.intersects(stabilized[suitableTwo[j]].filter)) {
                                    ci.set(j);
                                }
                            }
                            compat[i] = ci;
                        }
                        FixBS[] coversInv = new FixBS[ord];
                        for (int inv = sndOrd2.nextSetBit(0); inv >= 0; inv = sndOrd2.nextSetBit(inv + 1)) {
                            FixBS ci = new FixBS(m);
                            for (int i = 0; i < m; i++) {
                                if (stabilized[suitableTwo[i]].filter.get(inv)) {
                                    ci.set(i);
                                }
                            }
                            coversInv[inv] = ci;
                        }
                        int maxDepth = ord / (k - 1) + 2;
                        FixBS[] avail = new FixBS[maxDepth];
                        FixBS[] rems = new FixBS[maxDepth];
                        for (int d = 0; d < maxDepth; d++) {
                            avail[d] = new FixBS(m);
                            rems[d] = new FixBS(ord);
                        }
                        avail[0].set(0, m);
                        rems[0].copyFrom(sndOrd2);
                        FixBS invTmp = new FixBS(m);
                        int[] cliqueIdx = new int[maxDepth + 2];
                        cliqueIdx[0] = fstIdx;
                        cliqueIdx[1] = sndIdx;
                        long[] counts = new long[2];
                        dfsCliques(0, 2, sndCrd, mixedDiffs, suitableTwo, compat, coversInv, invTmp,
                                avail, rems, cliqueIdx, stabilized, ord, k, fixedSt, shStabIdx,
                                authOnStab, nAuths, initial, counts);
                        rawCliques.addAndGet(counts[0]);
                        passedFilter.addAndGet(counts[1]);
                    });
                }
            }
            long t1 = System.nanoTime();
            if (initial.isEmpty()) {
                continue;
            }

            List<MixedTask> mixedTasks = Collections.synchronizedList(new ArrayList<>());
            initial.stream().parallel().forEach(ic -> {
                FixBS ftr = ic.fixedBlock.filter.copy();
                for (StabState st : ic.shortBlocks) {
                    ftr.or(st.filter);
                }
                int bn = (ord - 1 - ftr.cardinality() - mixedDiffs) / mod;
                findMixedBlocks(table, sqMask, ftr, mk, cosets, cosetOf, ic.stab, mBlock -> {
                    FixBS mBS = FixBS.of(ord, mBlock);
                    int[][] mStab = blockStabilizerIfCanonical(mBS, ic.stab, table);
                    if (mStab == null) {
                        return;
                    }
                    if (bn == 0) {
                        FixBS[] fin = Arrays.stream(ic.shortBlocks)
                                .map(StabState::block)
                                .sorted()
                                .toArray(FixBS[]::new);
                        cons.accept(new MultiOrbitDesign(fin, ic.fixedBlock.block, mBS, cosetOf));
                    } else {
                        FixBS nextFtr = ftr.copy();
                        addBlockDiffs(table, mBlock, nextFtr);
                        mixedTasks.add(new MixedTask(ic, nextFtr, mBS, mStab, bn));
                    }
                });
            });
            long t2 = System.nanoTime();

            List<FirstBlockTask> firstTasks = Collections.synchronizedList(new ArrayList<>());
            mixedTasks.stream().parallel().forEach(mt -> {
                FullState firstState = FullState.forFirstBlock(table, sqMask, mt.baseFilter, k);
                if (firstState == null) {
                    return;
                }
                int[][][] authsToSmall = mt.mStab.length > 1
                        ? buildAuthsToSmall(mt.mStab, ord, firstState.design[0][1])
                        : null;
                int[] rel = authsToSmall != null ? new int[k] : null;
                int[] shifted = authsToSmall != null ? new int[k] : null;
                if (authsToSmall == null || isMinimalPrefix(firstState.design[0], 2, authsToSmall, table, rel, shifted)) {
                    findFirstBlocks(firstState, 1, 2, authsToSmall, rel, shifted, block -> {
                        if (mt.bn == 1) {
                            emitIfCanonical(table, mt, new int[][]{block}, cosetOf, trivial, cons);
                        } else {
                            firstTasks.add(new FirstBlockTask(mt, mt.baseFilter, block.clone()));
                        }
                    });
                }
            });
            long t3 = System.nanoTime();

            firstTasks.stream().parallel().forEach(task -> {
                FullState state = FullState.forRemaining(table, sqMask, task.baseFilter,
                        task.firstBlock, task.mt.bn, k);
                if (state != null) {
                    searchFull(state, 1, 2, 1, des ->
                            emitIfCanonical(table, task.mt, des, cosetOf, trivial, cons));
                }
            });
            long t4 = System.nanoTime();
            System.out.printf("  stages: cliques=%.3fs (stab=%d auth=%d raw=%d filt=%d canon=%d) | mixed=%.3fs (%d) | first=%.3fs (%d) | full=%.3fs%n",
                    (t1 - t0) / 1e9, stabilized.length, nAuths.length, rawCliques.get(),
                    passedFilter.get(), initial.size(),
                    (t2 - t1) / 1e9, mixedTasks.size(),
                    (t3 - t2) / 1e9, firstTasks.size(),
                    (t4 - t3) / 1e9);
        }
    }

    private static void findMixedBlocks(TableGroup table, FixBS[][] sqMask, FixBS baseFilter, int mk,
                                        FixBS[] cosets, int[] cosetOf, int[][] stab, Consumer<int[]> sink) {
        int ord = table.order();
        int[] inv = table.inverses();
        FixBS initWhite = baseFilter.copy();
        initWhite.flip(1, ord);
        initWhite.andNot(cosets[0]);

        MixedState state = MixedState.create(table, sqMask, baseFilter, initWhite, mk, cosets, cosetOf);
        int[] rel = new int[mk];
        int[] shifted = new int[mk];
        for (int el1 = initWhite.nextSetBit(1); el1 >= 0; el1 = initWhite.nextSetBit(el1 + 1)) {
            if (!isMinimalPair(el1, inv[el1], stab)) {
                continue;
            }
            if (!state.acceptElem(0, el1, 1)) {
                continue;
            }
            int[][][] authsToSmall = buildAuthsToSmall(stab, ord, el1);
            if (mk == 2) {
                sink.accept(state.block);
            } else {
                findMixedRec(state, 1, 2, authsToSmall, rel, shifted, sink);
            }
        }
    }

    private static boolean isMinimalPair(int el1, int invEl1, int[][] stab) {
        for (int[] auth : stab) {
            if (auth[el1] < el1 || auth[invEl1] < el1) {
                return false;
            }
        }
        return true;
    }

    private static void findMixedRec(MixedState state, int depth, int idx, int[][][] authsToSmall,
                                     int[] rel, int[] shifted, Consumer<int[]> sink) {
        FixBS whiteList = state.whiteLists[depth];
        int[] block = state.block;
        int rem = state.mk - idx - 1;
        int start = block[idx - 1] + 1;
        if (rem == 0) {
            for (int el = whiteList.nextSetBit(start); el >= 0; el = whiteList.nextSetBit(el + 1)) {
                block[idx] = el;
                if (isMinimalPrefix(block, state.mk, authsToSmall, state.table, rel, shifted)) {
                    sink.accept(block);
                }
            }
            return;
        }
        int[] cand = state.cands[depth];
        int len = 0;
        for (int x = whiteList.nextSetBit(start); x >= 0; x = whiteList.nextSetBit(x + 1)) {
            cand[len++] = x;
        }
        int limit = len - rem;
        if (limit <= 0) {
            return;
        }
        FixBS filter = state.filters[depth];
        int[][] op = state.table.table();
        int[] inv = state.table.inverses();
        for (int i = 0; i < limit; i++) {
            int el = cand[i];
            if (lacksSurvivors(cand, i + 1, len, filter, op[inv[el]], rem)) {
                continue;
            }
            if (state.acceptElem(depth, el, idx)
                    && isMinimalPrefix(block, idx + 1, authsToSmall, state.table, rel, shifted)) {
                findMixedRec(state, depth + 1, idx + 1, authsToSmall, rel, shifted, sink);
            }
        }
    }

    private record MixedState(TableGroup table, FixBS[][] sqMask, int mk, FixBS[] cosets, int[] cosetOf,
                              int[] block, FixBS[] filters, FixBS[] whiteLists, int[][] cands) {
        static MixedState create(TableGroup table, FixBS[][] sqMask, FixBS baseFilter, FixBS initWhite,
                                 int mk, FixBS[] cosets, int[] cosetOf) {
            int ord = table.order();
            FixBS[] filters = new FixBS[mk];
            FixBS[] whiteLists = new FixBS[mk];
            int[][] cands = new int[mk][ord];
            for (int i = 0; i < mk; i++) {
                filters[i] = new FixBS(ord);
                whiteLists[i] = new FixBS(ord);
            }
            filters[0].copyFrom(baseFilter);
            whiteLists[0].copyFrom(initWhite);
            return new MixedState(table, sqMask, mk, cosets, cosetOf, new int[mk], filters, whiteLists, cands);
        }

        private boolean acceptElem(int depth, int el, int idx) {
            block[idx] = el;
            FixBS newFilter = filters[depth + 1];
            FixBS newWhiteList = whiteLists[depth + 1];
            newFilter.copyFrom(filters[depth]);
            newWhiteList.copyFrom(whiteLists[depth]);
            newWhiteList.andNot(cosets[cosetOf[el]]);
            int[][] op = table.table();
            int[] inv = table.inverses();
            int[] opInvEl = op[inv[el]];
            FixBS[] sqEl = sqMask[el];
            for (int i = 0; i < idx; i++) {
                int val = block[i];
                int diff = op[inv[val]][el];
                int outDiff = opInvEl[val];
                newFilter.set(diff);
                newFilter.set(outDiff);
                FixBS sm = sqEl[val];
                if (sm != null) {
                    newWhiteList.andNot(sm);
                }
                for (int j = 0; j < idx; j++) {
                    int[] opNv = op[block[j]];
                    newWhiteList.clear(opNv[diff]);
                    newWhiteList.clear(opNv[outDiff]);
                }
            }
            int survived = 0;
            for (int x = newWhiteList.nextSetBit(el + 1); x >= 0; x = newWhiteList.nextSetBit(x + 1)) {
                if (newFilter.get(opInvEl[x])) {
                    newWhiteList.clear(x);
                } else {
                    survived++;
                }
            }
            return survived >= mk - idx - 1;
        }
    }

    private static void addBlockDiffs(TableGroup table, int[] block, FixBS filter) {
        int[][] op = table.table();
        int[] inv = table.inverses();
        for (int i = 0; i < block.length; i++) {
            int a = block[i];
            int[] opInvA = op[inv[a]];
            for (int j = i + 1; j < block.length; j++) {
                int b = block[j];
                filter.set(opInvA[b]);
                filter.set(op[inv[b]][a]);
            }
        }
    }

    private static List<SubGroup> canonicalNormalSubgroups(TableGroup table, int index, int[][] allAuths) {
        int ord = table.order();
        if (ord % index != 0) {
            return List.of();
        }
        int subOrd = ord / index;
        int[][] op = table.table();
        int[] inv = table.inverses();
        List<SubGroup> normals = new ArrayList<>();
        for (SubGroup sg : table.subGroups()) {
            if (sg.order() == subOrd && isNormal(sg.elems(), ord, op, inv)) {
                normals.add(sg);
            }
        }
        List<SubGroup> canonical = new ArrayList<>();
        for (SubGroup sg : normals) {
            FixBS elems = sg.elems();
            boolean min = true;
            for (int[] auth : allAuths) {
                FixBS img = new FixBS(ord);
                for (int x = elems.nextSetBit(0); x >= 0; x = elems.nextSetBit(x + 1)) {
                    img.set(auth[x]);
                }
                if (img.compareTo(elems) < 0) {
                    min = false;
                    break;
                }
            }
            if (min) {
                canonical.add(sg);
            }
        }
        return canonical;
    }

    private static boolean isNormal(FixBS elems, int ord, int[][] op, int[] inv) {
        for (int g = 1; g < ord; g++) {
            int[] opG = op[g];
            int invG = inv[g];
            for (int n = elems.nextSetBit(1); n >= 0; n = elems.nextSetBit(n + 1)) {
                if (!elems.get(op[opG[n]][invG])) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int[][] stabilizerOfSubgroup(FixBS elems, int[][] allAuths, int ord) {
        List<int[]> res = new ArrayList<>();
        for (int[] auth : allAuths) {
            boolean ok = true;
            for (int x = elems.nextSetBit(1); x >= 0; x = elems.nextSetBit(x + 1)) {
                if (!elems.get(auth[x])) {
                    ok = false;
                    break;
                }
            }
            if (ok) {
                res.add(auth);
            }
        }
        return res.toArray(int[][]::new);
    }

    private static int[] canonicalSingleBlockStab(FixBS block, int[][] auths, TableGroup table) {
        int[] stab = new int[auths.length];
        int cnt = 0;
        for (int a = 0; a < auths.length; a++) {
            FixBS mapped = minimalTuple(block, auths[a], table);
            int cmp = mapped.compareTo(block);
            if (cmp < 0) {
                return null;
            }
            if (cmp == 0) {
                stab[cnt++] = a;
            }
        }
        return Arrays.copyOf(stab, cnt);
    }

    private static int[][] blockStabilizerIfCanonical(FixBS block, int[][] auths, TableGroup table) {
        List<int[]> stab = new ArrayList<>();
        for (int[] auth : auths) {
            FixBS mapped = minimalTuple(block, auth, table);
            int cmp = mapped.compareTo(block);
            if (cmp < 0) {
                return null;
            }
            if (cmp == 0) {
                stab.add(auth);
            }
        }
        return stab.toArray(int[][]::new);
    }

    private static void emitIfCanonical(TableGroup table, MixedTask mt, int[][] des, int[] cosetOf,
                                        int[] trivial, Consumer<MultiOrbitDesign> cons) {
        int ord = table.order();
        FixBS[] fullBase = Arrays.stream(des)
                .map(a -> minimalTuple(FixBS.of(ord, a), trivial, table))
                .sorted()
                .toArray(FixBS[]::new);
        for (int[] auth : mt.mStab) {
            if (bigger(fullBase, auth, table)) {
                return;
            }
        }
        FixBS[] finite = Stream.concat(
                        Arrays.stream(mt.ic.shortBlocks).map(StabState::block),
                        Arrays.stream(fullBase))
                .sorted()
                .toArray(FixBS[]::new);
        cons.accept(new MultiOrbitDesign(finite, mt.ic.fixedBlock.block, mt.mixedBlock, cosetOf));
    }

    private static void dfsCliques(int depth, int cliqueLen, int card, int mixedDiffs, int[] suitableTwo,
                                   FixBS[] compat, FixBS[] coversInv, FixBS invTmp, FixBS[] avail,
                                   FixBS[] rems, int[] cliqueIdx, StabState[] stabilized, int ord, int k,
                                   StabState fixedSt, int[] shStabIdx, int[][] authOnStab, int[][] auths,
                                   List<InitialClique> initial, long[] counts) {
        FixBS curAvail = avail[depth];
        FixBS curRem = rems[depth];
        int maxI = suitableTwo.length - 1;
        if (!curRem.isEmpty()) {
            for (int inv = curRem.nextSetBit(0); inv >= 0; inv = curRem.nextSetBit(inv + 1)) {
                invTmp.copyFrom(curAvail);
                invTmp.and(coversInv[inv]);
                int last = invTmp.previousSetBit(suitableTwo.length - 1);
                if (last < 0) {
                    return;
                }
                if (last < maxI) {
                    maxI = last;
                }
            }
        }
        FixBS nextAvail = avail[depth + 1];
        FixBS nextRem = rems[depth + 1];
        int mod = k * (k - 1);
        for (int i = curAvail.nextSetBit(0); i >= 0 && i <= maxI; i = curAvail.nextSetBit(i + 1)) {
            counts[0]++;
            int stIdx = suitableTwo[i];
            StabState st = stabilized[stIdx];
            cliqueIdx[cliqueLen] = stIdx;
            int nextCard = card + st.fCard;
            nextRem.copyFrom(curRem);
            nextRem.andNot(st.filter);
            if (ord - 1 - nextCard >= mixedDiffs
                    && (ord - 1 - nextCard - mixedDiffs) % mod == 0
                    && nextRem.isEmpty()) {
                counts[1]++;
                int[] cliqueStabIdx = cliqueStabilizer(cliqueIdx, cliqueLen + 1, shStabIdx, authOnStab);
                if (cliqueStabIdx != null) {
                    StabState[] lst = new StabState[cliqueLen + 1];
                    for (int j = 0; j <= cliqueLen; j++) {
                        lst[j] = stabilized[cliqueIdx[j]];
                    }
                    initial.add(new InitialClique(fixedSt, lst, selectAuths(auths, cliqueStabIdx)));
                }
            }
            nextAvail.copyFrom(curAvail);
            nextAvail.and(compat[i]);
            if (!nextAvail.isEmpty()) {
                dfsCliques(depth + 1, cliqueLen + 1, nextCard, mixedDiffs, suitableTwo, compat, coversInv,
                        invTmp, avail, rems, cliqueIdx, stabilized, ord, k, fixedSt, shStabIdx,
                        authOnStab, auths, initial, counts);
            }
        }
    }

    private static int[] cliqueStabilizer(int[] clique, int len, int[] stabAuthIdx, int[][] authOnStab) {
        int c0 = clique[0];
        int[] mapped = new int[len];
        int[] stab = new int[stabAuthIdx.length];
        int cnt = 0;
        outer:
        for (int a : stabAuthIdx) {
            int[] perm = authOnStab[a];
            boolean hitsC0 = false;
            for (int i = 0; i < len; i++) {
                int v = perm[clique[i]];
                if (v < c0) {
                    return null;
                }
                if (v == c0) {
                    hitsC0 = true;
                }
                mapped[i] = v;
            }
            if (!hitsC0) {
                continue;
            }
            Arrays.sort(mapped);
            for (int i = 1; i < len; i++) {
                int cmp = Integer.compare(mapped[i], clique[i]);
                if (cmp < 0) {
                    return null;
                }
                if (cmp > 0) {
                    continue outer;
                }
            }
            stab[cnt++] = a;
        }
        return Arrays.copyOf(stab, cnt);
    }

    private static int[][] buildAuthOnStab(StabState[] stabilized, int[][] auths, TableGroup table) {
        int n = stabilized.length;
        Map<FixBS, Integer> indexMap = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) {
            indexMap.put(stabilized[i].block, i);
        }
        int[][] authOnStab = new int[auths.length][n];
        for (int a = 0; a < auths.length; a++) {
            int[] auth = auths[a];
            int[] map = authOnStab[a];
            for (int i = 0; i < n; i++) {
                FixBS img = minimalTuple(stabilized[i].block, auth, table);
                map[i] = indexMap.get(img);
            }
        }
        return authOnStab;
    }

    private static FixBS[][] buildSqMask(TableGroup table) {
        int ord = table.order();
        int[][] op = table.table();
        int[] inv = table.inverses();
        int[][] sqRoots = table.squareRoots();
        FixBS[][] sqMask = new FixBS[ord][ord];
        for (int a = 0; a < ord; a++) {
            int[] opA = op[a];
            int[] opInvA = op[inv[a]];
            for (int b = a + 1; b < ord; b++) {
                int[] r1 = sqRoots[opInvA[b]];
                int[] r2 = sqRoots[op[inv[b]][a]];
                if (r1.length == 0 && r2.length == 0) {
                    continue;
                }
                FixBS mask = new FixBS(ord);
                for (int rt : r1) {
                    mask.set(opA[rt]);
                }
                int[] opB = op[b];
                for (int rt : r2) {
                    mask.set(opB[rt]);
                }
                sqMask[a][b] = mask;
                sqMask[b][a] = mask;
            }
        }
        return sqMask;
    }

    private static boolean isMinimalInOrbit(int idx, int[] stabAuthIdx, int[][] authOnStab) {
        for (int a : stabAuthIdx) {
            if (authOnStab[a][idx] < idx) {
                return false;
            }
        }
        return true;
    }

    private static int[][] selectAuths(int[][] auths, int[] idxes) {
        int[][] res = new int[idxes.length][];
        for (int i = 0; i < idxes.length; i++) {
            res[i] = auths[idxes[i]];
        }
        return res;
    }

    private record FullState(TableGroup table, FixBS[][] sqMask, int k, int[][] design,
                             FixBS[] filters, FixBS[] whiteLists, int[][] cands) {
        static FullState forFirstBlock(TableGroup table, FixBS[][] sqMask, FixBS baseFilter, int k) {
            int ord = table.order();
            FixBS[] filters = new FixBS[k];
            FixBS[] whiteLists = new FixBS[k];
            int[][] cands = new int[k][ord];
            for (int i = 0; i < k; i++) {
                filters[i] = new FixBS(ord);
                whiteLists[i] = new FixBS(ord);
            }
            filters[0].copyFrom(baseFilter);
            whiteLists[0].copyFrom(baseFilter);
            whiteLists[0].flip(1, ord);
            int fst = whiteLists[0].nextSetBit(1);
            if (fst < 0) {
                return null;
            }
            FullState state = new FullState(table, sqMask, k, new int[1][k], filters, whiteLists, cands);
            return state.acceptElem(0, 0, fst, 1) ? state : null;
        }

        static FullState forRemaining(TableGroup table, FixBS[][] sqMask, FixBS baseFilter,
                                      int[] firstBlock, int bn, int k) {
            int ord = table.order();
            int maxDepth = (bn - 1) * k + 1;
            FixBS[] filters = new FixBS[maxDepth];
            FixBS[] whiteLists = new FixBS[maxDepth];
            int[][] cands = new int[maxDepth][ord];
            for (int i = 0; i < maxDepth; i++) {
                filters[i] = new FixBS(ord);
                whiteLists[i] = new FixBS(ord);
            }
            int[][] design = new int[bn][k];
            System.arraycopy(firstBlock, 0, design[0], 0, k);
            filters[0].copyFrom(baseFilter);
            addBlockDiffs(table, firstBlock, filters[0]);
            whiteLists[0].copyFrom(filters[0]);
            whiteLists[0].flip(1, ord);
            int fst = whiteLists[0].nextSetBit(1);
            if (fst < 0) {
                return null;
            }
            FullState state = new FullState(table, sqMask, k, design, filters, whiteLists, cands);
            return state.acceptElem(0, 1, fst, 1) ? state : null;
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
            int[] opInvEl = op[inv[el]];
            FixBS[] sqEl = sqMask[el];
            for (int i = 0; i < idx; i++) {
                int val = block[i];
                int diff = op[inv[val]][el];
                int outDiff = opInvEl[val];
                newFilter.set(diff);
                newFilter.set(outDiff);
                FixBS sm = sqEl[val];
                if (sm != null) {
                    newWhiteList.andNot(sm);
                }
                for (int j = 0; j < idx; j++) {
                    int[] opNv = op[block[j]];
                    newWhiteList.clear(opNv[diff]);
                    newWhiteList.clear(opNv[outDiff]);
                }
            }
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
            block[idx] = el;
            FixBS newFilter = filters[depth + 1];
            newFilter.copyFrom(filters[depth]);
            int[][] op = table.table();
            int[] inv = table.inverses();
            int[] opInvEl = op[inv[el]];
            for (int i = 0; i < idx; i++) {
                int val = block[i];
                newFilter.set(op[inv[val]][el]);
                newFilter.set(opInvEl[val]);
            }
            FixBS nextWhiteList = whiteLists[depth + 1];
            nextWhiteList.copyFrom(newFilter);
            nextWhiteList.flip(1, table.order());
        }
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

    private static void findFirstBlocks(FullState state, int depth, int idx,
                                        int[][][] authsToSmall, int[] rel, int[] shifted, Consumer<int[]> sink) {
        FixBS whiteList = state.whiteLists[depth];
        int[] currBlock = state.design[0];
        int rem = state.k - idx - 1;
        int start = currBlock[idx - 1] + 1;
        if (rem == 0) {
            for (int el = whiteList.nextSetBit(start); el >= 0; el = whiteList.nextSetBit(el + 1)) {
                currBlock[idx] = el;
                if (authsToSmall == null || isMinimalPrefix(currBlock, state.k, authsToSmall, state.table, rel, shifted)) {
                    sink.accept(currBlock);
                }
            }
            return;
        }
        int[] cand = state.cands[depth];
        int len = 0;
        for (int x = whiteList.nextSetBit(start); x >= 0; x = whiteList.nextSetBit(x + 1)) {
            cand[len++] = x;
        }
        int limit = len - rem;
        if (limit <= 0) {
            return;
        }
        FixBS filter = state.filters[depth];
        int[][] op = state.table.table();
        int[] inv = state.table.inverses();
        for (int i = 0; i < limit; i++) {
            int el = cand[i];
            if (lacksSurvivors(cand, i + 1, len, filter, op[inv[el]], rem)) {
                continue;
            }
            if (state.acceptElem(depth, 0, el, idx)
                    && (authsToSmall == null || isMinimalPrefix(currBlock, idx + 1, authsToSmall, state.table, rel, shifted))) {
                findFirstBlocks(state, depth + 1, idx + 1, authsToSmall, rel, shifted, sink);
            }
        }
    }

    private static void searchFull(FullState state, int depth, int idx, int blockIdx, Consumer<int[][]> sink) {
        FixBS whiteList = state.whiteLists[depth];
        int[] currBlock = state.design[blockIdx];
        int rem = state.k - idx - 1;
        int start = currBlock[idx - 1] + 1;
        if (rem == 0) {
            boolean lastBlock = blockIdx + 1 == state.design.length;
            for (int el = whiteList.nextSetBit(start); el >= 0; el = whiteList.nextSetBit(el + 1)) {
                currBlock[idx] = el;
                if (lastBlock) {
                    sink.accept(state.design);
                    continue;
                }
                state.acceptLast(depth, blockIdx, el, idx);
                int fst = state.whiteLists[depth + 1].nextSetBit(1);
                if (fst >= 0 && state.acceptElem(depth + 1, blockIdx + 1, fst, 1)) {
                    searchFull(state, depth + 2, 2, blockIdx + 1, sink);
                }
            }
            return;
        }
        int[] cand = state.cands[depth];
        int len = 0;
        for (int x = whiteList.nextSetBit(start); x >= 0; x = whiteList.nextSetBit(x + 1)) {
            cand[len++] = x;
        }
        int limit = len - rem;
        if (limit <= 0) {
            return;
        }
        FixBS filter = state.filters[depth];
        int[][] op = state.table.table();
        int[] inv = state.table.inverses();
        for (int i = 0; i < limit; i++) {
            int el = cand[i];
            if (lacksSurvivors(cand, i + 1, len, filter, op[inv[el]], rem)) {
                continue;
            }
            if (state.acceptElem(depth, blockIdx, el, idx)) {
                searchFull(state, depth + 1, idx + 1, blockIdx, sink);
            }
        }
    }

    private static FixBS orderTwo(Group g) {
        FixBS orderTwo = new FixBS(g.order());
        for (int i = 0; i < g.order(); i++) {
            if (g.order(i) == 2) {
                orderTwo.set(i);
            }
        }
        return orderTwo;
    }

    private static StabState[] getFixedShorts(int k, Group table) {
        return table.subGroups().stream()
                .filter(sg -> sg.order() == k - 1)
                .map(sg -> StabState.fromBlock(table, k, sg.elems()))
                .toArray(StabState[]::new);
    }

    private static FixBS minimalTuple(FixBS tuple, int[] auth, Group gr) {
        int ord = gr.order();
        FixBS base = new FixBS(ord);
        for (int val = tuple.nextSetBit(0); val >= 0; val = tuple.nextSetBit(val + 1)) {
            base.set(auth[val]);
        }
        FixBS min = base;
        for (int val = base.nextSetBit(1); val >= 0 && val < ord; val = base.nextSetBit(val + 1)) {
            FixBS cnd = new FixBS(ord);
            int inv = gr.inv(val);
            for (int oVal = base.nextSetBit(0); oVal >= 0; oVal = base.nextSetBit(oVal + 1)) {
                cnd.set(gr.op(inv, oVal));
            }
            if (cnd.compareTo(min) < 0) {
                min = cnd;
            }
        }
        return min;
    }

    private static boolean bigger(FixBS[] fst, int[] auth, Group table) {
        FixBS[] transformed = new FixBS[fst.length];
        for (int i = 0; i < fst.length; i++) {
            transformed[i] = minimalTuple(fst[i], auth, table);
        }
        Arrays.sort(transformed);
        int cmp = 0;
        for (int i = 0; i < transformed.length; i++) {
            cmp = transformed[i].compareTo(fst[i]);
            if (cmp != 0) {
                break;
            }
        }
        return cmp < 0;
    }

    private record StabState(FixBS block, FixBS stabilizer, FixBS filter, FixBS selfDiff, int fCard) {
        public static StabState fromBlock(Group g, int k, FixBS block) {
            FixBS empty = new FixBS(g.order());
            FixBS zero = FixBS.of(g.order(), 0);
            StabState result = new StabState(zero, zero, empty, zero, 0);
            for (int el = block.nextSetBit(1); el >= 0; el = block.nextSetBit(el + 1)) {
                if (result.block().get(el)) {
                    continue;
                }
                result = Objects.requireNonNull(result.acceptSimple(g, el, k));
            }
            return result;
        }

        private StabState acceptSimple(Group group, int val, int k) {
            FixBS newBlock = block.copy();
            FixBS queue = new FixBS(group.order());
            queue.set(val);
            int sz = block.cardinality();
            FixBS newSelfDiff = selfDiff.copy();
            FixBS newStabilizer = stabilizer.copy();
            FixBS newFilter = filter.copy();
            while (!queue.isEmpty()) {
                if (++sz > k) {
                    return null;
                }
                int x = queue.nextSetBit(0);
                if (x < val) {
                    return null;
                }
                FixBS stabExt = new FixBS(group.order());
                FixBS selfDiffExt = new FixBS(group.order());
                for (int b = newBlock.nextSetBit(0); b >= 0; b = newBlock.nextSetBit(b + 1)) {
                    int bInv = group.inv(b);
                    int xInv = group.inv(x);
                    int xb = group.op(x, bInv);
                    selfDiffExt.set(xb);
                    if (newSelfDiff.get(xb) || newBlock.get(group.op(xb, x))) {
                        stabExt.set(xb);
                    }
                    int bx = group.op(b, xInv);
                    if (newSelfDiff.get(bx)) {
                        stabExt.set(bx);
                    }
                    selfDiffExt.set(bx);
                    int diff = group.op(bInv, x);
                    newFilter.set(diff);
                    int outDiff = group.op(xInv, b);
                    newFilter.set(outDiff);
                }
                newBlock.set(x);
                stabExt.andNot(newStabilizer);
                for (int st = newStabilizer.nextSetBit(1); st >= 0; st = newStabilizer.nextSetBit(st + 1)) {
                    queue.set(group.op(st, x));
                }
                for (int st = stabExt.nextSetBit(1); st >= 0; st = stabExt.nextSetBit(st + 1)) {
                    for (int b = newBlock.nextSetBit(0); b >= 0; b = newBlock.nextSetBit(b + 1)) {
                        queue.set(group.op(st, b));
                    }
                }
                newStabilizer.or(stabExt);
                newSelfDiff.or(selfDiffExt);
                queue.andNot(newBlock);
            }
            return new StabState(newBlock, newStabilizer, newFilter, newSelfDiff, newFilter.cardinality());
        }
    }

    private static StabState[] getStabilizedAlt(int k, TableGroup table) {
        List<SubGroup> sgs = table.subGroups();
        int ord = table.order();
        int[][] op = table.table();
        int[] inv = table.inverses();
        int[] trivial = IntStream.range(0, ord).toArray();
        int[] suitable = IntStream.rangeClosed(2, k).filter(i -> k % i == 0 && ord % i == 0).toArray();
        List<StabState> states = new ArrayList<>();
        for (int sOrd : suitable) {
            int m = k / sOrd;
            List<SubGroup> subs = sgs.stream().filter(sg -> sg.order() == sOrd).toList();
            for (SubGroup sg : subs) {
                FixBS[] cosets = sg.rightCosets();
                FixBS hSet = cosets[0];
                if (m == 1) {
                    states.add(StabState.fromBlock(table, k, hSet));
                    continue;
                }
                int[] hElems = new int[sOrd];
                int hPos = 0;
                for (int h = hSet.nextSetBit(0); h >= 0; h = hSet.nextSetBit(h + 1)) {
                    hElems[hPos++] = h;
                }
                FixBS baseFilter = hSet.copy();
                baseFilter.clear(0);

                int maxC = cosets.length - 1;
                FixBS[] survCosets = new FixBS[maxC];
                FixBS[] survInv = new FixBS[maxC];
                FixBS[] survSelf = new FixBS[maxC];
                int[] survRep = new int[maxC];
                int[] survRepInv = new int[maxC];
                int n = 0;
                int exp2 = 4 * sOrd - 2;
                FixBS tmp = new FixBS(ord);
                for (int ci = 1; ci < cosets.length; ci++) {
                    FixBS c = cosets[ci];
                    int x = c.nextSetBit(0);
                    int xInv = inv[x];
                    int[] opInvX = op[xInv];
                    FixBS dSelf = new FixBS(ord);
                    for (int hi = 1; hi < sOrd; hi++) {
                        dSelf.set(op[opInvX[hElems[hi]]][x]);
                    }
                    if (dSelf.intersects(baseFilter)) {
                        continue;
                    }
                    FixBS cInv = new FixBS(ord);
                    for (int h : hElems) {
                        cInv.set(opInvX[h]);
                    }
                    tmp.copyFrom(baseFilter);
                    tmp.or(dSelf);
                    tmp.or(c);
                    tmp.or(cInv);
                    if (tmp.cardinality() != exp2) {
                        continue;
                    }
                    survCosets[n] = c;
                    survInv[n] = cInv;
                    survSelf[n] = dSelf;
                    survRep[n] = x;
                    survRepInv[n] = xInv;
                    n++;
                }
                if (n < m - 1) {
                    continue;
                }
                FixBS[] filters = new FixBS[m];
                for (int d = 0; d < m; d++) {
                    filters[d] = new FixBS(ord);
                }
                filters[0].copyFrom(baseFilter);
                int[] chosen = new int[m];
                findStab(1, 0, m, n, sOrd, hSet, hElems, survCosets, survInv, survSelf, survRep, survRepInv,
                        filters, chosen, table, op, trivial, k, states);
            }
        }
        return states.toArray(StabState[]::new);
    }

    private static void findStab(int depth, int from, int m, int n, int sOrd, FixBS hSet, int[] hElems,
                                 FixBS[] survCosets, FixBS[] survInv, FixBS[] survSelf,
                                 int[] survRep, int[] survRepInv, FixBS[] filters, int[] chosen,
                                 TableGroup table, int[][] op, int[] trivial, int k, List<StabState> states) {
        FixBS prevFilter = filters[depth - 1];
        FixBS nextFilter = filters[depth];
        int expCard = (depth + 1) * ((depth + 1) * sOrd - 1);
        int limit = n - (m - 1 - depth);
        for (int i = from; i < limit; i++) {
            if (depth > 1 && (prevFilter.intersects(survSelf[i])
                    || prevFilter.intersects(survCosets[i])
                    || prevFilter.intersects(survInv[i]))) {
                continue;
            }
            nextFilter.copyFrom(prevFilter);
            nextFilter.or(survSelf[i]);
            nextFilter.or(survCosets[i]);
            nextFilter.or(survInv[i]);
            int x = survRep[i];
            int[] opInvX = op[survRepInv[i]];
            for (int d = 1; d < depth; d++) {
                int p = chosen[d];
                int xp = survRep[p];
                int[] opInvXp = op[survRepInv[p]];
                for (int h : hElems) {
                    nextFilter.set(op[opInvXp[h]][x]);
                    nextFilter.set(op[opInvX[h]][xp]);
                }
            }
            if (nextFilter.cardinality() != expCard) {
                continue;
            }
            chosen[depth] = i;
            if (depth == m - 1) {
                FixBS block = hSet.copy();
                for (int d = 1; d < m; d++) {
                    block.or(survCosets[chosen[d]]);
                }
                if (block.equals(minimalTuple(block, trivial, table))) {
                    states.add(StabState.fromBlock(table, k, block));
                }
            } else {
                findStab(depth + 1, i + 1, m, n, sOrd, hSet, hElems, survCosets, survInv, survSelf,
                        survRep, survRepInv, filters, chosen, table, op, trivial, k, states);
            }
        }
    }
}
