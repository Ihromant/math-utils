package ua.ihromant.mathutils.gemini;

import java.util.*;

public class PSL2EvenVerify {

    static final int[] IRR_POLYS = {
            0, 0,
            0b111,      // m=2: x^2 + x + 1 (q=4)
            0b1011,     // m=3: x^3 + x + 1 (q=8)
            0b10011,    // m=4: x^4 + x + 1 (q=16)
            0b100101,   // m=5: x^5 + x^2 + 1 (q=32)
            0b1000011,  // m=6: x^6 + x + 1 (q=64)
            0b10000011,
            0b100011011,
            0b1000010001
    };

    public static void main(String[] args) {
        for (int m = 2; m < IRR_POLYS.length; m++) {
            verify(m);
        }
    }

    static void verify(int m) {
        long start = System.currentTimeMillis();
        int q = 1 << m;
        int poly = IRR_POLYS[m];

        // Build GF(2^m) multiplication and inverse tables
        int[][] mul = new int[q][q];
        int[] inv = new int[q];
        for (int a = 0; a < q; a++) {
            for (int b = 0; b < q; b++) {
                int res = 0, x = a, y = b;
                while (y > 0) {
                    if ((y & 1) != 0) res ^= x;
                    x <<= 1;
                    if ((x & q) != 0) x ^= poly;
                    y >>= 1;
                }
                mul[a][b] = res;
            }
        }
        for (int a = 1; a < q; a++) {
            for (int b = 1; b < q; b++) {
                if (mul[a][b] == 1) { inv[a] = b; break; }
            }
        }

        // Coverage map: packed matrix -> count
        int groupOrder = q * (q * q - 1);
        Map<Long, Integer> cov = new HashMap<>(groupOrder * 2);

        // 1. Add all non-identity elements of the q split tori H_x = Stab(inf, x)
        for (int x = 0; x < q; x++) {
            for (int a = 2; a < q; a++) { // a != 0, 1
                int d = inv[a];
                int b = mul[a ^ d][x];
                cov.merge(pack(a, b, 0, d, m), 1, Integer::sum);
            }
        }

        // 2. Add all non-identity elements of the (q+1) Sylow 2-subgroups P_y
        // P_inf: [[1, b], [0, 1]]
        for (int b = 1; b < q; b++) {
            cov.merge(pack(1, b, 0, 1, m), 1, Integer::sum);
        }
        // P_y (y in GF(q)): [[1 + b*y, b*y^2], [b, 1 + b*y]]
        for (int y = 0; y < q; y++) {
            int y2 = mul[y][y];
            for (int b = 1; b < q; b++) {
                int diag = 1 ^ mul[b][y];
                cov.merge(pack(diag, mul[b][y2], b, diag, m), 1, Integer::sum);
            }
        }

        // 3. Add all differences x^{-1} y from the (q-1) base blocks B_lam = T_lam * B_0 * T_lam^{-1}
        for (int lam = 1; lam < q; lam++) {
            int lam2 = mul[lam][lam];
            int invLam2 = inv[lam2];

            // Build B_lam = { [[1, lam^2 * t], [lam^{-2} * t, t^2 + 1]] : t in GF(q) }
            int[][] B = new int[q][4];
            for (int t = 0; t < q; t++) {
                B[t][0] = 1;
                B[t][1] = mul[lam2][t];
                B[t][2] = mul[invLam2][t];
                B[t][3] = mul[t][t] ^ 1;
            }

            for (int i = 0; i < q; i++) {
                int[] u = B[i];
                // u^{-1} = [[d, b], [c, a]] in SL(2, 2^m)
                int ia = u[3], ib = u[1], ic = u[2], id = u[0];
                for (int j = 0; j < q; j++) {
                    if (i == j) continue;
                    int[] v = B[j];
                    int pa = mul[ia][v[0]] ^ mul[ib][v[2]];
                    int pb = mul[ia][v[1]] ^ mul[ib][v[3]];
                    int pc = mul[ic][v[0]] ^ mul[id][v[2]];
                    int pd = mul[ic][v[1]] ^ mul[id][v[3]];
                    cov.merge(pack(pa, pb, pc, pd, m), 1, Integer::sum);
                }
            }
        }

        // 4. Verify exact coverage of SL(2, q) \ {I}
        long idKey = pack(1, 0, 0, 1, m);
        if (cov.containsKey(idKey)) {
            throw new AssertionError("Identity was covered!");
        }
        if (cov.size() != groupOrder - 1) {
            throw new AssertionError("Expected " + (groupOrder - 1) + " elements, got " + cov.size());
        }
        for (Map.Entry<Long, Integer> e : cov.entrySet()) {
            if (e.getValue() != 1) {
                throw new AssertionError("Element covered " + e.getValue() + " times!");
            }
        }

        System.out.printf("q = %2d (S(2, %2d, %5d)): VERIFIED exact partition of all %5d elements of PSL(2,%d)\\{1} in %d ms.%n",
                q, q, q * q * q, groupOrder - 1, q, System.currentTimeMillis() - start);
    }

    static long pack(int a, int b, int c, int d, int m) {
        return ((((((long) a << m) | b) << m) | c) << m) | d;
    }
}
