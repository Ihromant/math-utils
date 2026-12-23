package ua.ihromant.mathutils.group;

import ua.ihromant.mathutils.util.FixBS;

public class SubGroup implements Group {
    private final Group group;
    private final FixBS elems;
    private final int[] arr;
    private final int[] reverse;
    private final int idx;

    public SubGroup(Group group, FixBS elems) {
        this(group, elems, -1);
    }

    public SubGroup(Group group, FixBS elems, int idx) {
        this.group = group;
        this.elems = elems;
        this.idx = idx;
        this.arr = new int[elems.cardinality()];
        this.reverse = new int[group.order()];
        int cnt = 0;
        for (int i = elems.nextSetBit(0); i >= 0; i = elems.nextSetBit(i + 1)) {
            arr[cnt] = i;
            reverse[i] = cnt++;
        }
    }

    public int idx() {
        return idx;
    }

    public Group group() {
        return group;
    }

    public FixBS elems() {
        return elems;
    }

    public int[] arr() {
        return arr;
    }

    @Override
    public int op(int a, int b) {
        return reverse[group.op(arr[a], arr[b])];
    }

    @Override
    public int inv(int a) {
        return reverse[group.inv(arr[a])];
    }

    @Override
    public int order() {
        return arr.length;
    }

    @Override
    public String name() {
        return "Subgroup of " + group.name() + " elems " + elems;
    }

    @Override
    public String elementName(int a) {
        return group.elementName(arr[a]);
    }

    public boolean isNormal() {
        int ord = group.order();
        for (int g = elems.nextClearBit(0); g < ord; g = elems.nextClearBit(g + 1)) {
            int invG = group.inv(g);
            for (int i = 1; i < arr.length; i++) {
                if (!elems.get(group.op(group.op(g, arr[i]), invG))) {
                    return false;
                }
            }
        }
        return true;
    }

    public SubGroup normalizer() {
        int ord = group.order();
        FixBS nEls = elems.copy();
        ex: for (int g = elems.nextClearBit(0); g < ord; g = elems.nextClearBit(g + 1)) {
            int invG = group.inv(g);
            for (int i = 1; i < arr.length; i++) {
                if (!elems.get(group.op(group.op(g, arr[i]), invG))) {
                    continue ex;
                }
            }
            nEls.set(g);
        }
        return new SubGroup(group, nEls);
    }

    public FixBS[] leftCosets() {
        int ord = group.order();
        FixBS[] result = new FixBS[ord / arr.length];
        FixBS visited = new FixBS(ord);
        int cnt = 0;
        for (int g = 0; g < ord; g = visited.nextClearBit(g + 1)) {
            FixBS cos = new FixBS(ord);
            for (int h : arr) {
                int mul = group.op(g, h);
                cos.set(mul);
                visited.set(mul);
            }
            result[cnt++] = cos;
        }
        return result;
    }

    public FixBS[] rightCosets() {
        int ord = group.order();
        FixBS[] result = new FixBS[ord / arr.length];
        FixBS visited = new FixBS(ord);
        int cnt = 0;
        for (int g = 0; g < ord; g = visited.nextClearBit(g + 1)) {
            FixBS cos = new FixBS(ord);
            for (int h : arr) {
                int mul = group.op(h, g);
                cos.set(mul);
                visited.set(mul);
            }
            result[cnt++] = cos;
        }
        return result;
    }

    @Override
    public String toString() {
        return "SubGroup[" + group.name() + ", " + elems + ']';
    }
}
