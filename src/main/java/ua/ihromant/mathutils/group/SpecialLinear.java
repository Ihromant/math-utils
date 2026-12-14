package ua.ihromant.mathutils.group;

import ua.ihromant.mathutils.GaloisField;
import ua.ihromant.mathutils.util.FixBS;

public class SpecialLinear extends LinearGroup {
    public SpecialLinear(int dim, GaloisField fd) {
        super(dim, fd, det -> det == 1);
    }

    @Override
    public String name() {
        return "SL(" + dim + "," + q + ")";
    }

    public FactorGroup psl() {
        FixBS els = new FixBS(order());
        for (int i = 1; i < q; i++) {
            if (dim % fd.mulOrder(i) != 0) {
                continue;
            }
            int[][] mat = new int[dim][dim];
            for (int j = 0; j < dim; j++) {
                mat[j][j] = i;
            }
            els.set(asElem(mat));
        }
        return new FactorGroup(this, els);
    }
}
