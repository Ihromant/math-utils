package ua.ihromant.mathutils.group;

import lombok.Getter;
import lombok.experimental.Accessors;
import ua.ihromant.mathutils.Combinatorics;
import ua.ihromant.mathutils.Rational;
import ua.ihromant.mathutils.vector.LinearSpace;
import ua.ihromant.mathutils.vector.MatrixInverseFiniteField;

import java.util.Arrays;
import java.util.stream.IntStream;

@Getter
@Accessors(fluent = true)
public class GroupMatrixHelper {
    private final int[] sequence;
    private final int n;
    private final int mod;
    private final int p;
    private final int matCount;
    private final int[] mapGl;
    private final int[] gl;

    public GroupMatrixHelper(int... sequence) {
        this.mod = sequence[0];
        this.n = sequence.length;
        this.p = Combinatorics.factorize(mod)[0];
        for (int i = 1; i < n; i++) {
            if (sequence[i] % mod != 0) {
                throw new IllegalArgumentException("Not multipliers");
            }
        }
        this.sequence = sequence;
        this.matCount = Arrays.stream(sequence).map(el -> LinearSpace.pow(el, n)).reduce(1, (a, b) -> a * b);
        this.mapGl = generateMapGl();
        this.gl = IntStream.range(0, matCount).filter(i -> mapGl[i] > 0).toArray();
    }

    private int[][] toMatrix(int a) {
        int[][] result = new int[n][n];
        for (int i = 0; i < n * n; i++) {
            int row = i / n;
            result[row][i % n] = a % sequence[row];
            a = a / sequence[i / n];
        }
        return result;
    }

    public int[] toVec(int a) {
        int[] result = new int[n];
        for (int i = 0; i < n; i++) {
            result[i] = a % sequence[i];
            a = a / sequence[i];
        }
        return result;
    }

    public int fromVec(int[] crd) {
        int result = 0;
        for (int i = crd.length - 1; i >= 0; i--) {
            result = result * sequence[i] + crd[i];
        }
        return result;
    }

    public int mulVec(int a, int vec) {
        int result = 0;
        int weight = 1;
        for (int i = 0; i < n; i++) {
            int seqI = sequence[i];
            int sum = 0;
            int v = vec;
            for (int j = 0; j < n; j++) {
                int seqJ = sequence[j];
                sum += (a % seqI) * (v % seqJ);
                a /= seqI;
                v /= seqJ;
            }
            result += (sum % seqI) * weight;
            weight *= seqI;
        }
        return result;
    }

    private int[] generateMapGl() {
        int[] result = new int[matCount];
        int[] mults = new int[n];
        for (int i = 0; i < n; i++) {
            mults[i] = sequence[i] / p;
        }
        int[] invP = new int[p];
        invP[1] = 1;
        for (int i = 2; i < p; i++) {
            invP[i] = p - (p / i) * invP[p % i] % p;
        }
        int[][] divided = new int[n][n];
        outer: for (int i = 0; i < matCount; i++) {
            int a = i;
            for (int j = 0; j < n; j++) {
                int seqJ = sequence[j];
                int rowMult = mults[j];
                int[] row = divided[j];
                for (int k = 0; k < n; k++) {
                    int entry = a % seqJ;
                    a /= seqJ;
                    int prod = (entry * mults[k]) % seqJ;
                    if (prod % rowMult != 0) {
                        continue outer;
                    }
                    row[k] = prod / rowMult;
                }
            }
            if (isInvertibleModP(divided, n, p, invP)) {
                result[i] = i;
            }
        }
        return result;
    }

    private static boolean isInvertibleModP(int[][] a, int n, int p, int[] invP) {
        for (int i = 0; i < n; i++) {
            int pivot = i;
            while (pivot < n && a[pivot][i] == 0) {
                pivot++;
            }
            if (pivot == n) {
                return false;
            }
            if (pivot != i) {
                int[] tmp = a[i];
                a[i] = a[pivot];
                a[pivot] = tmp;
            }
            int inv = invP[a[i][i]];
            for (int j = i + 1; j < n; j++) {
                int factor = a[j][i];
                if (factor != 0) {
                    int scale = (factor * inv) % p;
                    for (int k = i + 1; k < n; k++) {
                        int val = a[j][k] - scale * a[i][k];
                        a[j][k] = ((val % p) + p) % p;
                    }
                }
            }
        }
        return true;
    }

    private static void swapRows(Rational[][] matrix, int i, int j) {
        Rational[] temp = matrix[i];
        matrix[i] = matrix[j];
        matrix[j] = temp;
    }
}
