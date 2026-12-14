package ua.ihromant.mathutils.group;

import ua.ihromant.mathutils.Combinatorics;
import ua.ihromant.mathutils.IntList;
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

    default int expOrder(int a) {
        int eul = Combinatorics.euler(order());
        int res = a;
        for (int i = 1; i < eul + 1; i++) {
            res = mul(res, a);
            if (res == a) {
                return i;
            }
        }
        return -1;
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

    default int exponent(int base, int power) {
        int result = 1;
        while (power > 0) {
            if (power % 2 == 1) {
                result = mul(result, base);
            }
            base = mul(base, base);
            power = power / 2;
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
        Set<int[]> result = new TreeSet<>(Combinatorics::compareArr);
        for (int conj = 0; conj < order(); conj++) {
            int[] arr = new int[order()];
            int inv = inv(conj);
            for (int el = 0; el < order(); el++) {
                arr[el] = op(op(inv, el), conj);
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
        TreeMap<Integer, FixBS> byOrders = new TreeMap<>();
        for (int i = 0; i < order; i++) {
            int ord = order(i);
            byOrders.computeIfAbsent(ord, _ -> new FixBS(order)).set(i);
        }
        int[][] bOrd = new int[byOrders.lastKey() + 1][0];
        for (Map.Entry<Integer, FixBS> e : byOrders.entrySet()) {
            bOrd[e.getKey()] = e.getValue().toArray();
        }
        List<int[]> result = Collections.synchronizedList(new ArrayList<>());
        int ord = order(gens[0]);
        Arrays.stream(bOrd[ord]).parallel().forEach(v -> {
            PartMap pm = new PartMap(FixBS.of(order, 0), FixBS.of(order, 0), new int[order]);
            for (int i = 1; i < ord; i++) {
                int key = mul(gens[0], i);
                int val = mul(v, i);
                pm.set(key, val);
            }
            findAuth(gens, pm, 1, bOrd, result::add);
        });
        return result;
    }

    default int[] gens() {
        AtomicReference<int[]> ar = new AtomicReference<>();
        ar.set(IntStream.range(0, order()).toArray());
        IntStream.range(1, order()).parallel().forEach(gen -> {
            IntList list = new IntList(order());
            list.add(gen);
            FixBS cycle = cycle(gen);
            if (cycle.nextSetBit(1) < gen) {
                return;
            }
            gens(new int[]{gen}, cycle(gen), ar);
        });
        return ar.get();
    }

    private void findAuth(int[] gens, PartMap currMap, int idx, int[][] byOrders, Consumer<int[]> cons) {
        if (gens.length == idx) {
            cons.accept(currMap.map());
            return;
        }
        int order = order();
        int gen = gens[idx];
        int ord = order(gen);
        int[] queue = new int[order];
        ex: for (int suitVal : byOrders[ord]) {
            if (currMap.vals.get(suitVal)) {
                continue;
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
                for (int i = 0; i <= idx; i++) {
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
            findAuth(gens, nextMap, idx + 1, byOrders, cons);
        }
    }

    private void gens(int[] gens, FixBS currGroup, AtomicReference<int[]> currGens) {
        int ord = order();
        int sz = gens.length;
        if (currGroup.isFull(ord)) {
            currGens.updateAndGet(old -> old.length > sz ? gens : old);
        }
        ex: for (int gen = currGroup.nextClearBit(gens[sz - 1]); gen >= 0 && gen < ord; gen = currGroup.nextClearBit(gen + 1)) {
            int len = currGens.get().length;
            if (sz + 1 >= len) {
                return;
            }
            int[] nextGens = Arrays.copyOf(gens, sz + 1);
            nextGens[sz] = gen;
            FixBS nextGroup = currGroup.copy();
            boolean added;
            do {
                added = false;
                for (int a : nextGroup.toArray()) {
                    for (int b : nextGens) {
                        int ab = op(a, b);
                        if (!currGroup.get(ab) && ab < gen) {
                            continue ex;
                        }
                        if (!nextGroup.get(ab)) {
                            added = true;
                            nextGroup.set(ab);
                        }
                        int ba = op(b, a);
                        if (!currGroup.get(ba) && ba < gen) {
                            continue ex;
                        }
                        if (!nextGroup.get(ba)) {
                            added = true;
                            nextGroup.set(ba);
                        }
                    }
                }
            } while (added);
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
