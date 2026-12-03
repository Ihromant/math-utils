package ua.ihromant.mathutils.gemini;

import java.util.*;

public class S27925Verifier {
    static final int V = 925; // 5 * 5 * 37
    static final int[][] SUB = new int[V][V];
    static final int[] RHO = new int[V];
    static final int[] SIG = new int[V];

    static final int[][] S2_BLOCKS = {
            {0, 1, 5, 205, 760, 287, 879},
            {0, 2, 14, 299, 817, 471, 693}
    };

    static final int[][] S3_BLOCKS = {
            {0, 45, 894, 208, 78, 669, 400},
            {0, 91, 688, 405, 432, 805, 872},
            {0, 85, 702, 397, 316, 496, 520},
            {0, 51, 917, 216, 165, 244, 775},
            {0, 48, 924, 212, 430, 785, 857},
            {0, 87, 685, 375, 413, 800, 859},
            {0, 311, 483, 538, 601, 830, 641},
            {0, 53, 900, 194, 121, 470, 556}
    };

    static int encode(int x1, int x2, int y) {
        return (x1 * 5 + x2) * 37 + y;
    }

    static void initGroup() {
        for (int a = 0; a < V; a++) {
            int ay = a % 37, a2 = (a / 37) % 5, a1 = a / 185;
            RHO[a] = encode((4 * a2) % 5, (a1 + 4 * a2) % 5, (10 * ay) % 37);
            SIG[a] = encode((5 - a1) % 5, (5 - a2) % 5, ay); // inv25
            for (int b = 0; b < V; b++) {
                int by = b % 37, b2 = (b / 37) % 5, b1 = b / 185;
                SUB[a][b] = encode((a1 - b1 + 5) % 5, (a2 - b2 + 5) % 5, (ay - by + 37) % 37);
            }
        }
    }

    public static void main(String[] args) {
        initGroup();
        List<int[]> baseBlocks = new ArrayList<>();

        // Expand S2 blocks under {1, rho, rho^2}
        for (int[] b0 : S2_BLOCKS) {
            int[] cur = b0.clone();
            for (int k = 0; k < 3; k++) {
                int[] nb = cur.clone();
                Arrays.sort(nb);
                baseBlocks.add(nb);
                for (int i = 0; i < 7; i++) cur[i] = RHO[cur[i]];
            }
        }

        // Expand S3 blocks under {1, sigma}
        for (int[] b0 : S3_BLOCKS) {
            int[] nb1 = b0.clone();
            Arrays.sort(nb1);
            baseBlocks.add(nb1);

            int[] nb2 = new int[7];
            for (int i = 0; i < 7; i++) nb2[i] = SIG[b0[i]];
            Arrays.sort(nb2);
            baseBlocks.add(nb2);
        }

        int[] diffCnt = new int[V];
        for (int[] b : baseBlocks) {
            for (int i = 0; i < 7; i++) {
                for (int j = 0; j < 7; j++) {
                    if (i != j) diffCnt[SUB[b[i]][b[j]]]++;
                }
            }
        }

        int bad = 0;
        for (int d = 1; d < V; d++) if (diffCnt[d] != 1) bad++;
        System.out.println("Base blocks:     " + baseBlocks.size() + " (expected 22)");
        System.out.println("Bad differences: " + bad + " (expected 0)\n");

        StringBuilder sb = new StringBuilder("{");
        for (int idx = 0; idx < baseBlocks.size(); idx++) {
            int[] nb = baseBlocks.get(idx);
            sb.append("{");
            for (int i = 0; i < 7; i++) {
                if (i > 0) sb.append(", ");
                sb.append(nb[i]);
            }
            sb.append("}");
            if (idx < baseBlocks.size() - 1) sb.append(", ");
            if ((idx + 1) % 3 == 0 && idx < baseBlocks.size() - 1) sb.append("\n ");
        }
        sb.append("}");
        System.out.println(sb);
    }
}