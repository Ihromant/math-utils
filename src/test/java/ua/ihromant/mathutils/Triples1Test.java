package ua.ihromant.mathutils;

import org.junit.jupiter.api.Test;
import ua.ihromant.mathutils.g.GSpaceTr;
import ua.ihromant.mathutils.g.StateTr;
import ua.ihromant.mathutils.group.GapGroup;
import ua.ihromant.mathutils.group.Group;
import ua.ihromant.mathutils.group.GroupIndex;
import ua.ihromant.mathutils.group.SubGroup;
import ua.ihromant.mathutils.util.FixBS;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public class Triples1Test {
    @Test
    public void tst() throws IOException {
        int gs = 72;
        int k = 6;
        int[] orbits = new int[]{18, 24};
        int c = GroupIndex.groupCount(gs);
        System.out.println(c);
        for (int j = 1; j <= c; j++) {
            System.out.println("Reading SmallGroup(" + gs + "," + j + ")");
            GapGroup gg = GroupIndex.gapGroup(gs, j);
            Group group = gg.group();
            List<SubGroup[]> configs = group.gSpaceConfigs(orbits);
            for (SubGroup[] config : configs) {
                GSpaceTr space;
                try {
                    space = new GSpaceTr(k, group, false, config);
                } catch (IllegalArgumentException e) {
                    System.out.println("Not empty");
                    continue;
                }
                int v = space.v();
                FixBS evenDiffs = space.evenDiffs();
                StateTr[] stab = space.getStabilized();
                int[][] idxes = Arrays.stream(config).map(sg -> new int[]{sg.order(), sg.idx()}).toArray(int[][]::new);
                System.out.println(GroupIndex.identify(gg) + " " + v + " " + k + " configs: "
                        + Arrays.deepToString(idxes) + " stab: " + stab.length + " diffs: " + evenDiffs.cardinality());
                BiConsumer<StateTr[], NSState[]> fCons = (sts, nst) -> {
                    InversivePlane pl = new InversivePlane(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                            Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                    System.out.println(pl.fingerprint() + " " + Arrays.stream(sts).map(StateTr::block).toList()
                            + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
                };
                List<List<StateTr>> init = new ArrayList<>();
                searchShortCliques(space, stab, evenDiffs, null, fCons, init::add);
                System.out.println("Init " + init.size());
                AtomicInteger ai = new AtomicInteger();
                init.parallelStream().forEach(states -> {
                    int dc = space.diffLength();
                    FixBS diffSet = new FixBS(space.diffLength());
                    FixBS filter = space.emptyFilter();
                    for (StateTr st : states) {
                        diffSet.or(st.diffSet());
                        for (int i = st.diffSet().nextSetBit(0); i >= 0; i = st.diffSet().nextSetBit(i + 1)) {
                            filter.or(space.difference(i));
                        }
                    }
                    int nc = (dc - diffSet.cardinality()) / k / (k - 1) / (k - 2);
                    if (nc == 0) {
                        fCons.accept(states.toArray(StateTr[]::new), new NSState[0]);
                        return;
                    }
                    int triple = filter.nextClearBit(0);
                    int x = triple / v / v;
                    int y = triple / v % v;
                    int z = triple % v;
                    NSState in = new NSState(new int[]{x, y}, diffSet).acceptElem(space, z);
                    searchDesigns(space, new NSState[]{in}, filter, nst -> {
                        if (nst.length < nc) {
                            return false;
                        }
                        fCons.accept(states.toArray(StateTr[]::new), nst);
                        return true;
                    });
                    int val = ai.incrementAndGet();
                    if (val % 1000 == 0) {
                        System.out.println(val);
                    }
                });
            }
        }
    }

    @Test
    public void tractor() throws IOException {
        int k = 4;
        int v = 16;
        int orbits = 2;
        int[][] splits = TriplesTest.splits(v, orbits);
        TriplesTest.generateConfigs(splits, (group, config) -> {
            GSpaceTr space;
            try {
                space = new GSpaceTr(k, group, false, config);
            } catch (IllegalArgumentException e) {
                System.out.println("Not empty");
                return;
            }
            FixBS evenDiffs = space.evenDiffs();
            StateTr[] stab = space.getStabilized();
            try {
                System.out.println(GroupIndex.identify(group) + " " + v + " " + k + " configs: "
                        + Arrays.deepToString(config) + " stab: " + stab.length + " diffs: " + evenDiffs.cardinality());
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            BiConsumer<StateTr[], NSState[]> fCons = (sts, nst) -> {
                InversivePlane pl = new InversivePlane(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                        Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                System.out.println(pl.fingerprint() + " " + Arrays.stream(sts).map(StateTr::block).toList()
                        + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
            };
            List<List<StateTr>> init = new ArrayList<>();
            searchShortCliques(space, stab, evenDiffs, null, fCons, init::add);
            System.out.println("Init " + init.size());
            AtomicInteger ai = new AtomicInteger();
            init.parallelStream().forEach(states -> {
                int dc = space.diffLength();
                FixBS diffSet = new FixBS(space.diffLength());
                FixBS filter = space.emptyFilter();
                for (StateTr st : states) {
                    diffSet.or(st.diffSet());
                    for (int i = st.diffSet().nextSetBit(0); i >= 0; i = st.diffSet().nextSetBit(i + 1)) {
                        filter.or(space.difference(i));
                    }
                }
                int nc = (dc - diffSet.cardinality()) / k / (k - 1) / (k - 2);
                if (nc == 0) {
                    fCons.accept(states.toArray(StateTr[]::new), new NSState[0]);
                    return;
                }
                int triple = filter.nextClearBit(0);
                int x = triple / v / v;
                int y = triple / v % v;
                int z = triple % v;
                NSState in = new NSState(new int[]{x, y}, diffSet).acceptElem(space, z);
                searchDesigns(space, new NSState[]{in}, filter, nst -> {
                    if (nst.length < nc) {
                        return false;
                    }
                    fCons.accept(states.toArray(StateTr[]::new), nst);
                    return true;
                });
                int val = ai.incrementAndGet();
                if (val % 1000 == 0) {
                    System.out.println(val);
                }
            });
        });
    }

    private static void searchDesigns(GSpaceTr space, NSState[] currDesign, FixBS globalFilter, Predicate<NSState[]> cons) {
        int v = space.v();
        int li = currDesign.length - 1;
        NSState last = currDesign[li];
        int[] block = last.block();
        int bl = block.length;
        if (bl == space.k()) {
            if (cons.test(currDesign)) {
                return;
            }
            FixBS newFilter = globalFilter.copy();
            for (int i = last.diffSet().nextSetBit(0); i >= 0; i = last.diffSet().nextSetBit(i + 1)) {
                newFilter.or(space.difference(i));
            }
            int triple = newFilter.nextClearBit(0);
            int x = triple / v / v;
            int y = triple / v % v;
            int z = triple % v;
            NSState st = new NSState(new int[]{x, y}, last.diffSet()).acceptElem(space, z);
            NSState[] nextDesign = Arrays.copyOf(currDesign, currDesign.length + 1);
            nextDesign[currDesign.length] = st;
            searchDesigns(space, nextDesign, newFilter, cons);
        } else {
            int fst = last.block[0];
            int snd = last.block[last.block.length - 1];
            int from = space.to(fst, snd, snd + 1);
            int to = space.to(fst, snd, v);
            for (int el = globalFilter.nextClearBit(from); el >= 0 && el < to; el = globalFilter.nextClearBit(el + 1)) {
                NSState nextState = last.acceptElem(space, el % v);
                if (nextState != null) {
                    currDesign[li] = nextState;
                    searchDesigns(space, currDesign, globalFilter, cons);
                }
            }
        }
    }

    @Test
    public void testWithAuth() throws IOException {
        int gs = 72;
        int k = 6;
        int[] orbits = new int[]{18, 24};
        int c = GroupIndex.groupCount(gs);
        System.out.println(c);
        for (int j = 1; j <= c; j++) {
            System.out.println("Reading SmallGroup(" + gs + "," + j + ")");
            GapGroup gg = GroupIndex.gapGroup(gs, j);
            Group group = gg.group();
            List<SubGroup[]> configs = group.gSpaceConfigs(orbits);
            for (SubGroup[] config : configs) {
                GSpaceTr space;
                try {
                    space = new GSpaceTr(k, group, true, config);
                } catch (IllegalArgumentException e) {
                    System.out.println("Not empty");
                    continue;
                }
                int v = space.v();
                FixBS evenDiffs = space.evenDiffs();
                StateTr[] stab = space.getStabilized();
                Arrays.parallelSort(stab, Comparator.comparing(StateTr::block));
                int[] idxes = IntStream.range(0, stab.length).filter(i -> space.minimal(stab[i].block())).toArray();
                int[][] configIdxes = Arrays.stream(config).map(sg -> new int[]{sg.order(), sg.idx()}).toArray(int[][]::new);
                System.out.println(GroupIndex.identify(gg) + " " + v + " " + k + " configs: "
                        + Arrays.deepToString(configIdxes) + " stab: " + stab.length + " diffs: " + evenDiffs.cardinality()
                        + " auths: " + space.authLength() + " minimals: " + idxes.length);
                BiConsumer<StateTr[], NSState[]> fCons = (sts, nst) -> {
                    InversivePlane pl = new InversivePlane(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                            Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                    System.out.println(pl.fingerprint() + " " + Arrays.stream(sts).map(StateTr::block).toList()
                            + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
                };
                List<List<StateTr>> init = Collections.synchronizedList(new ArrayList<>());
                if (evenDiffs.isEmpty() && space.diffLength() % (k * (k - 1) * (k - 2)) == 0) {
                    init.add(List.of());
                }
                Arrays.stream(idxes).parallel().forEach(idx -> {
                    StateTr fstBlock = stab[idx];
                    StateTr[] filteredStab = Arrays.stream(stab, idx + 1, stab.length)
                            .filter(st -> !st.diffSet().intersects(fstBlock.diffSet()))
                            .toArray(StateTr[]::new);
                    System.out.println("For block with idx " + idx + " filtered size " + filteredStab.length);
                    searchShortCliques(space, filteredStab, evenDiffs, fstBlock, fCons, states -> {
                        if (space.minimal(states.toArray(StateTr[]::new))) {
                            init.add(states);
                        }
                    });
                    System.out.println("Block with idx " + idx + " done");
                });
                System.out.println("Init " + init.size());
                AtomicInteger ai = new AtomicInteger();
                init.parallelStream().forEach(states -> {
                    int dc = space.diffLength();
                    FixBS diffSet = new FixBS(space.diffLength());
                    FixBS filter = space.emptyFilter();
                    for (StateTr st : states) {
                        diffSet.or(st.diffSet());
                        for (int i = st.diffSet().nextSetBit(0); i >= 0; i = st.diffSet().nextSetBit(i + 1)) {
                            filter.or(space.difference(i));
                        }
                    }
                    int nc = (dc - diffSet.cardinality()) / k / (k - 1) / (k - 2);
                    if (nc == 0) {
                        fCons.accept(states.toArray(StateTr[]::new), new NSState[0]);
                        return;
                    }
                    int triple = filter.nextClearBit(0);
                    int x = triple / v / v;
                    int y = triple / v % v;
                    int z = triple % v;
                    NSState in = new NSState(new int[]{x, y}, diffSet).acceptElem(space, z);
                    searchDesigns(space, new NSState[]{in}, filter, nst -> {
                        if (nst.length < nc) {
                            return false;
                        }
                        fCons.accept(states.toArray(StateTr[]::new), nst);
                        return true;
                    });
                    int val = ai.incrementAndGet();
                    if (val % 1000 == 0) {
                        System.out.println(val);
                    }
                });
            }
        }
    }

    public record NSState(int[] block, FixBS diffSet) {
        public NSState acceptElem(GSpaceTr sp, int p) {
            int bl = block.length;
            FixBS newDiffSet = diffSet.copy();
            for (int i = 0; i < bl; i++) {
                int a = block[i];
                for (int j = i + 1; j < bl; j++) {
                    int b = block[j];
                    int d0 = sp.diffIdx(a, b, p);
                    if (newDiffSet.get(d0)) return null;
                    newDiffSet.set(d0);
                    int d1 = sp.diffIdx(b, a, p);
                    if (newDiffSet.get(d1)) return null;
                    newDiffSet.set(d1);
                    int d2 = sp.diffIdx(a, p, b);
                    if (newDiffSet.get(d2)) return null;
                    newDiffSet.set(d2);
                    int d3 = sp.diffIdx(b, p, a);
                    if (newDiffSet.get(d3)) return null;
                    newDiffSet.set(d3);
                    int d4 = sp.diffIdx(p, a, b);
                    if (newDiffSet.get(d4)) return null;
                    newDiffSet.set(d4);
                    int d5 = sp.diffIdx(p, b, a);
                    if (newDiffSet.get(d5)) return null;
                    newDiffSet.set(d5);
                }
            }
            int[] newBlock = Arrays.copyOf(block, bl + 1);
            newBlock[bl] = p;
            return new NSState(newBlock, newDiffSet);
        }
    }

    private static void searchShortCliques(GSpaceTr space, StateTr[] stab, FixBS evenDiffs,
                                           StateTr fixed,
                                           BiConsumer<StateTr[], NSState[]> fCons,
                                           Consumer<List<StateTr>> onIncomplete) {
        int diffLen = space.diffLength();
        FixBS initDiff = fixed == null ? new FixBS(diffLen) : fixed.diffSet().copy();
        FixBS remEven = evenDiffs.diff(initDiff);
        List<StateTr> curr = new ArrayList<>();
        if (fixed != null) {
            curr.add(fixed);
        }
        int[] evenBits = remEven.toArray();
        int[][] cover = new int[evenBits.length][];
        for (int e = 0; e < evenBits.length; e++) {
            int bit = evenBits[e];
            cover[e] = IntStream.range(0, stab.length)
                    .filter(i -> stab[i].diffSet().get(bit))
                    .toArray();
            if (cover[e].length == 0) {
                return;
            }
        }
        coverEven(space, stab, evenBits, cover, curr, initDiff, remEven, fCons, onIncomplete);
    }

    private static void coverEven(GSpaceTr space, StateTr[] stab, int[] evenBits, int[][] cover,
                                  List<StateTr> curr, FixBS currDiff, FixBS remEven,
                                  BiConsumer<StateTr[], NSState[]> fCons,
                                  Consumer<List<StateTr>> onIncomplete) {
        if (remEven.isEmpty()) {
            checkAndEmit(space, curr, currDiff, fCons, onIncomplete);
            StateTr[] opt = Arrays.stream(stab)
                    .filter(st -> !st.diffSet().intersects(currDiff))
                    .toArray(StateTr[]::new);
            extendOptional(space, opt, 0, curr, currDiff, fCons, onIncomplete);
            return;
        }
        int bestE = -1;
        int bestCount = Integer.MAX_VALUE;
        for (int e = 0; e < evenBits.length; e++) {
            if (!remEven.get(evenBits[e])) {
                continue;
            }
            int cnt = 0;
            for (int idx : cover[e]) {
                if (!stab[idx].diffSet().intersects(currDiff)) {
                    if (++cnt >= bestCount) {
                        break;
                    }
                }
            }
            if (cnt == 0) {
                return;
            }
            if (cnt < bestCount) {
                bestCount = cnt;
                bestE = e;
            }
        }
        for (int idx : cover[bestE]) {
            StateTr st = stab[idx];
            if (st.diffSet().intersects(currDiff)) {
                continue;
            }
            FixBS nextDiff = currDiff.copy();
            nextDiff.or(st.diffSet());
            FixBS nextRemEven = remEven.diff(st.diffSet());
            curr.add(st);
            coverEven(space, stab, evenBits, cover, curr, nextDiff, nextRemEven, fCons, onIncomplete);
            curr.removeLast();
        }
    }

    private static void extendOptional(GSpaceTr space, StateTr[] opt, int start,
                                       List<StateTr> curr, FixBS currDiff,
                                       BiConsumer<StateTr[], NSState[]> fCons,
                                       Consumer<List<StateTr>> onIncomplete) {
        for (int i = start; i < opt.length; i++) {
            StateTr st = opt[i];
            if (st.diffSet().intersects(currDiff)) {
                continue;
            }
            FixBS nextDiff = currDiff.copy();
            nextDiff.or(st.diffSet());
            curr.add(st);
            checkAndEmit(space, curr, nextDiff, fCons, onIncomplete);
            extendOptional(space, opt, i + 1, curr, nextDiff, fCons, onIncomplete);
            curr.removeLast();
        }
    }

    private static void checkAndEmit(GSpaceTr space, List<StateTr> curr, FixBS currDiff,
                                     BiConsumer<StateTr[], NSState[]> fCons,
                                     Consumer<List<StateTr>> onIncomplete) {
        int k = space.k();
        int diffLen = space.diffLength();
        int card = currDiff.cardinality();
        if ((diffLen - card) % (k * (k - 1) * (k - 2)) != 0) {
            return;
        }
        if (card == diffLen) {
            fCons.accept(curr.toArray(StateTr[]::new), new NSState[0]);
        } else {
            onIncomplete.accept(List.copyOf(curr));
        }
    }
}
