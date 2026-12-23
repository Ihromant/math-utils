package ua.ihromant.mathutils;

import org.junit.jupiter.api.Test;
import ua.ihromant.jnauty.JNauty;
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
import java.util.PriorityQueue;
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
                FixBS notExcluded = evenDiffs.copy();
                int evenCard = evenDiffs.cardinality();
                int sum = 0;
                PriorityQueue<Integer> queue = new PriorityQueue<>();
                for (State1 st : stab) {
                    int intCard = evenDiffs.intersection(st.diffSet()).cardinality();
                    sum = sum + intCard;
                    queue.offer(intCard);
                    notExcluded.andNot(st.diffSet());
                    while (!queue.isEmpty() && sum - queue.peek() >= evenCard) {
                        sum = sum - queue.poll();
                    }
                }
                int[][] idxes = Arrays.stream(config).map(sg -> new int[]{sg.order(), sg.idx()}).toArray(int[][]::new);
                System.out.println(GroupIndex.identify(gg) + " " + v + " " + k + " configs: "
                        + Arrays.deepToString(idxes) + " stab: " + stab.length + " diffs: " + evenCard + " min size: " + queue.size());
                if (!notExcluded.isEmpty()) {
                    System.out.println("Excluded due to not covering");
                    continue;
                }
                BiConsumer<State1[], NSState[]> fCons = (sts, nst) -> {
                    Liner l = new Liner(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                            Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                    System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + Arrays.stream(sts).map(State1::block).toList()
                            + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
                };
                List<List<State1>> init = new ArrayList<>();
                if (evenDiffs.isEmpty() && space.diffLength() % (k * k - k) == 0) {
                    init.add(List.of());
                }
                if (stab.length > 0) {
                    Graph g = Graph.by(stab, (a, b) -> !a.diffSet().intersects(b.diffSet()));
                    JNauty.instance().cliques(g, Math.max(1, queue.size()), v, a -> {
                        FixBS arr = new FixBS(a);
                        List<State1> states = new ArrayList<>();
                        FixBS diffSet = new FixBS(space.diffLength());
                        for (int i = arr.nextSetBit(0); i >= 0; i = arr.nextSetBit(i + 1)) {
                            State1 st = stab[i];
                            states.add(st);
                            diffSet.or(st.diffSet());
                        }
                        int card = diffSet.cardinality();
                        if ((space.diffLength() - card) % (k * k - k) != 0 || !evenDiffs.diff(diffSet).isEmpty()) {
                            return;
                        }
                        if (card == space.diffLength()) {
                            fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                            return;
                        }
                        init.add(states);
                    });
                }
                if (init.isEmpty()) {
                    System.out.println("Excluded due to stab empty");
                    continue;
                }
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
                FixBS notExcluded = evenDiffs.copy();
                int evenCard = evenDiffs.cardinality();
                int sum = 0;
                PriorityQueue<Integer> queue = new PriorityQueue<>();
                for (State1 st : stab) {
                    int intCard = evenDiffs.intersection(st.diffSet()).cardinality();
                    sum = sum + intCard;
                    queue.offer(intCard);
                    notExcluded.andNot(st.diffSet());
                    while (!queue.isEmpty() && sum - queue.peek() >= evenCard) {
                        sum = sum - queue.poll();
                    }
                }
                int[][] idxes = Arrays.stream(config).map(sg -> new int[]{sg.order(), sg.idx()}).toArray(int[][]::new);
                System.out.println(GroupIndex.identify(gg) + " " + v + " " + k + " configs: "
                        + Arrays.deepToString(idxes) + " stab: " + stab.length + " diffs: " + evenCard + " min size: " + queue.size());
                if (!notExcluded.isEmpty()) {
                    System.out.println("Excluded due to not covering");
                    continue;
                }
                BiConsumer<State1[], NSState[]> fCons = (sts, nst) -> {
                    Liner l = new Liner(space.v(), Stream.concat(Arrays.stream(sts).flatMap(st -> space.blocks(st.block())),
                            Arrays.stream(nst).flatMap(st -> space.blocks(st.block()))).toArray(int[][]::new));
                    System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + Arrays.stream(sts).map(State1::block).toList()
                            + " " + Arrays.deepToString(Arrays.stream(nst).map(NSState::block).toArray(int[][]::new)));
                };
                List<List<State1>> init = new ArrayList<>();
                if (evenDiffs.isEmpty() && space.diffLength() % (k * k - k) == 0) {
                    init.add(List.of());
                }
                if (stab.length > 0) {
                    Graph g = Graph.by(stab, (a, b) -> !a.diffSet().intersects(b.diffSet()));
                    JNauty.instance().cliques(g, Math.max(1, queue.size()), v, a -> {
                        FixBS arr = new FixBS(a);
                        List<State1> states = new ArrayList<>();
                        FixBS diffSet = new FixBS(space.diffLength());
                        for (int i = arr.nextSetBit(0); i >= 0; i = arr.nextSetBit(i + 1)) {
                            State1 st = stab[i];
                            states.add(st);
                            diffSet.or(st.diffSet());
                        }
                        int card = diffSet.cardinality();
                        if ((space.diffLength() - card) % (k * k - k) != 0 || !evenDiffs.diff(diffSet).isEmpty()) {
                            return;
                        }
                        if (card == space.diffLength()) {
                            fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                            return;
                        }
                        init.add(states);
                    });
                }
                if (init.isEmpty()) {
                    System.out.println("Excluded due to stab empty");
                    continue;
                }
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
        if (evenDiffs.isEmpty() && space.diffLength() % (k * k - k) == 0) {
            init.add(List.of());
        }
        if (stab.length > 0) {
            Graph g = Graph.by(stab, (a, b) -> !a.diffSet().intersects(b.diffSet()));
            JNauty.instance().cliques(g, 1, v, a -> {
                FixBS arr = new FixBS(a);
                List<State1> states = new ArrayList<>();
                FixBS diffSet = new FixBS(space.diffLength());
                for (int i = arr.nextSetBit(0); i >= 0; i = arr.nextSetBit(i + 1)) {
                    State1 st = stab[i];
                    states.add(st);
                    diffSet.or(st.diffSet());
                }
                int card = diffSet.cardinality();
                if ((space.diffLength() - card) % (k * k - k) != 0 || !evenDiffs.diff(diffSet).isEmpty()) {
                    return;
                }
                if (card == space.diffLength()) {
                    fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                    return;
                }
                init.add(states);
            });
        }
        if (init.isEmpty()) {
            System.out.println("Excluded due to stab empty");
            return;
        }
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
            if (evenDiffs.isEmpty() && space.diffLength() % (k * k - k) == 0) {
                init.add(List.of());
            }
            if (stab.length > 0) {
                Graph g = Graph.by(stab, (a, b) -> !a.diffSet().intersects(b.diffSet()));
                JNauty.instance().cliques(g, 1, v, a -> {
                    FixBS arr = new FixBS(a);
                    List<State1> states = new ArrayList<>();
                    FixBS diffSet = new FixBS(space.diffLength());
                    for (int i = arr.nextSetBit(0); i >= 0; i = arr.nextSetBit(i + 1)) {
                        State1 st = stab[i];
                        states.add(st);
                        diffSet.or(st.diffSet());
                    }
                    int card = diffSet.cardinality();
                    if ((space.diffLength() - card) % (k * k - k) != 0 || !evenDiffs.diff(diffSet).isEmpty()) {
                        return;
                    }
                    if (card == space.diffLength()) {
                        fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                        return;
                    }
                    init.add(states);
                });
            }
            if (init.isEmpty()) {
                System.out.println("Excluded due to stab empty");
                continue;
            }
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
                Graph g = Graph.by(stab, (a, b) -> !a.diffSet().intersects(b.diffSet()));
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
                if (stab.length == 0) {
                    continue;
                }
                JNauty.instance().cliques(g, 1, space.v(), a -> {
                    FixBS arr = new FixBS(a);
                    List<State1> states = new ArrayList<>();
                    FixBS diffSet = new FixBS(space.diffLength());
                    OrbitFilter of = space.emptyOf();
                    for (int i = arr.nextSetBit(0); i >= 0; i = arr.nextSetBit(i + 1)) {
                        State1 st = stab[i];
                        states.add(st);
                        diffSet.or(st.diffSet());
                        st.updateFilter(of, space);
                    }
                    int card = diffSet.cardinality();
                    if ((space.diffLength() - card) % (k * k - k) != 0 || !evenDiffs.diff(diffSet).isEmpty()) {
                        return;
                    }
                    int nc = (space.diffLength() - card) / k / (k - 1);
                    if (nc == 0) {
                        fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                        return;
                    }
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
                    List<State1> initList = List.of(fstBlock);
                    if ((space.diffLength() - fstBlock.diffSet().cardinality()) % (k * k - k) == 0 && evenDiffs.diff(fstBlock.diffSet()).isEmpty()) {
                        init.add(initList);
                    }
                    State1[] filteredStab = Arrays.stream(stab, idx, stab.length).filter(st -> !st.diffSet().intersects(fstBlock.diffSet())).toArray(State1[]::new);
                    System.out.println("For block with idx " + idx + " filtered size " + filteredStab.length);
                    Graph g = Graph.by(filteredStab, (a, b) -> !a.diffSet().intersects(b.diffSet()));
                    JNauty.instance().cliques(g, 1, v, a -> {
                        FixBS arr = new FixBS(a);
                        List<State1> states = new ArrayList<>(initList);
                        FixBS diffSet = fstBlock.diffSet().copy();
                        for (int i = arr.nextSetBit(0); i >= 0; i = arr.nextSetBit(i + 1)) {
                            State1 st = filteredStab[i];
                            states.add(st);
                            diffSet.or(st.diffSet());
                        }
                        int card = diffSet.cardinality();
                        if ((space.diffLength() - card) % (k * k - k) != 0 || !evenDiffs.diff(diffSet).isEmpty()) {
                            return;
                        }
                        if (card == space.diffLength()) {
                            fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                            return;
                        }
                        init.add(states);
                    });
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
                    List<State1> initList = List.of(fstBlock);
                    int fstCard = fstBlock.diffSet().cardinality();
                    if ((space.diffLength() - fstCard) % (k * k - k) == 0 && evenDiffs.diff(fstBlock.diffSet()).isEmpty()) {
                        if (fstCard == space.diffLength()) {
                            fCons.accept(new State1[]{fstBlock}, new NSState[0]);
                        } else {
                            int nc = (space.diffLength() - fstCard) / k / (k - 1);
                            OrbitFilter of = space.emptyOf();
                            fstBlock.updateFilter(of, space);
                            int nextOrbit = of.currOrbit(v);
                            int snd = of.filters()[nextOrbit].nextClearBit(0);
                            NSState in = new NSState(new int[]{space.oBeg(nextOrbit)}, fstBlock.diffSet().copy(), of).acceptElem(space, snd);
                            searchDesigns(space, new NSState[]{in}, nst -> {
                                if (nst.length < nc) {
                                    return false;
                                }
                                fCons.accept(new State1[]{fstBlock}, nst);
                                return true;
                            });
                        }
                    }
                    State1[] filteredStab = Arrays.stream(stab, idx, stab.length).filter(st -> !st.diffSet().intersects(fstBlock.diffSet())).toArray(State1[]::new);
                    System.out.println("For block with idx " + idx + " filtered size " + filteredStab.length);
                    Graph g = Graph.by(filteredStab, (a, b) -> !a.diffSet().intersects(b.diffSet()));
                    JNauty.instance().cliques(g, 1, v, a -> {
                        FixBS arr = new FixBS(a);
                        List<State1> states = new ArrayList<>(initList);
                        FixBS diffSet = fstBlock.diffSet().copy();
                        OrbitFilter of = space.emptyOf();
                        fstBlock.updateFilter(of, space);
                        for (int i = arr.nextSetBit(0); i >= 0; i = arr.nextSetBit(i + 1)) {
                            State1 st = filteredStab[i];
                            states.add(st);
                            diffSet.or(st.diffSet());
                            st.updateFilter(of, space);
                        }
                        int card = diffSet.cardinality();
                        if ((space.diffLength() - card) % (k * k - k) != 0 || !evenDiffs.diff(diffSet).isEmpty()) {
                            return;
                        }
                        if (card == space.diffLength()) {
                            fCons.accept(states.toArray(State1[]::new), new NSState[0]);
                            return;
                        }
                        int nc = (space.diffLength() - card) / k / (k - 1);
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
    public void testAlmostTrivial() throws IOException {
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

    private static void subStabilized(GSpace1 sp, SubGroup sg, Consumer<State1> cons) {
        List<int[]> cosets = cosets(sp, sg, sp.k());
        int[] initial = IntStream.range(0, cosets.size()).filter(i -> Arrays.stream(sp.oBeg())
                .anyMatch(ob -> Arrays.binarySearch(cosets.get(i), ob) >= 0)).toArray();
        FixBS[] comp = comp(cosets, sp, sg);
        for (int i : initial) {
            int[] fst = cosets.get(i);
            if (fst.length > sp.k()) {
                continue;
            }
            State1 st = new State1(new FixBS(sp.v()), sg.elems(), new FixBS(sp.diffLength()), new int[sp.diffLength()][0], 0);
            for (int el : fst) {
                st = Objects.requireNonNull(st.acceptElemWithStab(sp, el));
            }
            if (st.size() == sp.k()) {
                cons.accept(State1.fromBlockWithStab(sp, fst, sg.elems()));
                continue;
            }
            findStab(cosets, comp, sp, st, comp[i], cons);
        }
    }

    private static FixBS[] comp(List<int[]> cosets, GSpace1 sp, SubGroup sg) {
        return IntStream.range(0, cosets.size()).parallel().mapToObj(i -> {
            int[] fst = cosets.get(i);
            FixBS row = new FixBS(cosets.size());
            State1 st = new State1(new FixBS(sp.v()), sg.elems(), new FixBS(sp.diffLength()), new int[sp.diffLength()][0], 0);
            for (int el : fst) {
                st = Objects.requireNonNull(st.acceptElemWithStab(sp, el));
            }
            ex: for (int j = i + 1; j < cosets.size(); j++) {
                int[] snd = cosets.get(j);
                if (fst.length + snd.length > sp.k()) {
                    continue;
                }
                State1 nextSt = st;
                for (int el : snd) {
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

    private static void findStab(List<int[]> cosets, FixBS[] comp, GSpace1 sp, State1 state, FixBS curr, Consumer<State1> cons) {
        int k = sp.k();
        if (state.size() == k) {
            cons.accept(state);
            return;
        }
        ex: for (int i = curr.nextSetBit(0); i >= 0; i = curr.nextSetBit(i + 1)) {
            int[] cos = cosets.get(i);
            if (state.size() + cos.length > k) {
                continue;
            }
            State1 nextSt = state;
            for (int el : cos) {
                nextSt = nextSt.acceptElemWithStab(sp, el);
                if (nextSt == null) {
                    continue ex;
                }
            }
            findStab(cosets, comp, sp, nextSt, curr.intersection(comp[i]), cons);
        }
    }

    private static List<int[]> cosets(GSpace1 sp, SubGroup sg, int k) {
        List<int[]> result = new ArrayList<>();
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
            result.add(arr);
        }
        return result;
    }

    @Test
    public void generateByTwo() throws IOException {
        int k = 4;
        int clSize = 0;
        Group group = new SemiDirectProduct(new CyclicGroup(73), new CyclicGroup(3));
        GSpace1 space = new GSpace1(k, group, false, 3);
        FixBS evenDiffs = space.evenDiffs();
        State1[] stab = getStabilized(space);
        Graph g = Graph.by(stab, (a, b) -> !a.diffSet().intersects(b.diffSet()));
        if (stab.length == 0 || clSize == 0) {
            generateTwo(space, List.of(), evenDiffs);
            return;
        }
        JNauty.instance().cliques(g, clSize, clSize, a -> {
            FixBS arr = new FixBS(a);
            List<State1> states = new ArrayList<>();
            for (int i = arr.nextSetBit(0); i >= 0; i = arr.nextSetBit(i + 1)) {
                states.add(stab[i]);
            }
            generateTwo(space, states, evenDiffs);
        });
    }

    private static void generateTwo(GSpace1 space, List<State1> states, FixBS evenDiffs) {
        int k = space.k();
        int v = space.v();
        FixBS diffSet = new FixBS(space.diffLength());
        OrbitFilter of = space.emptyOf();
        for (State1 st : states) {
            diffSet.or(st.diffSet());
            st.updateFilter(of, space);
        }
        int card = diffSet.cardinality();
        if ((space.diffLength() - card) % (k * k - k) != 0 || !evenDiffs.diff(diffSet).isEmpty()) {
            return;
        }
        int nc = (space.diffLength() - card) / k / (k - 1);
        if (nc != 2) {
            throw new IllegalStateException();
        }
        System.out.println("Begin " + states.stream().map(State1::block).toList());
        int oBeg = space.oBeg(of.currOrbit(v));
        NSState in = new NSState(new int[]{oBeg}, diffSet, of);
        FixBS allowed = diffSet.copy();
        allowed.flip(0, space.diffLength());
        FixBS ftr = of.filters()[space.orbIdx(oBeg)].copy();
        ftr.flip(0, v);
        ftr.clear(0, oBeg + 1);
        int[] possible = ftr.toArray();
        Map<FixBS, int[]> blocks = new ConcurrentHashMap<>();
        IntStream.of(possible).parallel().forEach(snd -> {
            NSState[] init = new NSState[]{Objects.requireNonNull(in.acceptElem(space, snd))};
            searchDesigns(space, init, nst -> {
                NSState st = nst[0];
                blocks.putIfAbsent(st.diffSet(), st.block());
                FixBS candidate = allowed.diff(st.diffSet());
                int[] existing = blocks.get(candidate);
                if (existing != null) {
                    Liner l = new Liner(space.v(), Stream.concat(states.stream().flatMap(s -> space.blocks(s.block())),
                            Stream.of(st, new NSState(existing, null, null)).flatMap(s -> space.blocks(s.block()))).toArray(int[][]::new));
                    System.out.println(l.graphData().autCount() + " " + l.hyperbolicFreq() + " " + states.stream().map(State1::block).toList()
                            + " " + Arrays.deepToString(Stream.of(st, new NSState(existing, null, null)).map(NSState::block).toArray(int[][]::new)));
                }
                return true;
            });
        });
        System.out.println("Done");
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
}
