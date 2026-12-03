package ua.ihromant.mathutils.gemini;

import java.io.*;
import java.util.*;

public class S26351Verifier {
    static final int N = 351;
    static final int[][] MUL = new int[N][N];
    static final int[][] PHI = new int[2][N];

    static final int[][] BASE_BLOCKS = {
            {0, 2, 97, 232, 118, 306},    // stab=2
            {0, 6, 7, 10, 190, 271},      // stab=2
            {0, 1, 33, 57, 217, 244},     // stab=2
            {0, 43, 115, 223, 269, 311},  // stab=6
            {0, 124, 222, 60, 161, 70},   // stab=6
            {0, 88, 123, 56, 343, 234},   // stab=3
            {0, 22, 141, 93, 194, 238},   // stab=3
            {0, 37, 152, 11, 301, 257},   // stab=3
            {0, 36, 285, 95, 292, 299},   // stab=3
            {0, 8, 89, 110, 263, 146},    // stab=3
            {0, 17, 233, 113, 284, 212},  // stab=3
            {0, 13, 76, 105, 174, 281},   // stab=1
            {0, 27, 183, 268, 270, 272}   // stab=1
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
        String outPath = args.length > 1 ? args[1] : "S(2,6,351).txt";

        boolean loadedGroup = false, loadedPair = false;

        try (BufferedReader br = new BufferedReader(new InputStreamReader(S26351Verifier.class.getResourceAsStream("/gemini/cands_702.txt")))) {
            String line;
            while ((line = readGapLine(br)) != null) {
                line = line.trim();
                if (line.equals("GROUP 3")) {
                    for (int i = 0; i < N; i++) {
                        String[] parts = readGapLine(br).trim().split("\\s+");
                        for (int j = 0; j < N; j++) MUL[i][j] = Integer.parseInt(parts[j]);
                    }
                    loadedGroup = true;
                } else if (loadedGroup && line.equals("PAIR 3_1")) {
                    for (int i = 0; i < N; i++) PHI[0][i] = i;
                    String[] p = readGapLine(br).trim().split("\\s+");
                    for (int i = 0; i < N; i++) PHI[1][i] = Integer.parseInt(p[i]);
                    loadedPair = true;
                    break;
                }
            }
        }
        if (!loadedPair) throw new IllegalStateException("Could not find GROUP 3 / PAIR 3_1 in cands_702.txt");

        Map<String, int[]> uniqueBlocks = new LinkedHashMap<>();

        // Expand all 13 base blocks under G_tilde (order 702)
        for (int[] b : BASE_BLOCKS) {
            for (int k = 0; k < 2; k++) {
                for (int g = 0; g < N; g++) {
                    int[] img = new int[6];
                    for (int i = 0; i < 6; i++) img[i] = MUL[PHI[k][b[i]]][g];
                    Arrays.sort(img);
                    uniqueBlocks.putIfAbsent(Arrays.toString(img), img);
                }
            }
        }

        // Verify every pair in {0..350} is covered exactly once
        int[][] pairCnt = new int[N][N];
        for (int[] b : uniqueBlocks.values()) {
            for (int i = 0; i < 6; i++)
                for (int j = i + 1; j < 6; j++)
                    pairCnt[b[i]][b[j]]++;
        }
        int badPairs = 0;
        for (int i = 0; i < N; i++)
            for (int j = i + 1; j < N; j++)
                if (pairCnt[i][j] != 1) badPairs++;

        System.out.println("Unique blocks: " + uniqueBlocks.size() + " (expected 4095)");
        System.out.println("Bad pairs:     " + badPairs + " (expected 0)");

        // Write S(2,6,351).txt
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