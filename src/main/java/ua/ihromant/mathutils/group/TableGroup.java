package ua.ihromant.mathutils.group;

import lombok.Setter;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class TableGroup implements Group {
    private final int order;
    private final int[][] operationTable;
    private final int[] inverses;
    private final int[][] squareRoots;
    private final int[] orders;
    private final int[][] powers;
    private final String label;
    @Setter
    private int[][] cachedAuth;
    private Map<Integer, List<SubGroup>> cachedSubGroups;
    private Map<Integer, List<SubGroup>> cachedConjSubGroups;

    public TableGroup(int[][] operationTable) {
        this(null, operationTable);
    }

    public TableGroup(String label, int[][] operationTable) {
        this.order = operationTable.length;
        this.operationTable = operationTable;
        this.inverses = new int[order];
        for (int i = 0; i < order; i++) {
            int[] row = operationTable[i];
            for (int j = 0; j < order; j++) {
                if (row[j] == 0) {
                    inverses[i] = j;
                    break;
                }
            }
        }
        int[] rootCounts = new int[order];
        for (int i = 0; i < order; i++) {
            rootCounts[operationTable[i][i]]++;
        }
        this.squareRoots = new int[order][];
        for (int i = 0; i < order; i++) {
            squareRoots[i] = new int[rootCounts[i]];
        }
        Arrays.fill(rootCounts, 0);
        for (int i = 0; i < order; i++) {
            int sqr = operationTable[i][i];
            squareRoots[sqr][rootCounts[sqr]++] = i;
        }
        this.orders = new int[order];
        this.powers = new int[order][];
        int[] buf = new int[order];
        for (int el = 0; el < order; el++) {
            buf[0] = 0;
            int ord = 1;
            int comb = el;
            while (comb != 0) {
                buf[ord++] = comb;
                comb = operationTable[comb][el];
            }
            orders[el] = ord;
            powers[el] = Arrays.copyOf(buf, ord);
        }
        this.label = label;
    }

    @Override
    public int op(int a, int b) {
        return operationTable[a][b];
    }

    @Override
    public int inv(int a) {
        return inverses[a];
    }

    @Override
    public int order() {
        return order;
    }

    @Override
    public int order(int a) {
        return orders[a];
    }

    @Override
    public int mul(int a, int cff) {
        return powers[a][Math.floorMod(cff, orders[a])];
    }

    @Override
    public String name() {
        return label == null ? "Table" + order() : label;
    }

    @Override
    public String elementName(int a) {
        return String.valueOf(a);
    }

    @Override
    public TableGroup asTable() {
        return this;
    }

    public int[][] table() {
        return operationTable;
    }

    @Override
    public int[] squareRoots(int from) {
        return squareRoots[from];
    }

    @Override
    public int[][] auth() {
        if (cachedAuth == null) {
            cachedAuth = Group.super.auth();
        }
        return cachedAuth;
    }

    @Override
    public Map<Integer, List<SubGroup>> groupedSubGroups() {
        if (cachedSubGroups == null) {
            cachedSubGroups = Group.super.groupedSubGroups();
        }
        return cachedSubGroups;
    }

    @Override
    public Map<Integer, List<SubGroup>> subsByConjugation() {
        if (cachedConjSubGroups == null) {
            cachedConjSubGroups = Group.super.subsByConjugation();
        }
        return cachedConjSubGroups;
    }

    public int[] inverses() {
        return inverses;
    }

    public int[][] squareRoots() {
        return squareRoots;
    }
}
