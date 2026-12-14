package ua.ihromant.mathutils.group;

import ua.ihromant.mathutils.Combinatorics;
import ua.ihromant.mathutils.util.FixBS;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.stream.IntStream;

public interface Loop {
    int op(int a, int b);

    int inv(int a);

    int order();

    default int order(int a) {
        int pow = 0;
        int counter = 0;
        do {
            counter++;
            pow = op(a, pow);
        } while (pow != 0);
        return counter;
    }

    String name();

    String elementName(int a);

    default int mul(int a, int cff) {
        int result = 0;
        for (int i = 0; i < cff; i++) {
            result = op(a, result);
        }
        return result;
    }

    default int[] squareRoots(int from) {
        return IntStream.range(0, order()).filter(i -> op(i, i) == from).toArray();
    }

    default IntStream elements() {
        return IntStream.range(0, order());
    }

    default TableGroup asTable() {
        int order = order();
        int[][] table = new int[order][order];
        if (order > 1000) {
            IntStream.range(0, order).parallel().forEach(i -> {
                for (int j = 0; j < order; j++) {
                    table[i][j] = op(i, j);
                }
            });
        } else {
            for (int i = 0; i < order; i++) {
                for (int j = 0; j < order; j++) {
                    table[i][j] = op(i, j);
                }
            }
        }
        return new TableGroup(name(), table);
    }

    default int conjugate(int el, int by) {
        return op(op(by, el), inv(by));
    }

    default List<FixBS> conjugationClasses() {
        int order = order();
        FixBS visited = new FixBS(order);
        List<FixBS> result = new ArrayList<>();
        for (int x = 0; x < order; x++) {
            if (visited.get(x)) {
                continue;
            }
            FixBS cls = new FixBS(order);
            for (int g = 0; g < order; g++) {
                int conj = conjugate(x, g);
                cls.set(conj);
                visited.set(conj);
            }
            result.add(cls);
        }
        return result;
    }

    default boolean isCommutative() {
        int ord = order();
        for (int i = 1; i < ord; i++) {
            for (int j = i + 1; j < ord; j++) {
                if (op(i, j) != op(j, i)) {
                    return false;
                }
            }
        }
        return true;
    }

    default FixBS cycle(int from) {
        FixBS result = new FixBS(order());
        int el = from;
        do {
            el = op(el, from);
            result.set(el);
        } while (el != from);
        return result;
    }

    default int[][] innerAuth() {
        int order = order();
        Set<int[]> result = new TreeSet<>(Combinatorics::compareArr);
        for (int conj = 0; conj < order; conj++) {
            int[] arr = new int[order];
            int inv = inv(conj);
            for (int el = 0; el < order; el++) {
                arr[el] = op(op(conj, el), inv);
            }
            result.add(arr);
        }
        return result.toArray(int[][]::new);
    }

    default int[][] auth() {
        int[] gens = gens();
        List<int[]> result = findAuth(gens);
        int[][] res = result.toArray(int[][]::new);
        Arrays.parallelSort(res, Combinatorics::compareArr);
        return res;
    }

    private List<int[]> findAuth(int[] gens) {
        int order = order();
        int[] orders = new int[order];
        TreeMap<Integer, FixBS> byOrders = new TreeMap<>();
        for (int i = 0; i < order; i++) {
            int ord = order(i);
            orders[i] = ord;
            byOrders.computeIfAbsent(ord, _ -> new FixBS(order)).set(i);
        }
        int[][] bOrd = new int[byOrders.lastKey() + 1][0];
        for (Map.Entry<Integer, FixBS> e : byOrders.entrySet()) {
            bOrd[e.getKey()] = e.getValue().toArray();
        }
        List<int[]> result = Collections.synchronizedList(new ArrayList<>());
        int ord = orders[gens[0]];
        Arrays.stream(bOrd[ord]).parallel().forEach(v -> {
            PartMap pm = new PartMap(FixBS.of(order, 0), FixBS.of(order, 0), new int[order]);
            for (int i = 1; i < ord; i++) {
                int key = mul(gens[0], i);
                int val = mul(v, i);
                pm.set(key, val);
            }
            findAuth(gens, pm, 1, bOrd, orders, result::add);
        });
        return result;
    }

