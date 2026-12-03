package ua.ihromant.mathutils.gemini;

import java.io.*;
import java.util.*;

public class S26316Verifier {
    static final int N = 315;
    static final int[][] MUL = new int[N][N];
    static final int[][] PHI = new int[2][N];

    static final int[][] BASE_BLOCKS = {
            {0, 1, 45, 245, 181, 262},    // stab=2
            {0, 16, 139, 144, 230, 264},  // stab=2
            {0, 7, 82, 252, 204, 243},    // stab=2
            {0, 21, 114, 197, 184, 314},  // stab=2
            {0, 36, 72, 107, 155, 313},   // stab=2
            {0, 17, 120, 239, 299, 286},  // stab=3
            {0, 61, 159, 118, 278, 227},  // stab=3
            {0, 6, 232, 233, 251, 300},   // stab=1
            {0, 8, 26, 79, 246, 305}      // stab=1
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
        String outPath = args.length > 1 ? args[1] : "S(2,6,316).txt";

        int[] lNonZero = new int[4];
        boolean loadedGroup = false, loadedPair = false;

        try (BufferedReader br = new BufferedReader(new InputStreamReader(S26316Verifier.class.getResourceAsStream("/gemini/cands_630.txt")))) {
            String line;
            while ((line = readGapLine(br)) != null) {
                line = line.trim();
                if (line.equals("GROUP 3")) {
                    for (int i = 0; i < N; i++) {
                        String[] parts = readGapLine(br).trim().split("\\s+");
                        for (int j = 0; j < N; j++) MUL[i][j] = Integer.parseInt(parts[j]);
                    }
                    loadedGroup = true;
                } else if (loadedGroup && line.startsWith("PAIR 3_3 ")) {
                    String[] parts = line.split("\\s+");
                    for (int k = 0; k < 4; k++) lNonZero[k] = Integer.parseInt(parts[2 + k]);
                    for (int i = 0; i < N; i++) PHI[0][i] = i;
                    String[] p = readGapLine(br).trim().split("\\s+");
                    for (int i = 0; i < N; i++) PHI[1][i] = Integer.parseInt(p[i]);
                    loadedPair = true;
                    break;
                }
            }
        }
        if (!loadedPair) throw new IllegalStateException("Could not find GROUP 3 / PAIR 3_3 in cands_630.txt");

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

        // 2. Finite orbits under G_tilde (order 630)
        for (int[] b : BASE_BLOCKS) {
            for (int k = 0; k < 2; k++) {
                for (int g = 0; g < N; g++) {
                    int[] img = new int[6];
                    for (int i = 0; i < 6; i++) img[i] = MUL[PHI[k][b[i]]][g] + 1;
                    Arrays.sort(img);
                    uniqueBlocks.putIfAbsent(Arrays.toString(img), img);
                }
            }
        }

        // 3. Verify every pair in {0..315} is covered exactly once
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

        System.out.println("Unique blocks: " + uniqueBlocks.size() + " (expected 3318)");
        System.out.println("Bad pairs:     " + badPairs + " (expected 0)");

        // 4. Write S(2,6,316).txt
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