package ua.ihromant.mathutils.group;

import ua.ihromant.mathutils.Combinatorics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

public class SemiDirectProduct implements Group {
    private final Group h;
    private final CyclicGroup k;
    private final int hOrd;
    private final int kOrd;
    private final int[][] psiPerms;
    private final int elemOrder;

    public SemiDirectProduct(Group h, CyclicGroup k) {
        this.h = h;
        this.k = k;
        this.hOrd = h.order();
        this.kOrd = k.order();
        PermutationGroup gr = new PermutationGroup(h.auth());
        int elem = IntStream.range(1, gr.order()).filter(e -> kOrd == gr.order(e)).findAny()
                .orElseGet(() -> IntStream.range(1, gr.order()).filter(e -> kOrd % gr.order(e) == 0).findAny().orElseThrow());
        this.psiPerms = buildPsiPerms(gr, elem, kOrd);
        this.elemOrder = 0;
    }

    public SemiDirectProduct(Group h, CyclicGroup k, int mul) {
        if (k.order() % mul != 0) {
            throw new IllegalArgumentException();
        }
        this.h = h;
        this.k = k;
        this.hOrd = h.order();
        this.kOrd = k.order();
        PermutationGroup gr = new PermutationGroup(h.auth());
        int elem = IntStream.range(1, gr.order()).filter(e -> kOrd / mul == gr.order(e)).findAny().orElseThrow();
        this.psiPerms = buildPsiPerms(gr, elem, kOrd);
        this.elemOrder = gr.order(elem);
    }

    public SemiDirectProduct(Group h, CyclicGroup k, int idx, boolean fromAuth) {
        this.h = h;
        this.k = k;
        this.hOrd = h.order();
        this.kOrd = k.order();
        PermutationGroup gr = new PermutationGroup(h.auth());
        int elem = fromAuth ? autElem(gr, kOrd, idx) : conjElem(gr, kOrd, idx);
        this.psiPerms = buildPsiPerms(gr, elem, kOrd);
        this.elemOrder = gr.order(elem);
    }

    private static int[][] buildPsiPerms(PermutationGroup gr, int elem, int kOrd) {
        int[][] perms = new int[kOrd][];
        perms[0] = gr.permutation(0);
        if (kOrd > 1) {
            int[] gen = gr.permutation(elem);
            perms[1] = gen;
            for (int i = 2; i < kOrd; i++) {
                perms[i] = PermutationGroup.comb(perms[i - 1], gen);
            }
        }
        return perms;
    }

    private static int autElem(PermutationGroup gr, int elOrder, int idx) {
        TableGroup table = gr.asTable();
        int order = table.order();
        int cnt = 0;
        int[][] auth = table.auth();
        ex: for (int el = 0; el < order; el++) {
            if (table.order(el) != elOrder) {
                continue;
            }
            for (int[] aut : auth) {
                if (aut[el] < el) {
                    continue ex;
                }
            }
            if (cnt++ == idx) {
                return el;
            }
        }
        throw new IllegalArgumentException();
    }

    private static int conjElem(PermutationGroup gr, int elOrder, int idx) {
        TableGroup table = gr.asTable();
        int order = table.order();
        int cnt = 0;
        ex: for (int x = 0; x < order; x++) {
            if (table.order(x) != elOrder) {
                continue;
            }
            for (int g = 0; g < order; g++) {
                int conj = table.op(table.inv(g), table.op(x, g));
                if (conj < x) {
                    continue ex;
                }
            }
            if (cnt++ == idx) {
                return x;
            }
        }
        throw new IllegalArgumentException();
    }

    public int from(int hp, int kp) {
        return hp * kOrd + kp;
    }

    public int[] to(int el) {
        return new int[]{el / kOrd, el % kOrd};
    }

    @Override
    public int op(int a, int b) {
        int h1 = a / kOrd;
        int k1 = a % kOrd;
        int h2 = b / kOrd;
        int k2 = b % kOrd;
        return h.op(h1, psiPerms[k1][h2]) * kOrd + k.op(k1, k2);
    }

    @Override
    public int inv(int a) {
        int ia = h.inv(a / kOrd);
        int ib = k.inv(a % kOrd);
        return psiPerms[ib][ia] * kOrd + ib;
    }

    @Override
    public int order() {
        return hOrd * kOrd;
    }

    @Override
    public String name() {
        return h.name() + "⋊" + k.name() + (elemOrder == 0 ? "" : "ord" + elemOrder);
    }

    @Override
    public String elementName(int a) {
        String alpha = h.elementName(a / kOrd);
        int beta = a % kOrd;
        return "(" + alpha + ", " + beta + ")";
    }

    public int[] permutation() {
        return psiPerms[1];
    }

    @Override
    public int[][] auth() {
        if (Combinatorics.gcd(hOrd, kOrd) != 1) {
            return Group.super.auth();
        }
        List<int[]> result = Collections.synchronizedList(new ArrayList<>());
        int[][] alphas = h.auth();
        int[][] deltas = k.auth();
        IntStream.range(0, hOrd).parallel().forEach(oneMap -> {
            int[] betaH = new int[kOrd];
            int[] invBetaH = new int[kOrd];
            ex: for (int[] delta : deltas) {
                betaH[1] = oneMap;
                for (int i = 2; i < kOrd; i++) {
                    betaH[i] = h.op(betaH[i - 1], psiPerms[delta[i - 1]][oneMap]);
                }
                betaH[0] = h.op(betaH[kOrd - 1], psiPerms[delta[kOrd - 1]][oneMap]);
                if (betaH[0] != 0) {
                    continue;
                }
                for (int k1 = 0; k1 < kOrd; k1++) {
                    int[] perm = psiPerms[delta[k1]];
                    for (int k2 = 0; k2 < kOrd; k2++) {
                        if (betaH[k.op(k1, k2)] != h.op(betaH[k1], perm[betaH[k2]])) {
                            continue ex;
                        }
                    }
                    invBetaH[k1] = h.inv(betaH[k1]);
                }
                ex1: for (int[] alpha : alphas) {
                    for (int k1 = 0; k1 < kOrd; k1++) {
                        int[] permK1 = psiPerms[k1];
                        int[] permDk1 = psiPerms[delta[k1]];
                        int bk = betaH[k1];
                        int invBk = invBetaH[k1];
                        for (int h1 = 0; h1 < hOrd; h1++) {
                            int ahk = alpha[permK1[h1]];
                            int ahbd = h.op(h.op(bk, permDk1[alpha[h1]]), invBk);
                            if (ahk != ahbd) {
                                continue ex1;
                            }
                        }
                    }
                    int[] auth = new int[hOrd * kOrd];
                    for (int h1 = 0; h1 < hOrd; h1++) {
                        int ah = alpha[h1];
                        int row = h1 * kOrd;
                        for (int k1 = 0; k1 < kOrd; k1++) {
                            auth[row + k1] = h.op(ah, betaH[k1]) * kOrd + delta[k1];
                        }
                    }
                    result.add(auth);
                }
            }
        });
        int[][] res = result.toArray(int[][]::new);
        Arrays.parallelSort(res, Combinatorics::compareArr);
        return res;
    }
}
