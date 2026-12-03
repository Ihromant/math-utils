package ua.ihromant.mathutils.gemini;

import java.util.*;

public class S271387Verifier {
    static final int V = 1387;
    static final int[][] S3_BLOCKS = {
            {0, 55, 746, 586, 367, 1296, 1111},
            {0, 18, 1152, 217, 25, 213, 1149},
            {0, 29, 469, 889, 194, 1320, 1260},
            {0, 41, 1237, 109, 815, 841, 1118},
            {0, 118, 617, 652, 494, 1102, 1178},
            {0, 95, 532, 760, 537, 1080, 1157},
            {0, 2, 128, 1257, 179, 360, 848},
            {0, 14, 896, 477, 182, 552, 653},
            {0, 23, 85, 1279, 603, 1143, 1028},
            {0, 102, 980, 305, 838, 926, 1010},
            {0, 37, 981, 369, 161, 595, 631}
    };

    public static void main(String[] args) {
        int[] diffCnt = new int[V];
        int[] mults = {1, 4, 16};
        List<int[]> cyclicBase = new ArrayList<>();

        for (int[] b : S3_BLOCKS) {
            for (int m : mults) {
                int[] nb = new int[7];
                for (int i = 0; i < 7; i++) nb[i] = (b[i] * m) % V;
                Arrays.sort(nb);
                cyclicBase.add(nb);
                for (int i = 0; i < 7; i++) {
                    for (int j = 0; j < 7; j++) {
                        if (i == j) continue;
                        diffCnt[(nb[i] - nb[j] + V) % V]++;
                    }
                }
            }
        }

        int bad = 0;
        for (int d = 1; d < V; d++) if (diffCnt[d] != 1) bad++;
        System.out.println("Cyclic base blocks: " + cyclicBase.size() + " (expected 33)");
        System.out.println("Bad differences:    " + bad + " (expected 0)\n");

        StringBuilder sb = new StringBuilder("{");
        for (int idx = 0; idx < cyclicBase.size(); idx++) {
            int[] nb = cyclicBase.get(idx);
            sb.append("{");
            for (int i = 0; i < 7; i++) {
                if (i > 0) sb.append(", ");
                sb.append(nb[i]);
            }
            sb.append("}");
            if (idx < cyclicBase.size() - 1) sb.append(", ");
            if ((idx + 1) % 3 == 0 && idx < cyclicBase.size() - 1) sb.append("\n ");
        }
        sb.append("}");
        System.out.println(sb);
    }
}