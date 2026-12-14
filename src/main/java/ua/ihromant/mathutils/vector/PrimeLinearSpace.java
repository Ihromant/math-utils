package ua.ihromant.mathutils.vector;

import lombok.Getter;
import lombok.experimental.Accessors;
import ua.ihromant.mathutils.util.FixBS;

import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

@Getter
@Accessors(fluent = true)
public class PrimeLinearSpace implements LinearSpace {
    private final int p;
    private final int n;
    private final int[] powList;
    private final int[][] mulTable;
    private final int[][] addTable;

    public PrimeLinearSpace(int p, int n) {
        this.p = p;
        this.n = n;
        this.powList = IntStream.range(0, n + 1).map(i -> LinearSpace.pow(p, i)).toArray();
        if (cardinality() < 10000) {
            this.addTable = new int[cardinality()][cardinality()];
            this.mulTable = new int[p][cardinality()];
            for (int i = 0; i < cardinality(); i++) {
                for (int j = 0; j < cardinality(); j++) {
                    this.addTable[i][j] = addByDef(i, j);
                }
                for (int j = 0; j < p; j++) {
                    this.mulTable[j][i] = mulByDef(j, i);
                }
            }
        } else {
            this.addTable = null;
            this.mulTable = null;
        }
    }

    @Override
    public int cardinality() {
        return powList[n];
    }

    @Override
    public int half() {
        return powList[n / 2];
    }

    @Override
    public int crd(int v, int crd) {
        return (v / powList[crd]) % p;
    }

    public int add(int a, int b) {
        return addTable != null ? addTable[a][b] : addByDef(a, b);
    }

    @Override
    public int add(int... numbers) {
        if (addTable != null) {
            int res = 0;
            for (int num : numbers) {
                res = addTable[res][num];
            }
            return res;
        }
        return addByDef(numbers);
    }

    private int addByDef(int... numbers) {
        int res = 0;
        for (int i = 0; i < n; i++) {
            int sum = 0;
            for (int number : numbers) {
                sum = sum + crd(number, i);
            }
            res = res + powList[i] * (sum % p);
        }
        return res;
    }

    @Override
    public int mul(int a, int x) {
        return mulTable != null ? mulTable[a][x] : mulByDef(a, x);
    }

    private int mulByDef(int a, int x) {
        int res = 0;
        for (int i = 0; i < n; i++) {
            int xc = crd(x, i);
            res = res + powList[i] * ((xc * a) % p);
        }
        return res;
    }

    @Override
    public int scalar(int a, int b) {
        int res = 0;
        for (int i = 0; i < n; i++) {
            int acrd = crd(a, i);
            int bcrd = crd(b, i);
            res = res + (acrd * bcrd);
        }
        return res % p;
    }

    @Override
    public int neg(int a) {
        return mul(p - 1, a);
    }

    @Override
    public FixBS hull(int... arr) {
        FixBS bs = new FixBS(cardinality());
        int cap = powList[arr.length];
        for (int i = 0; i < cap; i++) {
            int sum = 0;
            for (int j = 0; j < arr.length; j++) {
                sum = add(sum, mul(crd(i, j), arr[j]));
            }
            bs.set(sum);
        }
        bs.clear(0);
        return bs;
    }

    public FixBS hull(FixBS fst, FixBS snd) {
        FixBS bs = new FixBS(cardinality());
        for (int a = fst.nextSetBit(0); a >= 0; a = fst.nextSetBit(a + 1)) {
            for (int b = snd.nextSetBit(0); b >= 0; b = snd.nextSetBit(b + 1)) {
                for (int i = 0; i < p; i++) {
                    for (int j = 0; j < p; j++) {
                        bs.set(add(mul(i, a), mul(j, b)));
                    }
                }
            }
        }
        bs.clear(0);
        return bs;
    }

    public FixBS orthogonal(FixBS bs) {
        int a = bs.nextSetBit(0);
        int b = bs.stream().filter(c -> c != a && c != neg(a)).findFirst().orElseThrow();
        FixBS res = new FixBS(cardinality());
        int pow = LinearSpace.pow(p, n);
        for (int i = 1; i < pow; i++) {
            if (scalar(a, i) != 0 || scalar(b, i) != 0) {
                continue;
            }
            res.set(i);
        }
        return res;
    }

    public List<Bijection> bijections() {
        return bijections(n, new BitSet(), new int[n]).distinct().toList();
    }

    private Stream<Bijection> bijections(int needed, BitSet hull, int[] baseMap) {
        return IntStream.range(1, powList[n]).filter(i -> !hull.get(i)).boxed().mapMulti((i, sink) -> {
            int[] nextBaseMap = baseMap.clone();
            nextBaseMap[nextBaseMap.length - needed] = i;
            if (needed == 1) {
                sink.accept(toBijection(nextBaseMap));
                return;
            }
            BitSet nextHull = (BitSet) hull.clone();
            for (int j = hull.nextSetBit(0); j >= 0; j = hull.nextSetBit(j + 1)) {
                for (int c = 1; c < p; c++) {
                    nextHull.set(add(j, mul(c, i)));
                }
            }
            for (int c = 1; c < p; c++) {
                nextHull.set(mul(c, i));
            }
            bijections(needed - 1, nextHull, nextBaseMap).forEach(sink);
        });
    }

    private Bijection toBijection(int[] baseMap) {
        int[] arr = new int[powList[n]];
        for (int i = 0; i < arr.length; i++) {
            int sum = 0;
            for (int j = 0; j < n; j++) {
                sum = add(sum, mul(crd(i, j), baseMap[j]));
            }
            arr[i] = sum;
        }
        return new Bijection(arr);
    }
}
