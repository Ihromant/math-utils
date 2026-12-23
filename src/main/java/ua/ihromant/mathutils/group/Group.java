package ua.ihromant.mathutils.group;

import ua.ihromant.mathutils.Combinatorics;
import ua.ihromant.mathutils.util.FixBS;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;

public interface Group extends Loop {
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

    default int exponent(int base, int power) {
        int result = 1;
        while (power > 0) {
            if ((power & 1) == 1) {
                result = mul(result, base);
            }
            base = mul(base, base);
            power >>>= 1;
        }
        return result;
    }

    @Override
    default int mul(int a, int cff) {
        if (cff < 0) {
            a = inv(a);
            cff = -cff;
        }
        int result = 0;
        int base = a;
        while (cff > 0) {
            if ((cff & 1) == 1) {
                result = op(result, base);
            }
            base = op(base, base);
            cff >>>= 1;
        }
        return result;
    }

    default List<SubGroup> subGroups() {
        List<SubGroup> result = new ArrayList<>();
        int order = order();
        FixBS init = new FixBS(order);
        init.set(0);
        result.add(new SubGroup(this, init));
        find(init, new int[0], result::add);
        return result;
    }

    private void find(FixBS currGroup, int[] gens, Consumer<SubGroup> cons) {
        int order = order();
        int l = gens.length;
        int last = l == 0 ? 1 : gens[l - 1] + 1;
        int[] queue = new int[order];
        ex: for (int gen = currGroup.nextClearBit(last); gen >= 0 && gen < order; gen = currGroup.nextClearBit(gen + 1)) {
            int[] nextGens = Arrays.copyOf(gens, l + 1);
            nextGens[l] = gen;
            FixBS nextGroup = currGroup.copy();
            int head = 0;
            int tail = 0;
            for (int el = currGroup.nextSetBit(0); el >= 0; el = currGroup.nextSetBit(el + 1)) {
                queue[tail++] = el;
            }
            while (head < tail) {
                int a = queue[head++];
                if (currGroup.get(a)) {
                    int ab = op(a, gen);
                    if (!nextGroup.get(ab)) {
                        if (ab < gen) {
                            continue ex;
                        }
                        nextGroup.set(ab);
                        queue[tail++] = ab;
                    }
                } else {
                    for (int b : nextGens) {
                        int ab = op(a, b);
                        if (!nextGroup.get(ab)) {
                            if (ab < gen) {
                                continue ex;
                            }
                            nextGroup.set(ab);
                            queue[tail++] = ab;
                        }
                    }
                }
            }
            cons.accept(new SubGroup(this, nextGroup));
            find(nextGroup, nextGens, cons);
        }
    }

    default Map<Integer, List<SubGroup>> groupedSubGroups() {
        return groupedSubGroups(auth());
    }

    default Map<Integer, List<SubGroup>> subsByConjugation() {
        return groupedSubGroups(innerAuth());
    }

    private Map<Integer, List<SubGroup>> groupedSubGroups(int[][] auths) {
        Map<Integer, List<SubGroup>> result = new ConcurrentHashMap<>();
        int order = order();
        result.put(1, new ArrayList<>(List.of(new SubGroup(this, FixBS.of(order, 0)))));
        IntStream.range(1, order).parallel().forEach(i -> {
            FixBS cycle = cycle(i);
            if (cycle.nextSetBit(1) < i) {
                return;
            }
            if (isCanonical(cycle, auths, order)) {
                result.computeIfAbsent(cycle.cardinality(), _ -> Collections.synchronizedList(new ArrayList<>()))
                        .add(new SubGroup(this, cycle));
            }
            find(cycle, new int[]{i}, sg -> {
                FixBS elems = sg.elems();
                if (isCanonical(elems, auths, order)) {
                    result.computeIfAbsent(elems.cardinality(), _ -> Collections.synchronizedList(new ArrayList<>()))
                            .add(sg);
                }
            });
        });
        result.values().forEach(l -> {
            l.sort(Comparator.comparing(SubGroup::elems));
            for (int i = 0; i < l.size(); i++) {
                l.set(i, new SubGroup(this, l.get(i).elems(), i));
            }
        });
        return result;
    }

    private static boolean isCanonical(FixBS elems, int[][] auths, int order) {
        for (int[] arr : auths) {
            FixBS oElems = new FixBS(order);
            for (int el = elems.nextSetBit(0); el >= 0; el = elems.nextSetBit(el + 1)) {
                oElems.set(arr[el]);
            }
            if (oElems.compareTo(elems) < 0) {
                return false;
            }
        }
        return true;
    }

    default SubGroup closure(FixBS from) {
        int order = order();
        FixBS result = FixBS.of(order, 0);
        int[] gens = from.toArray();
        int[] queue = new int[order];
        int head = 0;
        int tail = 0;
        queue[tail++] = 0;
        while (head < tail) {
            int a = queue[head++];
            for (int b : gens) {
                int ab = op(a, b);
                if (!result.get(ab)) {
                    result.set(ab);
                    queue[tail++] = ab;
                }
            }
        }
        return new SubGroup(this, result);
    }

