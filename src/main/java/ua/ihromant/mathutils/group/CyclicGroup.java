package ua.ihromant.mathutils.group;

import ua.ihromant.mathutils.Combinatorics;

import java.util.stream.IntStream;

public record CyclicGroup(int order) implements Group {
    @Override
    public int op(int a, int b) {
        int s = a + b;
        return s >= order ? s - order : s;
    }

    @Override
    public int mul(int a, int cff) {
        return Math.floorMod((long) a * cff, order);
    }

    @Override
    public int order(int a) {
        return order / Combinatorics.gcd(a, order);
    }

    @Override
    public boolean isCommutative() {
        return true;
    }

    private int inverse(int a) {
        int t = 0, newT = 1;
        int r = order, newR = a;
        while (newR != 0) {
            int q = r / newR;
            int tmpT = t - q * newT;
            t = newT;
            newT = tmpT;
            int tmpR = r - q * newR;
            r = newR;
            newR = tmpR;
        }
        if (r > 1) {
            throw new ArithmeticException(a + " is not invertible modulo " + order);
        }
        return t < 0 ? t + order : t;
    }

    @Override
    public int inv(int a) {
        return a == 0 ? 0 : order - a;
    }

    @Override
    public String name() {
        return "Z" + order;
    }

    @Override
    public String elementName(int a) {
        return String.valueOf(a);
    }

    @Override
    public int[][] auth() {
        return IntStream.range(1, order).filter(i -> Combinatorics.gcd(i, order) == 1)
                .mapToObj(i -> IntStream.range(0, order).map(j -> mul(i, j)).toArray()).toArray(int[][]::new);
    }

    public int determinant(int[][] matrix) {
        int n = matrix.length;
        int[][] a = new int[n][n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                a[i][j] = Math.floorMod(matrix[i][j], order);
            }
        }
        boolean sign = true;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                while (a[j][i] != 0) {
                    if (a[i][i] != 0) {
                        int q = a[j][i] / a[i][i];
                        if (q != 0) {
                            for (int k = i; k < n; k++) {
                                a[j][k] = Math.floorMod(a[j][k] - (long) q * a[i][k], order);
                            }
                        }
                    }
                    if (a[j][i] != 0) {
                        swapRows(a, i, j);
                        sign = !sign;
                    }
                }
            }
        }
        int det = 1;
        for (int i = 0; i < n; i++) {
            det = mul(det, a[i][i]);
        }
        return sign ? det : inv(det);
    }

    public int[][] inverseMatrix(int[][] matrix) {
        int n = matrix.length;
        int[][] aug = new int[n][2 * n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                aug[i][j] = Math.floorMod(matrix[i][j], order);
            }
            aug[i][n + i] = 1;
        }
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                while (aug[j][i] != 0) {
                    if (aug[i][i] != 0) {
                        int q = aug[j][i] / aug[i][i];
                        if (q != 0) {
                            for (int k = i; k < 2 * n; k++) {
                                aug[j][k] = Math.floorMod(aug[j][k] - (long) q * aug[i][k], order);
                            }
                        }
                    }
                    if (aug[j][i] != 0) {
                        swapRows(aug, i, j);
                    }
                }
            }
            if (!invertible(aug[i][i])) {
                throw new ArithmeticException("Matrix is not invertible modulo " + order);
            }
            int pivotInv = inverse(aug[i][i]);
            for (int k = i; k < 2 * n; k++) {
                aug[i][k] = mul(aug[i][k], pivotInv);
            }
        }
        for (int i = n - 1; i >= 0; i--) {
            for (int j = 0; j < i; j++) {
                int factor = aug[j][i];
                if (factor != 0) {
                    for (int k = i; k < 2 * n; k++) {
                        aug[j][k] = Math.floorMod(aug[j][k] - (long) factor * aug[i][k], order);
                    }
                }
            }
        }
        int[][] res = new int[n][n];
        for (int i = 0; i < n; i++) {
            System.arraycopy(aug[i], n, res[i], 0, n);
        }
        return res;
    }

    private static void swapRows(int[][] matrix, int i, int j) {
        int[] temp = matrix[i];
        matrix[i] = matrix[j];
        matrix[j] = temp;
    }

    private boolean invertible(int a) {
        return Combinatorics.gcd(a, order) == 1;
    }

    public int[][] multiply(int[][] first, int[][] second) {
        int[][] result = new int[first.length][first.length];
        for (int i = 0; i < first.length; i++) {
            for (int j = 0; j < first.length; j++) {
                int sum = 0;
                for (int k = 0; k < first.length; k++) {
                    sum = op(sum, mul(first[i][k], second[k][j]));
                }
                result[i][j] = sum;
            }
        }
        return result;
    }
}
