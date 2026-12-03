package ua.ihromant.mathutils.gemini;

import java.io.*;
import java.util.*;

public class S26676Verifier {
    static final int N = 675;
    static final int[][] MUL = new int[N][N];
    static final int[][] PHI = new int[4][N];

    static final int[][] BASE_BLOCKS = {
            {1, 6, 54, 63, 175, 565},      // stab=4
            {0, 3, 41, 365, 92, 368},      // stab=4
            {2, 11, 66, 187, 276, 482},    // stab=4
            {4, 103, 241, 457, 292, 629},  // stab=2
            {27, 498, 201, 327, 339, 657}, // stab=2
            {0, 181, 164, 614, 348, 637},  // stab=2
            {0, 100, 62, 355, 330, 586},   // stab=2
            {0, 23, 246, 144, 566, 423},   // stab=6
            {27, 499, 299, 435, 329, 510}, // stab=2
            {0, 180, 87, 551, 331, 625},   // stab=2
            {0, 113, 666, 280, 579, 523},  // stab=3
            {0, 109, 447, 456, 554, 504},  // stab=3
            {0, 13, 134, 312, 323, 596}    // stab=1
    };

    static String readGapLine(BufferedReader br) throws IOException {
        String line = br.readLine();
        if (line == null) return null;
        if (!line.endsWith("\\")) return line;
        StringBuilder sb = new StringBuilder(line.substring(0, line.length() - 1));
        while ((line = br.readLine()) != null) {
            if (line.endsWith("\\")) {
                sb.append(line, 0, line.length() - 1);
            } else {
                sb.append(line);
                break;
            }
        }
        return sb.toString();
    }

    public static void main(String[] args) throws Exception {
        String outPath = args.length > 1 ? args[1] : "S(2,6,676).txt";

        int[] lNonZero = new int[4];
        boolean loadedGroup = false, loadedPair = false;

        try (BufferedReader br = new BufferedReader(new InputStreamReader(S26676Verifier.class.getResourceAsStream("/gemini/cands_2700.txt")))) {
            String line;
            while ((line = readGapLine(br)) != null) {
                line = line.trim();
                if (line.equals("GROUP 12")) {
                    for (int i = 0; i < N; i++) {
                        String[] parts = readGapLine(br).trim().split("\\s+");
                        for (int j = 0; j < N; j++) MUL[i][j] = Integer.parseInt(parts[j]);
                    }
                    loadedGroup = true;
                } else if (loadedGroup && line.startsWith("PAIR 12_1 ")) {
                    String[] parts = line.split("\\s+");
                    for (int k = 0; k < 4; k++) lNonZero[k] = Integer.parseInt(parts[3 + k]);
                    for (int i = 0; i < N; i++) PHI[0][i] = i;
                    for (int k = 1; k <= 3; k++) {
                        String[] p = readGapLine(br).trim().split("\\s+");
                        for (int i = 0; i < N; i++) PHI[k][i] = Integer.parseInt(p[i]);
                    }
                    loadedPair = true;
                    break;
                }
            }
        }
        if (!loadedPair) throw new IllegalStateException("Could not find GROUP 12 / PAIR 12_1 in cands_2700.txt");

        // Expand all blocks (shift finite points by +1 so 0 = infinity, 1..675 = G)
        Map<String, int[]> uniqueBlocks = new LinkedHashMap<>();

        // 1. Infinity orbit: B_inf = {0, lNonZero[0..3]} U {inf}
        int[] bInf = {0, lNonZero[0], lNonZero[1], lNonZero[2], lNonZero[3]};
        for (int g = 0; g < N; g++) {
            int[] img = new int[6];
            img[0] = 0; // infinity
            for (int i = 0; i < 5; i++) img[i + 1] = MUL[bInf[i]][g] + 1;
            Arrays.sort(img);
            uniqueBlocks.putIfAbsent(Arrays.toString(img), img);
        }

        // 2. Finite orbits under G_tilde (order 2700)
        for (int[] b : BASE_BLOCKS) {
            for (int k = 0; k < 4; k++) {
                for (int g = 0; g < N; g++) {
                    int[] img = new int[6];
                    for (int i = 0; i < 6; i++) img[i] = MUL[PHI[k][b[i]]][g] + 1;
                    Arrays.sort(img);
                    uniqueBlocks.putIfAbsent(Arrays.toString(img), img);
                }
            }
        }

        // 3. Verify every pair in {0..675} is covered exactly once
        int[][] pairCnt = new int[N + 1][N + 1];
        for (int[] b : uniqueBlocks.values()) {
            for (int i = 0; i < 6; i++)
                for (int j = i + 1; j < 6; j++)
                    pairCnt[b[i]][b[j]]++;
        }
        int badPairs = 0;
        for (int i = 0; i <= N; i++)
            for (int j = i + 1; j <= N; j++)
                if (pairCnt[i][j] != 1) badPairs++;

        System.out.println("Unique blocks: " + uniqueBlocks.size() + " (expected 15210)");
        System.out.println("Bad pairs:     " + badPairs + " (expected 0)");

        // 4. Write S(2,6,676).txt
        try (PrintWriter pw = new PrintWriter(new BufferedWriter(new FileWriter(outPath)))) {
            pw.print("[");
            boolean first = true;
            for (int[] b : uniqueBlocks.values()) {
                if (!first) pw.print(", ");
                pw.print(Arrays.toString(b));
                first = false;
            }
            pw.println("]");
        }
        System.out.println("Saved to " + outPath);
    }
}