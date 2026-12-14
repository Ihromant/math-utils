package ua.ihromant.mathutils.group;

import ua.ihromant.mathutils.GaloisField;
import ua.ihromant.mathutils.vector.LinearSpace;
import ua.ihromant.mathutils.vector.MatrixInverseFiniteField;

import java.util.Arrays;
import java.util.function.IntPredicate;

abstract class LinearGroup implements Group {
    protected final int dim;
    protected final GaloisField fd;
    protected final int q;
    protected final int[] mapGl;
    protected final int[] gl;
    protected final int[][] mats;

    protected LinearGroup(int dim, GaloisField fd, IntPredicate detFilter) {
        this.dim = dim;
        this.fd = fd;
        this.q = fd.cardinality();
        int matCount = LinearSpace.pow(q, dim * dim);
        this.mapGl = new int[matCount];
        int count = 0;
        for (int i = 0; i < matCount; i++) {
            int det = fd.determinant(toMatrix(i));
            mapGl[i] = detFilter.test(det) ? count++ : -1;
        }
        int one = unity();
        int idx = mapGl[one];
        int fst = 0;
        while (mapGl[fst] != 0) {
            fst++;
        }
        mapGl[one] = 0;
        mapGl[fst] = idx;
        this.gl = new int[count];
        this.mats = new int[count][dim * dim];
        for (int i = 0; i < matCount; i++) {
            int pos = mapGl[i];
            if (pos >= 0) {
                gl[pos] = i;
                int v = i;
                int[] flat = mats[pos];
                for (int k = 0; k < dim * dim; k++) {
                    flat[k] = v % q;
                    v /= q;
                }
            }
        }
    }

    private int unity() {
        int[][] result = new int[dim][dim];
        for (int i = 0; i < dim; i++) {
            result[i][i] = 1;
        }
        return fromMatrix(result);
    }

    public int[][] asMatrix(int a) {
        return toMatrix(gl[a]);
    }

    public int asElem(int[][] matrix) {
        return mapGl[fromMatrix(matrix)];
    }

    protected int[][] toMatrix(int a) {
        int[][] result = new int[dim][dim];
        for (int i = 0; i < dim * dim; i++) {
            result[i / dim][i % dim] = a % q;
            a /= q;
        }
        return result;
    }

    protected int fromMatrix(int[][] matrix) {
        int result = 0;
        for (int i = dim * dim - 1; i >= 0; i--) {
            result = result * q + matrix[i / dim][i % dim];
        }
        return result;
    }

    @Override
    public int op(int a, int b) {
        int[] ma = mats[a];
        int[] mb = mats[b];
        int code = 0;
        for (int i = dim - 1; i >= 0; i--) {
            int rowOff = i * dim;
            for (int j = dim - 1; j >= 0; j--) {
                int sum = 0;
                for (int k = 0; k < dim; k++) {
                    sum = fd.add(sum, fd.mul(ma[rowOff + k], mb[k * dim + j]));
                }
                code = code * q + sum;
            }
        }
        return mapGl[code];
    }

    @Override
    public int inv(int a) {
        return mapGl[fromMatrix(MatrixInverseFiniteField.inverseMatrix(toMatrix(gl[a]), fd))];
    }

    @Override
    public int order() {
        return gl.length;
    }

    @Override
    public String elementName(int a) {
        return Arrays.deepToString(toMatrix(gl[a]));
    }
}