    // A finite group is simple iff every non-trivial conjugacy class generates the whole group
    // (the closure of a conjugacy class is normal, and any proper non-trivial normal subgroup
    // contains at least one non-trivial conjugacy class).
    default boolean isSimple() {
        int order = order();
        for (FixBS cc : conjugationClasses()) {
            if (cc.get(0)) {
                continue;
            }
            if (closure(cc).order() < order) {
                return false;
            }
        }
        return true;
    }

    default List<SubGroup[]> gSpaceConfigs(int... orbits) {
        int order = order();
        int n = orbits.length;
        int[] sizes = new int[n];
        for (int i = 0; i < n; i++) {
            if (orbits[i] <= 0 || order % orbits[i] != 0) {
                return List.of();
            }
            sizes[i] = order / orbits[i];
        }
        Map<Integer, List<SubGroup>> grouped = subsByConjugation();
        for (int size : sizes) {
            if (!grouped.containsKey(size)) {
                return List.of();
            }
        }
        int[][] auths = auth();
        int[][] inner = innerAuth();
        Map<Integer, int[][]> authOnClass = new HashMap<>();
        for (int size : Arrays.stream(sizes).distinct().toArray()) {
            authOnClass.put(size, buildAuthOnConjClasses(grouped.get(size), auths, inner, order));
        }
        int[] orderIdx = IntStream.range(0, n)
                .boxed()
                .sorted(Comparator.comparingInt(i -> sizes[i]))
                .mapToInt(Integer::intValue)
                .toArray();
        int[] sortedSizes = Arrays.stream(orderIdx).map(i -> sizes[i]).toArray();
        int[] allAuthIdx = IntStream.range(0, auths.length).toArray();
        List<SubGroup[]> result = new ArrayList<>();
        gSpaceConfigs(grouped, authOnClass, sortedSizes, orderIdx, allAuthIdx,
                new int[n], 0, 0, result::add);
        return result;
    }

    private static int[][] buildAuthOnConjClasses(List<SubGroup> classes, int[][] auths, int[][] inner, int order) {
        int m = classes.size();
        int[][] res = new int[auths.length][m];
        if (m == 1) {
            return res;
        }
        Map<FixBS, Integer> conjToClass = new HashMap<>();
        for (int j = 0; j < m; j++) {
            int[] arr = classes.get(j).arr();
            for (int[] inn : inner) {
                FixBS conj = new FixBS(order);
                for (int el : arr) {
                    conj.set(inn[el]);
                }
                conjToClass.put(conj, j);
            }
        }
        for (int a = 0; a < auths.length; a++) {
            int[] aut = auths[a];
            for (int j = 0; j < m; j++) {
                FixBS img = new FixBS(order);
                for (int el : classes.get(j).arr()) {
                    img.set(aut[el]);
                }
                res[a][j] = conjToClass.get(img);
            }
        }
        return res;
    }

    private void gSpaceConfigs(Map<Integer, List<SubGroup>> grouped, Map<Integer, int[][]> authOnClass,
                               int[] sortedSizes, int[] orderIdx, int[] blockAuths,
                               int[] chosen, int idx, int blockStart, Consumer<SubGroup[]> cons) {
        if (idx == chosen.length) {
            SubGroup[] res = new SubGroup[chosen.length];
            for (int k = 0; k < chosen.length; k++) {
                res[orderIdx[k]] = grouped.get(sortedSizes[k]).get(chosen[k]);
            }
            cons.accept(res);
            return;
        }
        int size = sortedSizes[idx];
        int cap = grouped.get(size).size();
        int start = idx > blockStart ? chosen[idx - 1] : 0;
        boolean nextSame = idx + 1 < sortedSizes.length && sortedSizes[idx + 1] == size;
        int[][] permByAuth = authOnClass.get(size);
        ex: for (int c = start; c < cap; c++) {
            chosen[idx] = c;
            if (nextSame) {
                gSpaceConfigs(grouped, authOnClass, sortedSizes, orderIdx, blockAuths,
                        chosen, idx + 1, blockStart, cons);
            } else {
                int blockLen = idx - blockStart + 1;
                int[] nextAuths = new int[blockAuths.length];
                int nextCnt = 0;
                int[] img = new int[blockLen];
                for (int a : blockAuths) {
                    int[] perm = permByAuth[a];
                    for (int k = 0; k < blockLen; k++) {
                        img[k] = perm[chosen[blockStart + k]];
                    }
                    if (blockLen > 1) {
                        Arrays.sort(img);
                    }
                    int comp = 0;
                    for (int k = 0; k < blockLen; k++) {
                        comp = Integer.compare(img[k], chosen[blockStart + k]);
                        if (comp != 0) {
                            break;
                        }
                    }
                    if (comp < 0) {
                        continue ex;
                    }
                    if (comp == 0) {
                        nextAuths[nextCnt++] = a;
                    }
                }
                gSpaceConfigs(grouped, authOnClass, sortedSizes, orderIdx,
                        Arrays.copyOf(nextAuths, nextCnt), chosen, idx + 1, idx + 1, cons);
            }
        }
    }
}
