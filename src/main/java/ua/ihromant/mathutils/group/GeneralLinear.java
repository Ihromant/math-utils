package ua.ihromant.mathutils.group;

import ua.ihromant.mathutils.GaloisField;
import ua.ihromant.mathutils.util.FixBS;

public class GeneralLinear extends LinearGroup {
    public GeneralLinear(int dim, GaloisField fd) {
        super(dim, fd, det -> det != 0);
    }

    public int mulVec(int elem, int vec) {
        int[] m = mats[elem];
        int res = 0;
        for (int i = dim - 1; i >= 0; i--) {
            int rowOff = i * dim;
            int sum = 0;
            int v = vec;
            for (int j = 0; j < dim; j++) {
                sum = fd.add(sum, fd.mul(m[rowOff + j], v % q));
                v /= q;
            }
            res = res * q + sum;
        }
        return res;
    }

    public int matrix(int elem) {
        return gl[elem];
    }

    @Override
    public String name() {
        return "GL(" + dim + "," + q + ")";
    }

    public FactorGroup pgl() {
        FixBS els = new FixBS(order());
        for (int i = 1; i < q; i++) {
            int[][] mat = new int[dim][dim];
            for (int j = 0; j < dim; j++) {
                mat[j][j] = i;
            }
            els.set(asElem(mat));
        }
        return new FactorGroup(this, els);
    }
}
