package ua.ihromant.mathutils;

import org.junit.jupiter.api.Test;
import ua.ihromant.mathutils.g.GSpace1;
import ua.ihromant.mathutils.g.NSState;
import ua.ihromant.mathutils.g.OrbitFilter;
import ua.ihromant.mathutils.g.State1;
import ua.ihromant.mathutils.group.CyclicGroup;
import ua.ihromant.mathutils.group.GapGroup;
import ua.ihromant.mathutils.group.GapInteractor;
import ua.ihromant.mathutils.group.Group;
import ua.ihromant.mathutils.group.GroupIndex;
import ua.ihromant.mathutils.group.SemiDirectProduct;
import ua.ihromant.mathutils.group.SubGroup;
import ua.ihromant.mathutils.util.FixBS;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public class Applicator7Test {
    @Test
    public void generateAll() throws IOException {
        int gs = 39;
        int k = 6;
        int[] orbits = new int[]{1, 13, 13, 39};
        int c = GroupIndex.groupCount(gs);
        System.out.println(c);
        for (int j = 1; j <= c; j++) {
            System.out.println("Reading SmallGroup(" + gs + "," + j + ")");
            GapGroup gg = GroupIndex.gapGroup(gs, j);
            Group group = gg.group();
            List<SubGroup[]> configs = group.gSpaceConfigs(orbits);
            for (SubGroup[] config : configs) {
                GSpace1 space;
                try {
                    space = new GSpace1(k, group, false, config);
                } catch (IllegalArgumentException e) {
                    System.out.println("Not empty");
                    continue;
                }
                int v = space.v();
                FixBS evenDiffs = space.evenDiffs();
                State1[] stab = getStabilized(space);
                int[][] idxes = Arrays.stream(config).map(sg -> new int[]{sg.order(), sg.idx()}).toArray(int[][]::new);
                System.out.println(GroupIndex.identify(gg) + " " + v + " " + k + " configs: "
                        + Arrays.deepToString(idxes) + " stab: " + stab.length + " diffs: " + evenDiffs.cardinality());
                BiConsumer<State1[], NSState[]> fCons = (sts, nst) -> {
                    Liner l = new Liner(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                            Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                    System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + Arrays.stream(sts).map(State1::block).toList()
                            + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
                };
                List<List<State1>> init = new ArrayList<>();
                searchShortCliques(space, stab, evenDiffs, null, fCons, init::add);
                System.out.println("Init " + init.size());
                AtomicInteger ai = new AtomicInteger();
                init.parallelStream().forEach(states -> {
                    int dc = space.diffLength();
                    OrbitFilter of = space.emptyOf();
                    FixBS diffSet = new FixBS(space.diffLength());
                    for (State1 st : states) {
                        st.updateFilter(of, space);
                        diffSet.or(st.diffSet());
                        dc = dc - st.diffSet().cardinality();
                    }
                    int nc = dc / k / (k - 1);
                    if (nc == 0) {
                        fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                        return;
                    }
                    int nextOrbit = of.currOrbit(v);
                    int snd = of.filters()[nextOrbit].nextClearBit(0);
                    NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, diffSet, of).acceptElem(space, snd);
                    searchDesigns(space, new NSState[]{in}, nst -> {
                        if (nst.length < nc) {
                            return false;
                        }
                        fCons.accept(states.toArray(State1[]::new), nst);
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
    public void generateByList() throws IOException {
        int gs = 2646;
        int k = 6;
        int[] orbits = new int[]{441};
        int ctr = 0;
        for (GroupIter it = new GroupIter(gs); it.hasNext(); ) {
            List<List<List<Integer>>> cycles = it.next();
            System.out.println("Reading SmallGroup(" + gs + "," + ++ctr + ")");
            int[][] gens = GroupIndex.toGens(cycles);
            GapGroup gg = new GapGroup(GroupIndex.permGroup(gens).asTable(), cycles);
            Group group = gg.group();
            List<SubGroup[]> configs = group.gSpaceConfigs(orbits);
            for (SubGroup[] config : configs) {
                GSpace1 space;
                try {
                    space = new GSpace1(k, group, false, config);
                } catch (IllegalArgumentException e) {
                    System.out.println("Not empty");
                    continue;
                }
                int v = space.v();
                FixBS evenDiffs = space.evenDiffs();
                State1[] stab = getStabilized(space);
                int[][] idxes = Arrays.stream(config).map(sg -> new int[]{sg.order(), sg.idx()}).toArray(int[][]::new);
                System.out.println(GroupIndex.identify(gg) + " " + v + " " + k + " configs: "
                        + Arrays.deepToString(idxes) + " stab: " + stab.length + " diffs: " + evenDiffs.cardinality());
                BiConsumer<State1[], NSState[]> fCons = (sts, nst) -> {
                    Liner l = new Liner(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                            Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                    System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + Arrays.stream(sts).map(State1::block).toList()
                            + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
                };
                List<List<State1>> init = new ArrayList<>();
                searchShortCliques(space, stab, evenDiffs, null, fCons, init::add);
                System.out.println("Init " + init.size());
                AtomicInteger ai = new AtomicInteger();
                init.parallelStream().forEach(states -> {
                    int dc = space.diffLength();
                    OrbitFilter of = space.emptyOf();
                    FixBS diffSet = new FixBS(space.diffLength());
                    for (State1 st : states) {
                        st.updateFilter(of, space);
                        diffSet.or(st.diffSet());
                        dc = dc - st.diffSet().cardinality();
                    }
                    int nc = dc / k / (k - 1);
                    if (nc == 0) {
                        fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                        return;
                    }
                    int nextOrbit = of.currOrbit(v);
                    int snd = of.filters()[nextOrbit].nextClearBit(0);
                    NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, diffSet, of).acceptElem(space, snd);
                    searchDesigns(space, new NSState[]{in}, nst -> {
                        if (nst.length < nc) {
                            return false;
                        }
                        fCons.accept(states.toArray(State1[]::new), nst);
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
    public void generateInitial() throws IOException {
        int k = 5;
        int[] orbits = new int[]{13, 13, 39};
        Group group = new SemiDirectProduct(new CyclicGroup(13), new CyclicGroup(3));
        int[] config = Arrays.stream(orbits).map(i -> group.order() / i).toArray();
        GSpace1 space = new GSpace1(k, group, true, config);
        int v = space.v();
        FixBS evenDiffs = space.evenDiffs();
        State1[] stab = getStabilized(space);
        System.out.println(GroupIndex.identify(group) + " " + v + " " + k + " configs: "
                + Arrays.toString(config) + " stab: " + stab.length + " diffs: " + evenDiffs.cardinality());
        Path p = Path.of("/home/ihromant/maths/g-spaces/initial", k + "-" + group.name() + "-"
                + Arrays.stream(config).mapToObj(Integer::toString).collect(Collectors.joining(",")) + "-beg.txt");
        BiConsumer<State1[], NSState[]> fCons = (sts, nst) -> {
            try {
                Files.writeString(p, Stream.concat(Arrays.stream(sts).map(State1::block),
                        Arrays.stream(nst).map(st -> FixBS.of(v, st.block()))).sorted().map(FixBS::toString).collect(Collectors.joining(" ")) + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        };
        List<List<State1>> init = new ArrayList<>();
        searchShortCliques(space, stab, evenDiffs, null, fCons, init::add);
        System.out.println("Init " + init.size());
        AtomicInteger ai = new AtomicInteger();
        init.parallelStream().forEach(states -> {
            int dc = space.diffLength();
            OrbitFilter of = space.emptyOf();
            FixBS diffSet = new FixBS(space.diffLength());
            for (State1 st : states) {
                st.updateFilter(of, space);
                diffSet.or(st.diffSet());
                dc = dc - st.diffSet().cardinality();
            }
            int nextOrbit = of.currOrbit(v);
            int snd = of.filters()[nextOrbit].nextClearBit(0);
            NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, diffSet, of).acceptElem(space, snd);
            searchDesigns(space, new NSState[]{in}, nst -> {
                FixBS[] arr = Stream.concat(states.stream().map(State1::block), Arrays.stream(nst).map(st -> FixBS.of(v, st.block()))).sorted().toArray(FixBS[]::new);
                if (space.parMinimal(arr)) {
                    fCons.accept(states.toArray(State1[]::new), nst);
                }
                return true;
            });
            int val = ai.incrementAndGet();
            if (val % 1000 == 0) {
                System.out.println(val);
            }
        });
    }

    @Test
    public void byInitial() throws IOException {
        int k = 5;
        Group group = new SemiDirectProduct(new CyclicGroup(13), new CyclicGroup(3));
        int[] orbits = new int[]{13, 13, 39};
        int[] config = Arrays.stream(orbits).map(i -> group.order() / i).toArray();
        GSpace1 space = new GSpace1(k, group, false, config);
        File f = new File("/home/ihromant/maths/g-spaces/initial", k + "-" + group.name() + "-"
                + Arrays.stream(config).mapToObj(Integer::toString).collect(Collectors.joining(",")) + ".txt");
        File beg = new File("/home/ihromant/maths/g-spaces/initial", k + "-" + group.name() + "-"
                + Arrays.stream(config).mapToObj(Integer::toString).collect(Collectors.joining(",")) + "-beg.txt");
        try (FileOutputStream fos = new FileOutputStream(f, true);
             BufferedOutputStream bos = new BufferedOutputStream(fos);
             PrintStream ps = new PrintStream(bos);
             FileInputStream allFis = new FileInputStream(beg);
             InputStreamReader allIsr = new InputStreamReader(allFis);
             BufferedReader allBr = new BufferedReader(allIsr);
             FileInputStream fis = new FileInputStream(f);
             InputStreamReader isr = new InputStreamReader(fis);
             BufferedReader br = new BufferedReader(isr)) {
            int v = space.v();
            Set<List<FixBS>> set = allBr.lines().map(l -> ApplicatorTest.readPartial(l, v)).collect(Collectors.toSet());
            List<Liner> liners = Collections.synchronizedList(new ArrayList<>());
            br.lines().forEach(l -> {
                if (l.contains("[{")) {
                    String[] split = l.substring(2, l.length() - 2).split("}, \\{");
                    List<FixBS> base = Arrays.stream(split).map(bl -> FixBS.of(v, Arrays.stream(bl.split(", "))
                            .mapToInt(Integer::parseInt).toArray())).toList();
                    Liner lnr = new Liner(v, base.stream().flatMap(space::blocks).toArray(int[][]::new));
                    liners.add(lnr);
                    System.out.println(lnr.hyperbolicFreq() + " " + l);
                } else {
                    set.remove(ApplicatorTest.readPartial(l, v));
                }
            });
            List<List<FixBS>> tuples = new ArrayList<>(set);
            System.out.println(GroupIndex.identify(group) + " Tuples size: " + tuples.size());
            AtomicInteger cnt = new AtomicInteger();
            BiConsumer<State1[], NSState[]> fCons = (arr, nst) -> {
                ps.println(Stream.concat(Arrays.stream(arr).map(State1::block), Arrays.stream(nst).map(el -> FixBS.of(v, el.block()))).toList());
                ps.flush();
                Liner l = new Liner(space.v(), Stream.concat(Arrays.stream(arr).map(State1::block),
                                Arrays.stream(nst).map(el -> FixBS.of(v, el.block()))).flatMap(space::blocks).toArray(int[][]::new));
                liners.add(l);
                System.out.println(l.hyperbolicFreq() + " " + Stream.concat(Arrays.stream(arr).map(State1::block), Arrays.stream(nst).map(el -> FixBS.of(v, el.block()))).toList());
            };
            tuples.stream().parallel().forEach(lst -> {
                State1[] states = new State1[lst.size()];
                for (int i = 0; i < lst.size(); i++) {
                    states[i] = State1.fromBlock(space, lst.get(i));
                }
                int dc = space.diffLength();
                OrbitFilter of = space.emptyOf();
                FixBS diffSet = new FixBS(space.diffLength());
                for (State1 st : states) {
                    st.updateFilter(of, space);
                    diffSet.or(st.diffSet());
                    dc = dc - st.diffSet().cardinality();
                }
                int nc = dc / k / (k - 1);
                if (nc == 0) {
                    fCons.accept(states, new NSState[0]);
                    return;
                }
                int nextOrbit = of.currOrbit(v);
                int snd = of.filters()[nextOrbit].nextClearBit(0);
                NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, diffSet, of).acceptElem(space, snd);
                searchDesigns(space, new NSState[]{in}, nst -> {
                    if (nst.length < nc) {
                        return false;
                    }
                    fCons.accept(states, nst);
                    return true;
                });
                int vl = cnt.incrementAndGet();
                if (vl % 100 == 0) {
                    System.out.println(vl);
                }
                ps.println(lst.stream().map(FixBS::toString).collect(Collectors.joining(" ")));
                ps.flush();
            });
            System.out.println("Results " + liners.size());
        }
    }

    @Test
    public void generateSpecific() throws IOException {
        int k = 6;
        int[] orbits = new int[]{1, 13, 13, 39};
        Group group = new SemiDirectProduct(new CyclicGroup(13), new CyclicGroup(3));
        List<SubGroup[]> configs = group.gSpaceConfigs(orbits);
        for (SubGroup[] config : configs) {
            GSpace1 space;
            try {
                space = new GSpace1(k, group, false, config);
            } catch (IllegalArgumentException e) {
                System.out.println("Not empty");
                continue;
            }
            int v = space.v();
            FixBS evenDiffs = space.evenDiffs();
            State1[] stab = getStabilized(space);
            int[][] idxes = Arrays.stream(config).map(sg -> new int[]{sg.order(), sg.idx()}).toArray(int[][]::new);
            System.out.println(GroupIndex.identify(group) + " " + v + " " + k + " configs: "
                    + Arrays.deepToString(idxes) + " stab: " + stab.length + " diffs: " + evenDiffs.cardinality());
            BiConsumer<State1[], NSState[]> fCons = (sts, nst) -> {
                Liner l = new Liner(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                        Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + Arrays.stream(sts).map(State1::block).toList()
                        + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
            };
            List<List<State1>> init = new ArrayList<>();
            searchShortCliques(space, stab, evenDiffs, null, fCons, init::add);
            System.out.println("Init " + init.size());
            AtomicInteger ai = new AtomicInteger();
            init.parallelStream().forEach(states -> {
                int dc = space.diffLength();
                OrbitFilter of = space.emptyOf();
                FixBS diffSet = new FixBS(space.diffLength());
                for (State1 st : states) {
                    st.updateFilter(of, space);
                    diffSet.or(st.diffSet());
                    dc = dc - st.diffSet().cardinality();
                }
                int nc = dc / k / (k - 1);
                if (nc == 0) {
                    fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                    return;
                }
                int nextOrbit = of.currOrbit(v);
                int snd = of.filters()[nextOrbit].nextClearBit(0);
                NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, diffSet, of).acceptElem(space, snd);
                searchDesigns(space, new NSState[]{in}, nst -> {
                    if (nst.length < nc) {
                        return false;
                    }
                    fCons.accept(states.toArray(State1[]::new), nst);
                    return true;
                });
                int val = ai.incrementAndGet();
                if (val % 1000 == 0) {
                    System.out.println(val);
                }
            });
        }
    }

    @Test
    public void generateByOne() throws IOException {
        int gs = 147;
        int k = 4;
        int[] orbits = new int[]{49};
        int c = GroupIndex.groupCount(gs);
        System.out.println(c);
        for (int j = 1; j <= c; j++) {
            System.out.println("Reading SmallGroup(" + gs + "," + j + ")");
            GapGroup gg = GroupIndex.gapGroup(gs, j);
            Group group = gg.group();
            List<SubGroup[]> configs = group.gSpaceConfigs(orbits);
            for (SubGroup[] config : configs) {
                GSpace1 space;
                try {
                    space = new GSpace1(k, group, false, config);
                } catch (IllegalArgumentException e) {
                    System.out.println("Not empty");
                    continue;
                }
                int v = space.v();
                FixBS evenDiffs = space.evenDiffs();
                State1[] stab = getStabilized(space);
                int[][] idxes = Arrays.stream(config).map(sg -> new int[]{sg.order(), sg.idx()}).toArray(int[][]::new);
                System.out.println(GroupIndex.identify(gg) + " " + v + " " + k + " configs: "
                        + Arrays.deepToString(idxes) + " stab: " + stab.length + " diffs: " + evenDiffs.cardinality());
                BiConsumer<State1[], NSState[]> fCons = (sts, nst) -> {
                    Liner l = new Liner(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                            Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                    System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + Arrays.stream(sts).map(State1::block).toList()
                            + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
                };
                searchShortCliques(space, stab, evenDiffs, null, fCons, states -> {
                    FixBS diffSet = new FixBS(space.diffLength());
                    OrbitFilter of = space.emptyOf();
                    for (State1 st : states) {
                        diffSet.or(st.diffSet());
                        st.updateFilter(of, space);
                    }
                    int nc = (space.diffLength() - diffSet.cardinality()) / k / (k - 1);
                    System.out.println("Begin " + nc + " " + states.stream().map(State1::block).toList());
                    int nextOrbit = of.currOrbit(v);
                    int snd = of.filters()[nextOrbit].nextClearBit(0);
                    NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, diffSet, of).acceptElem(space, snd);
                    searchDesigns(space, new NSState[]{in}, nst -> {
                        if (nst.length < nc) {
                            return false;
                        }
                        fCons.accept(states.toArray(State1[]::new), nst);
                        return true;
                    });
                    System.out.println("Done");
                });
            }
        }
    }

    @Test
    public void generateWithAuth() throws IOException {
        int gs = 39;
        int k = 6;
        int[] orbits = new int[]{1, 13, 13, 39};
        int c = GroupIndex.groupCount(gs);
        System.out.println(c);
        for (int j = 1; j <= c; j++) {
            System.out.println("Reading SmallGroup(" + gs + "," + j + ")");
            GapGroup gg = GroupIndex.gapGroup(gs, j);
            Group group = gg.group();
            List<SubGroup[]> configs = group.gSpaceConfigs(orbits);
            for (SubGroup[] config : configs) {
                GSpace1 space;
                try {
                    space = new GSpace1(k, group, true, config);
                } catch (IllegalArgumentException e) {
                    System.out.println("Not empty");
                    continue;
                }
                int v = space.v();
                FixBS evenDiffs = space.evenDiffs();
                State1[] stab = Arrays.stream(getStabilized(space)).parallel().map(bl -> bl.minimizeBlock(space)).toArray(State1[]::new);
                Arrays.parallelSort(stab, Comparator.comparing(State1::block));
                int[] idxes = IntStream.range(0, stab.length).filter(i -> space.minimal(stab[i].block())).toArray();
                int[][] configIdxes = Arrays.stream(config).map(sg -> new int[]{sg.order(), sg.idx()}).toArray(int[][]::new);
                System.out.println(GroupIndex.identify(gg) + " " + v + " " + k + " configs: " + Arrays.deepToString(configIdxes) + " auths: " + space.authLength()
                        + " minimals: " + idxes.length + " stab: " + stab.length + " diffs: " + evenDiffs.cardinality());
                BiConsumer<State1[], NSState[]> fCons = (sts, nst) -> {
                    Liner l = new Liner(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                            Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                    System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + Arrays.stream(sts).map(State1::block).toList()
                            + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
                };
                List<List<State1>> init = Collections.synchronizedList(new ArrayList<>());
                if (evenDiffs.isEmpty() && space.diffLength() % (k * k - k) == 0) {
                    init.add(List.of());
                }
                Arrays.stream(idxes).parallel().forEach(idx -> {
                    State1 fstBlock = stab[idx];
                    State1[] filteredStab = Arrays.stream(stab, idx + 1, stab.length)
                            .filter(st -> !st.diffSet().intersects(fstBlock.diffSet()))
                            .toArray(State1[]::new);
                    System.out.println("For block with idx " + idx + " filtered size " + filteredStab.length);
                    searchShortCliques(space, filteredStab, evenDiffs, fstBlock, fCons, init::add);
                    System.out.println("Block with idx " + idx + " done");
                });
                System.out.println("Init " + init.size());
                AtomicInteger ai = new AtomicInteger();
                init.parallelStream().forEach(states -> {
                    int dc = space.diffLength();
                    OrbitFilter of = space.emptyOf();
                    FixBS diffSet = new FixBS(space.diffLength());
                    for (State1 st : states) {
                        st.updateFilter(of, space);
                        diffSet.or(st.diffSet());
                        dc = dc - st.diffSet().cardinality();
                    }
                    int nc = dc / k / (k - 1);
                    if (nc == 0) {
                        fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                        return;
                    }
                    int nextOrbit = of.currOrbit(v);
                    int snd = of.filters()[nextOrbit].nextClearBit(0);
                    NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, diffSet, of).acceptElem(space, snd);
                    searchDesigns(space, new NSState[]{in}, nst -> {
                        if (nst.length < nc) {
                            return false;
                        }
                        fCons.accept(states.toArray(State1[]::new), nst);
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
    public void generateByOneWithAuth() throws IOException {
        int gs = 39;
        int k = 6;
        int[] orbits = new int[]{1, 13, 13, 39};
        int c = GroupIndex.groupCount(gs);
        System.out.println(c);
        for (int j = 1; j <= c; j++) {
            System.out.println("Reading SmallGroup(" + gs + "," + j + ")");
            GapGroup gg = GroupIndex.gapGroup(gs, j);
            Group group = gg.group();
            List<SubGroup[]> configs = group.gSpaceConfigs(orbits);
            for (SubGroup[] config : configs) {
                GSpace1 space;
                try {
                    space = new GSpace1(k, group, true, config);
                } catch (IllegalArgumentException e) {
                    System.out.println("Not empty");
                    continue;
                }
                int v = space.v();
                FixBS evenDiffs = space.evenDiffs();
                State1[] stab = Arrays.stream(getStabilized(space)).parallel().map(bl -> bl.minimizeBlock(space)).toArray(State1[]::new);
                Arrays.parallelSort(stab, Comparator.comparing(State1::block));
                int[] idxes = IntStream.range(0, stab.length).filter(i -> space.minimal(stab[i].block())).toArray();
                int[][] configIdxes = Arrays.stream(config).map(sg -> new int[]{sg.order(), sg.idx()}).toArray(int[][]::new);
                System.out.println(GroupIndex.identify(gg) + " " + v + " " + k + " configs: " + Arrays.deepToString(configIdxes) + " auths: " + space.authLength()
                        + " minimals: " + idxes.length + " stab: " + stab.length + " diffs: " + evenDiffs.cardinality());
                BiConsumer<State1[], NSState[]> fCons = (sts, nst) -> {
                    Liner l = new Liner(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                            Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                    System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + Arrays.stream(sts).map(State1::block).toList()
                            + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
                };
                if (evenDiffs.isEmpty() && space.diffLength() % (k * k - k) == 0) {
                    int nc = space.diffLength() / k / (k - 1);
                    OrbitFilter of = space.emptyOf();
                    int nextOrbit = of.currOrbit(v);
                    int snd = of.filters()[nextOrbit].nextClearBit(0);
                    NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, new FixBS(space.diffLength()), of).acceptElem(space, snd);
                    searchDesigns(space, new NSState[]{in}, nst -> {
                        if (nst.length < nc) {
                            return false;
                        }
                        fCons.accept(new State1[0], nst);
                        return true;
                    });
                }
                Arrays.stream(idxes).parallel().forEach(idx -> {
                    State1 fstBlock = stab[idx];
                    State1[] filteredStab = Arrays.stream(stab, idx + 1, stab.length)
                            .filter(st -> !st.diffSet().intersects(fstBlock.diffSet()))
                            .toArray(State1[]::new);
                    System.out.println("For block with idx " + idx + " filtered size " + filteredStab.length);
                    searchShortCliques(space, filteredStab, evenDiffs, fstBlock, fCons, states -> {
                        FixBS diffSet = new FixBS(space.diffLength());
                        OrbitFilter of = space.emptyOf();
                        for (State1 st : states) {
                            diffSet.or(st.diffSet());
                            st.updateFilter(of, space);
                        }
                        int nc = (space.diffLength() - diffSet.cardinality()) / k / (k - 1);
                        System.out.println("Begin " + nc + " " + states.stream().map(State1::block).toList());
                        int nextOrbit = of.currOrbit(v);
                        int snd = of.filters()[nextOrbit].nextClearBit(0);
                        NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, diffSet, of).acceptElem(space, snd);
                        searchDesigns(space, new NSState[]{in}, nst -> {
                            if (nst.length < nc) {
                                return false;
                            }
                            fCons.accept(states.toArray(State1[]::new), nst);
                            return true;
                        });
                    });
                    System.out.println("Block with idx " + idx + " done");
                });
            }
        }
    }

    private static void searchDesigns(GSpace1 space, NSState[] currDesign, Predicate<NSState[]> cons) {
        int v = space.v();
        int li = currDesign.length - 1;
        NSState last = currDesign[li];
        OrbitFilter of = last.of();
        int[] block = last.block();
        int bl = block.length;
        if (bl == space.k()) {
            if (cons.test(currDesign)) {
                return;
            }
            int nextOrbit = of.currOrbit(v);
            int snd = of.filters()[nextOrbit].nextClearBit(0);
            NSState st = new NSState(new int[]{space.oBeg(nextOrbit)}, last.diffSet(), of).acceptElem(space, snd);
            NSState[] nextDesign = Arrays.copyOf(currDesign, currDesign.length + 1);
            nextDesign[currDesign.length] = st;
            searchDesigns(space, nextDesign, cons);
        } else {
            FixBS ftr = of.filters()[space.orbIdx(block[0])];
            int prev = block[bl - 1];
            for (int el = ftr.nextClearBit(prev + 1); el >= 0 && el < v; el = ftr.nextClearBit(el + 1)) {
                NSState nextState = last.acceptElem(space, el);
                if (nextState != null) {
                    currDesign[li] = nextState;
                    searchDesigns(space, currDesign, cons);
                }
            }
        }
    }

    private static boolean isMinimal(FixBS block, int[][] auths, int v) {
        return Arrays.stream(auths).parallel().allMatch(auth -> {
            FixBS alt = new FixBS(v);
            for (int el = block.nextSetBit(0); el >= 0; el = block.nextSetBit(el + 1)) {
                alt.set(auth[el]);
            }
            return alt.compareTo(block) >= 0;
        });
    }

    private static void searchDesignsMin(GSpace1 space, int[][] auths, NSState[] currDesign, Predicate<NSState[]> cons) {
        int v = space.v();
        int li = currDesign.length - 1;
        NSState last = currDesign[li];
        OrbitFilter of = last.of();
        int[] block = last.block();
        int bl = block.length;
        if (bl == space.k()) {
            if (cons.test(currDesign)) {
                return;
            }
            int nextOrbit = of.currOrbit(v);
            int snd = of.filters()[nextOrbit].nextClearBit(0);
            NSState st = new NSState(new int[]{space.oBeg(nextOrbit)}, last.diffSet(), of).acceptElem(space, snd);
            NSState[] nextDesign = Arrays.copyOf(currDesign, currDesign.length + 1);
            nextDesign[currDesign.length] = st;
            searchDesigns(space, nextDesign, cons);
        } else {
            FixBS ftr = of.filters()[space.orbIdx(block[0])];
            int prev = block[bl - 1];
            for (int el = ftr.nextClearBit(prev + 1); el >= 0 && el < v; el = ftr.nextClearBit(el + 1)) {
                NSState nextState = last.acceptElem(space, el);
                if (nextState != null && isMinimal(FixBS.of(v, nextState.block()), auths, v)) {
                    currDesign[li] = nextState;
                    searchDesignsMin(space, auths, currDesign, cons);
                }
            }
        }
    }

    @Test
    public void testTrivial() throws IOException {
        Group group = GroupIndex.group(39, 1);
        int k = 7;
        GSpace1 space = new GSpace1(k, group, false, 3, 1, 1);
        int v = space.v();
        FixBS evenDiffs = space.evenDiffs();
        if (!evenDiffs.isEmpty()) {
            throw new IllegalStateException();
        }
        Consumer<NSState[]> fCons = nst -> {
            Liner l = new Liner(space.v(), Arrays.stream(nst).flatMap(st -> space.blocks(st.block())).toArray(int[][]::new));
            System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
        };
        if (space.diffLength() % (k * k - k) != 0) {
            throw new IllegalStateException();
        }
        int nc = space.diffLength() / k / (k - 1);
        OrbitFilter of = space.emptyOf();
        int nextOrbit = of.currOrbit(v);
        int snd = of.filters()[nextOrbit].nextClearBit(0);
        NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, new FixBS(space.diffLength()), of).acceptElem(space, snd);
        int[][] auths = IntStream.range(0, space.authLength()).mapToObj(space::auth).toArray(int[][]::new);
        searchDesignsMin(space, auths, new NSState[]{in}, nst -> {
            if (nst.length < nc) {
                return false;
            }
            fCons.accept(nst);
            return true;
        });
    }

    @Test
    public void testAlmostTrivial() {
        Group group = new SemiDirectProduct(new CyclicGroup(287), new CyclicGroup(5));
        int k = 8;
        GSpace1 space = new GSpace1(k, group, true, 5, 1435);
        int v = space.v();
        State1 stabilized = State1.fromBlock(space, FixBS.of(v, IntStream.concat(IntStream.range(0, 7).map(i -> i * 41), IntStream.of(v - 1)).toArray()));
        FixBS evenDiffs = space.evenDiffs().diff(stabilized.diffSet());
        if (!evenDiffs.isEmpty()) {
            throw new IllegalStateException();
        }
        Consumer<NSState[]> fCons = nst -> {
            Liner l = new Liner(space.v(), Stream.concat(space.blocks(stabilized.block()),
                    Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
            System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
        };
        if ((space.diffLength() - stabilized.diffSet().cardinality()) % (k * k - k) != 0) {
            throw new IllegalStateException();
        }
        int nc = (space.diffLength() - stabilized.diffSet().cardinality()) / k / (k - 1);
        OrbitFilter of = space.emptyOf();
        stabilized.updateFilter(of, space);
        int nextOrbit = of.currOrbit(v);
        int snd = of.filters()[nextOrbit].nextClearBit(0);
        FixBS diffSet = new FixBS(space.diffLength());
        diffSet.or(stabilized.diffSet());
        NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, diffSet, of).acceptElem(space, snd);
        Set<FixBS> stabOrbit = IntStream.range(0, space.gOrd())
                .mapToObj(g -> space.mapBlock(stabilized.block(), g))
                .collect(Collectors.toSet());
        int[][] stabAuths = IntStream.range(0, space.authLength())
                .mapToObj(space::auth)
                .filter(auth -> {
                    FixBS img = new FixBS(v);
                    for (int el = stabilized.block().nextSetBit(0); el >= 0; el = stabilized.block().nextSetBit(el + 1)) {
                        img.set(auth[el]);
                    }
                    return stabOrbit.contains(img);
                })
                .toArray(int[][]::new);
        searchDesignsMin(space, stabAuths, new NSState[]{in}, nst -> {
            if (nst.length < nc) {
                return false;
            }
            fCons.accept(nst);
            return true;
        });
    }

    @Test
    public void trivialByGraph() throws IOException {
        Group group = GroupIndex.group(39, 1);
        int k = 6;
        GSpace1 space = new GSpace1(k, group, false, 3, 1, 1);
        FixBS evenDiffs = space.evenDiffs();
        if (!evenDiffs.isEmpty()) {
            throw new IllegalStateException();
        }
        Map<FixBS, NSState> states = new HashMap<>();
        Predicate<NSState[]> cons = (nst) -> {
            states.putIfAbsent(nst[0].diffSet(), nst[0]);
            return true;
        };
        for (int fst : space.oBeg()) {
            OrbitFilter whiteList = space.emptyOf();
            NSState nst = new NSState(new int[]{fst}, new FixBS(space.diffLength()), whiteList);
            searchDesigns(space, new NSState[]{nst}, cons);
        }
        System.out.println(states.size());
    }

    private static State1[] getStabilized(GSpace1 sp, int... blockHint) {
        int k = sp.k();
        int v = sp.v();
        int b = v * (v - 1) / k / (k - 1);
        Group table = sp.group();
        List<SubGroup> sgs = table.subGroups();
        AtomicBoolean ab = new AtomicBoolean();
        for (int ord : blockHint) {
            for (SubGroup sg : sgs) {
                if (sg.order() != table.order() / ord) {
                    continue;
                }
                subStabilized(sp, sg, _ -> ab.set(true));
                if (ab.get()) {
                    break;
                }
            }
            if (!ab.get()) {
                return new State1[0];
            }
            ab.set(false);
        }
        Map<FixBS, State1> states = new ConcurrentHashMap<>();
        Consumer<State1> cons = st -> states.putIfAbsent(st.minimizeBlock(sp).block(), st);
        sgs.parallelStream().forEach(sg -> {
            if (sg.order() == 1 || table.order() / sg.order() > b) {
                return;
            }
            subStabilized(sp, sg, cons);
        });
        return states.values().toArray(State1[]::new);
    }

    private record Coset(int[] elems, FixBS selfDiff) {}

    private static void subStabilized(GSpace1 sp, SubGroup sg, Consumer<State1> cons) {
        int k = sp.k();
        int diffLen = sp.diffLength();
        List<Coset> cosets = cosets(sp, sg, k);
        int n = cosets.size();
        if (n == 0) {
            return;
        }
        int[] initial = IntStream.range(0, n).filter(i -> Arrays.stream(sp.oBeg())
                .anyMatch(ob -> Arrays.binarySearch(cosets.get(i).elems, ob) >= 0)).toArray();
        FixBS[] comp = comp(cosets, sp, sg);
        FixBS[] diffStack = new FixBS[k + 1];
        FixBS[] currStack = new FixBS[k + 1];
        for (int d = 0; d <= k; d++) {
            diffStack[d] = new FixBS(diffLen);
            currStack[d] = new FixBS(n);
        }
        FixBS crossTmp = new FixBS(diffLen);
        int[] chosen = new int[k];
        for (int i : initial) {
            Coset fst = cosets.get(i);
            if (fst.elems.length == k) {
                cons.accept(new State1(FixBS.of(sp.v(), fst.elems), sg.elems(), fst.selfDiff.copy(), null, k));
                continue;
            }
            chosen[0] = i;
            diffStack[0].copyFrom(fst.selfDiff);
            currStack[0].copyFrom(comp[i]);
            findStab(cosets, comp, sp, sg, 1, fst.elems.length, chosen, diffStack, currStack, crossTmp, cons);
        }
    }

    private static void findStab(List<Coset> cosets, FixBS[] comp, GSpace1 sp, SubGroup sg,
                                 int depth, int size, int[] chosen,
                                 FixBS[] diffStack, FixBS[] currStack, FixBS crossTmp,
                                 Consumer<State1> cons) {
        int k = sp.k();
        int v = sp.v();
        FixBS curr = currStack[depth - 1];
        FixBS prevDiff = diffStack[depth - 1];
        FixBS nextDiff = diffStack[depth];
        FixBS nextCurr = currStack[depth];
        ex: for (int i = curr.nextSetBit(0); i >= 0; i = curr.nextSetBit(i + 1)) {
            Coset cos = cosets.get(i);
            int nextSize = size + cos.elems.length;
            if (nextSize > k || prevDiff.intersects(cos.selfDiff)) {
                continue;
            }
            nextDiff.copyFrom(prevDiff);
            nextDiff.or(cos.selfDiff);
            for (int t = 0; t < depth; t++) {
                int a0 = cosets.get(chosen[t]).elems[0];
                crossTmp.clear();
                for (int b : cos.elems) {
                    crossTmp.set(sp.diffIdx(a0 * v + b));
                    crossTmp.set(sp.diffIdx(b * v + a0));
                }
                if (nextDiff.intersects(crossTmp)) {
                    continue ex;
                }
                nextDiff.or(crossTmp);
            }
            chosen[depth] = i;
            if (nextSize == k) {
                FixBS block = new FixBS(v);
                for (int t = 0; t <= depth; t++) {
                    for (int el : cosets.get(chosen[t]).elems) {
                        block.set(el);
                    }
                }
                cons.accept(new State1(block, sg.elems(), nextDiff.copy(), null, k));
            } else {
                nextCurr.copyFrom(curr);
                nextCurr.and(comp[i]);
                if (!nextCurr.isEmpty()) {
                    findStab(cosets, comp, sp, sg, depth + 1, nextSize, chosen, diffStack, currStack, crossTmp, cons);
                }
            }
        }
    }

    private static FixBS[] comp(List<Coset> cosets, GSpace1 sp, SubGroup sg) {
        int k = sp.k();
        int n = cosets.size();
        return IntStream.range(0, n).parallel().mapToObj(i -> {
            Coset fst = cosets.get(i);
            FixBS row = new FixBS(n);
            State1 st = new State1(new FixBS(sp.v()), sg.elems(), new FixBS(sp.diffLength()), new int[sp.diffLength()][0], 0);
            for (int el : fst.elems) {
                st = Objects.requireNonNull(st.acceptElemWithStab(sp, el));
            }
            ex: for (int j = i + 1; j < n; j++) {
                Coset snd = cosets.get(j);
                if (fst.elems.length + snd.elems.length > k || fst.selfDiff.intersects(snd.selfDiff)) {
                    continue;
                }
                State1 nextSt = st;
                for (int el : snd.elems) {
                    nextSt = nextSt.acceptElemWithStab(sp, el);
                    if (nextSt == null) {
                        continue ex;
                    }
                }
                row.set(j);
            }
            return row;
        }).toArray(FixBS[]::new);
    }

    private static List<Coset> cosets(GSpace1 sp, SubGroup sg, int k) {
        List<Coset> result = new ArrayList<>();
        ex: for (int x = 0; x < sp.v(); x++) {
            FixBS coset = new FixBS(sp.v());
            for (int g : sg.arr()) {
                int app = sp.apply(g, x);
                if (app < x) {
                    continue ex;
                }
                coset.set(app);
                if (coset.cardinality() > k) {
                    continue ex;
                }
            }
            State1 st = new State1(new FixBS(sp.v()), sg.elems(), new FixBS(sp.diffLength()), new int[sp.diffLength()][0], 0);
            int[] arr = coset.toArray();
            for (int el : arr) {
                st = st.acceptElemWithStab(sp, el);
                if (st == null) {
                    continue ex;
                }
            }
            result.add(new Coset(arr, st.diffSet()));
        }
        return result;
    }

    private static class GroupIter implements Iterator<List<List<List<Integer>>>> {
        private final String str;
        private int left;
        private int right;
        private GroupIter(int sz) {
            try {
                this.str = Files.readString(Path.of("/home/ihromant/workspace/math-utils/src/test/resources/groups_" + sz + ".txt"));
                recalc();
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
        }

        private void recalc() {
            this.left = str.indexOf('[', right);
            this.right = left < 0 ? -1 : str.indexOf(']', left);
        }

        @Override
        public boolean hasNext() {
            return left >= 0;
        }

        @Override
        public List<List<List<Integer>>> next() {
            String part = str.substring(left, right + 1).replace(" ", "")
                    .replace("\\", "").replace("\n", "");
            List<List<List<Integer>>> cycles = GapInteractor.parseCycles(part);
            recalc();
            return cycles;
        }
    }

    private static void searchShortCliques(GSpace1 space, State1[] stab, FixBS evenDiffs,
                                           State1 fixed,
                                           BiConsumer<State1[], NSState[]> fCons,
                                           Consumer<List<State1>> onIncomplete) {
        int diffLen = space.diffLength();
        FixBS initDiff = fixed == null ? new FixBS(diffLen) : fixed.diffSet().copy();
        FixBS remEven = evenDiffs.diff(initDiff);
        List<State1> curr = new ArrayList<>();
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

    private static void coverEven(GSpace1 space, State1[] stab, int[] evenBits, int[][] cover,
                                  List<State1> curr, FixBS currDiff, FixBS remEven,
                                  BiConsumer<State1[], NSState[]> fCons,
                                  Consumer<List<State1>> onIncomplete) {
        if (remEven.isEmpty()) {
            checkAndEmit(space, curr, currDiff, fCons, onIncomplete);
            State1[] opt = Arrays.stream(stab)
                    .filter(st -> !st.diffSet().intersects(currDiff))
                    .toArray(State1[]::new);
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
            State1 st = stab[idx];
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

    private static void extendOptional(GSpace1 space, State1[] opt, int start,
                                       List<State1> curr, FixBS currDiff,
                                       BiConsumer<State1[], NSState[]> fCons,
                                       Consumer<List<State1>> onIncomplete) {
        for (int i = start; i < opt.length; i++) {
            State1 st = opt[i];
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

    private static void checkAndEmit(GSpace1 space, List<State1> curr, FixBS currDiff,
                                     BiConsumer<State1[], NSState[]> fCons,
                                     Consumer<List<State1>> onIncomplete) {
        int k = space.k();
        int diffLen = space.diffLength();
        int card = currDiff.cardinality();
        if ((diffLen - card) % (k * k - k) != 0) {
            return;
        }
        if (card == diffLen) {
            fCons.accept(curr.toArray(State1[]::new), new NSState[0]);
        } else {
            onIncomplete.accept(List.copyOf(curr));
        }
    }
}