    private void findAuth(int[] gens, PartMap currMap, int idx, int[][] byOrders, int[] orders, Consumer<int[]> cons) {
        if (gens.length == idx) {
            cons.accept(currMap.map());
            return;
        }
        int order = order();
        int gen = gens[idx];
        int ord = orders[gen];
        int[] queue = new int[order];
        ex: for (int suitVal : byOrders[ord]) {
            if (currMap.vals.get(suitVal)) {
                continue;
            }
            for (int i = 0; i < idx; i++) {
                int g = gens[i];
                int mapG = currMap.map[g];
                int gGen = op(g, gen);
                int mapGGen = op(mapG, suitVal);
                if (orders[gGen] != orders[mapGGen]) {
                    continue ex;
                }
                if (currMap.keys.get(gGen) ? currMap.map[gGen] != mapGGen : currMap.vals.get(mapGGen)) {
                    continue ex;
                }
                int genG = op(gen, g);
                int mapGenG = op(suitVal, mapG);
                if (orders[genG] != orders[mapGenG]) {
                    continue ex;
                }
                if (currMap.keys.get(genG) ? currMap.map[genG] != mapGenG : currMap.vals.get(mapGenG)) {
                    continue ex;
                }
            }
            PartMap nextMap = currMap.copy();
            nextMap.set(gen, suitVal);
            int head = 0;
            int tail = 0;
            for (int k = nextMap.keys.nextSetBit(0); k >= 0; k = nextMap.keys.nextSetBit(k + 1)) {
                queue[tail++] = k;
            }
            while (head < tail) {
                int a = queue[head++];
                int mapA = nextMap.map[a];
                int start = currMap.keys.get(a) ? idx : 0;
                for (int i = start; i <= idx; i++) {
                    int b = gens[i];
                    int mapB = nextMap.map[b];
                    int ab = op(a, b);
                    int res = nextMap.set(ab, op(mapA, mapB));
                    if (res < 0) {
                        continue ex;
                    }
                    if (res > 0) {
                        queue[tail++] = ab;
                    }
                    int ba = op(b, a);
                    res = nextMap.set(ba, op(mapB, mapA));
                    if (res < 0) {
                        continue ex;
                    }
                    if (res > 0) {
                        queue[tail++] = ba;
                    }
                }
            }
            findAuth(gens, nextMap, idx + 1, byOrders, orders, cons);
        }
    }

    default int[] gens() {
        int ord = order();
        AtomicReference<int[]> ar = new AtomicReference<>(IntStream.range(0, ord).toArray());
        IntStream.range(1, ord).parallel().forEach(gen -> {
            FixBS cycle = cycle(gen);
            if (cycle.nextSetBit(1) < gen && !cycle.isFull(ord)) {
                return;
            }
            gens(new int[]{gen}, cycle, ar);
        });
        return ar.get();
    }

    private void gens(int[] gens, FixBS currGroup, AtomicReference<int[]> currGens) {
        int ord = order();
        int sz = gens.length;
        if (currGroup.isFull(ord)) {
            currGens.updateAndGet(old -> old.length > sz ? gens : old);
            return;
        }
        int[] queue = new int[ord];
        ex: for (int gen = currGroup.nextClearBit(gens[sz - 1] + 1); gen >= 0 && gen < ord; gen = currGroup.nextClearBit(gen + 1)) {
            if (sz + 1 >= currGens.get().length) {
                return;
            }
            int[] nextGens = Arrays.copyOf(gens, sz + 1);
            nextGens[sz] = gen;
            FixBS nextGroup = currGroup.copy();
            int head = 0;
            int tail = 0;
            for (int el = currGroup.nextSetBit(0); el >= 0; el = currGroup.nextSetBit(el + 1)) {
                queue[tail++] = el;
            }
            while (head < tail) {
                int a = queue[head++];
                for (int b : nextGens) {
                    int ab = op(a, b);
                    if (!nextGroup.get(ab)) {
                        if (ab < gen) {
                            continue ex;
                        }
                        nextGroup.set(ab);
                        queue[tail++] = ab;
                    }
                    int ba = op(b, a);
                    if (!nextGroup.get(ba)) {
                        if (ba < gen) {
                            continue ex;
                        }
                        nextGroup.set(ba);
                        queue[tail++] = ba;
                    }
                }
            }
            gens(nextGens, nextGroup, currGens);
        }
    }

    record PartMap(FixBS keys, FixBS vals, int[] map) {
        public PartMap copy() {
            return new PartMap(keys.copy(), vals.copy(), map.clone());
        }

        // Returns -1 on conflict, 0 if already mapped consistently, 1 if newly added.
        public int set(int key, int val) {
            if (keys.get(key)) {
                return map[key] == val ? 0 : -1;
            } else {
                if (vals.get(val)) {
                    return -1;
                }
                keys.set(key);
                vals.set(val);
                map[key] = val;
                return 1;
            }
        }
    }
}
