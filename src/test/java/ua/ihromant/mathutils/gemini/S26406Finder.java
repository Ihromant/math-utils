package ua.ihromant.mathutils.gemini;

import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public class S26406Finder {
    static final int N = 405;
    static final int THREADS = 24;
    static final long PAIR_TIMEOUT_MS = 30_000L; // 30s per (pair, m) during sweep

    static final int[][] MUL = new int[N][N];
    static final int[] INV = new int[N];
    static final int[][] PHI = new int[4][N];

    static int[] pairOrbit = new int[N];
    static int[] orbitSize;
    static boolean[] isInfOrbit;
    static int numOrbits;

    static int rows;
    static long full0, full1, full2, full3;
    static long mand0, mand1, mand2, mand3;
    static int[] oidToRow;
    static int[] rowRep;
    static int[][] rowCols;
    static int[][] rowColsS3;
    static long[] col0, col1, col2, col3;
    static boolean[] colIs412;
    static List<Block> allBlocks;

    static AtomicBoolean stopPair = new AtomicBoolean(false);
    static AtomicBoolean found = new AtomicBoolean(false);
    static AtomicLong stage1Nodes = new AtomicLong(0);
    static AtomicLong postMandNodes = new AtomicLong(0);
    static AtomicLong stage2Calls = new AtomicLong(0);
    static long pairDeadlineMs;

    static class Block {
        final int[] pts;
        final int stab;
        final long w0, w1, w2, w3;

        Block(int[] pts, int stab, long w0, long w1, long w2, long w3) {
            this.pts = pts;
            this.stab = stab;
            this.w0 = w0; this.w1 = w1; this.w2 = w2; this.w3 = w3;
        }
    }

    static boolean hasBit(long w0, long w1, long w2, long w3, int r) {
        if (r < 64) return (w0 & (1L << r)) != 0;
        if (r < 128) return (w1 & (1L << (r - 64))) != 0;
        if (r < 192) return (w2 & (1L << (r - 128))) != 0;
        return (w3 & (1L << (r - 192))) != 0;
    }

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

    static void initOrbits(int[] lNonZero) {
        Arrays.fill(pairOrbit, -1);
        List<Integer> sizes = new ArrayList<>();
        List<Integer> reps = new ArrayList<>();
        for (int d = 1; d < N; d++) {
            if (pairOrbit[d] != -1) continue;
            int oid = sizes.size();
            int sz = 0;
            reps.add(d);
            int[] cur = {d, INV[d]};
            for (int c : cur) {
                for (int k = 0; k < 4; k++) {
                    int v = PHI[k][c];
                    if (pairOrbit[v] == -1) {
                        pairOrbit[v] = oid;
                        sz++;
                    }
                }
            }
            sizes.add(sz);
        }
        numOrbits = sizes.size();
        orbitSize = sizes.stream().mapToInt(Integer::intValue).toArray();
        isInfOrbit = new boolean[numOrbits];
        for (int x : lNonZero) isInfOrbit[pairOrbit[x]] = true;

        oidToRow = new int[numOrbits];
        Arrays.fill(oidToRow, -1);
        int rIdx = 0;
        for (int oid = 0; oid < numOrbits; oid++) {
            if (isInfOrbit[oid]) continue;
            oidToRow[oid] = rIdx++;
        }
        rows = rIdx;
        if (rows > 256) throw new IllegalStateException("Too many rows for 4 longs: " + rows);

        full0 = (rows >= 64) ? -1L : ((1L << rows) - 1L);
        full1 = (rows >= 128) ? -1L : (rows > 64 ? ((1L << (rows - 64)) - 1L) : 0L);
        full2 = (rows >= 192) ? -1L : (rows > 128 ? ((1L << (rows - 128)) - 1L) : 0L);
        full3 = (rows > 192) ? ((1L << (rows - 192)) - 1L) : 0L;

        rowRep = new int[rows];
        mand0 = mand1 = mand2 = mand3 = 0;
        for (int oid = 0; oid < numOrbits; oid++) {
            int r = oidToRow[oid];
            if (r < 0) continue;
            rowRep[r] = reps.get(oid);
            if (orbitSize[oid] < 8) {
                if (r < 64) mand0 |= (1L << r);
                else if (r < 128) mand1 |= (1L << (r - 64));
                else if (r < 192) mand2 |= (1L << (r - 128));
                else mand3 |= (1L << (r - 192));
            }
        }
    }

    static int stabilizerSize(int[] b) {
        boolean[] inB = new boolean[N];
        for (int x : b) inB[x] = true;
        int stab = 0;
        for (int k = 0; k < 4; k++) {
            int invP0 = INV[PHI[k][b[0]]];
            for (int j = 0; j < 6; j++) {
                int g = MUL[invP0][b[j]];
                boolean ok = true;
                for (int i = 1; i < 6; i++) {
                    if (!inB[MUL[PHI[k][b[i]]][g]]) {
                        ok = false;
                        break;
                    }
                }
                if (ok) stab++;
            }
        }
        return stab;
    }

    static void tryAddBlock(int[] b, Map<String, Block> uniqueCols) {
        int[] counts = new int[numOrbits];
        for (int i = 0; i < 6; i++) {
            for (int j = i + 1; j < 6; j++) {
                int d = MUL[b[j]][INV[b[i]]];
                if (d == 0) return;
                int oid = pairOrbit[d];
                if (isInfOrbit[oid]) return;
                counts[oid]++;
            }
        }
        int stab = stabilizerSize(b);
        if (stab == 1) return;

        long w0 = 0, w1 = 0, w2 = 0, w3 = 0;
        for (int oid = 0; oid < numOrbits; oid++) {
            if (counts[oid] == 0) continue;
            if (8 * counts[oid] != stab * orbitSize[oid]) return;
            int r = oidToRow[oid];
            if (r < 64) w0 |= (1L << r);
            else if (r < 128) w1 |= (1L << (r - 64));
            else if (r < 192) w2 |= (1L << (r - 128));
            else w3 |= (1L << (r - 192));
        }
        uniqueCols.putIfAbsent(w0 + ":" + w1 + ":" + w2 + ":" + w3, new Block(b.clone(), stab, w0, w1, w2, w3));
    }

    static List<Block> generateBlocks(boolean isCyclic) {
        Map<String, Block> uniqueCols = new HashMap<>();

        // 1. All blocks with 3 | |S|: conjugate to H U zH for every order-3 subgroup H <= G
        boolean[] seen = new boolean[N];
        for (int g = 1; g < N; g++) {
            if (seen[g]) continue;
            int g2 = MUL[g][g];
            if (MUL[g2][g] != 0) continue;
            seen[g] = seen[g2] = true;
            for (int z = 1; z < N; z++) {
                if (z == g || z == g2) continue;
                tryAddBlock(new int[]{0, g, g2, z, MUL[z][g], MUL[z][g2]}, uniqueCols);
            }
        }

        // 2. All blocks with 2 | |S|: invariant under involutions in H4
        int[] invIndices = isCyclic ? new int[]{2} : new int[]{1, 2, 3};
        for (int invIdx : invIndices) {
            List<Integer> fixed = new ArrayList<>();
            List<int[]> pairs = new ArrayList<>();
            boolean[] used = new boolean[N];
            for (int i = 0; i < N; i++) {
                if (PHI[invIdx][i] == i) {
                    fixed.add(i);
                } else if (!used[i]) {
                    int j = PHI[invIdx][i];
                    used[i] = used[j] = true;
                    pairs.add(new int[]{i, j});
                }
            }
            int F = fixed.size(), P = pairs.size();
            if (F > 45) {
                System.out.println("    [note] skipping involution " + invIdx + " with large F=" + F);
                continue;
            }

            // 2a. 6 fixed points (first = 0)
            for (int i1 = 1; i1 < F; i1++)
                for (int i2 = i1 + 1; i2 < F; i2++)
                    for (int i3 = i2 + 1; i3 < F; i3++)
                        for (int i4 = i3 + 1; i4 < F; i4++)
                            for (int i5 = i4 + 1; i5 < F; i5++)
                                tryAddBlock(new int[]{0, fixed.get(i1), fixed.get(i2), fixed.get(i3), fixed.get(i4), fixed.get(i5)}, uniqueCols);

            // 2b. 4 fixed points (first = 0) + 1 pair
            for (int i1 = 1; i1 < F; i1++)
                for (int i2 = i1 + 1; i2 < F; i2++)
                    for (int i3 = i2 + 1; i3 < F; i3++)
                        for (int p = 0; p < P; p++)
                            tryAddBlock(new int[]{0, fixed.get(i1), fixed.get(i2), fixed.get(i3), pairs.get(p)[0], pairs.get(p)[1]}, uniqueCols);

            // 2c. 2 fixed points (first = 0) + 2 pairs
            for (int i1 = 1; i1 < F; i1++) {
                int f1 = fixed.get(i1);
                for (int p1 = 0; p1 < P; p1++) {
                    int u1 = pairs.get(p1)[0], v1 = pairs.get(p1)[1];
                    if (isInfOrbit[pairOrbit[MUL[v1][INV[u1]]]]) continue;
                    for (int p2 = p1 + 1; p2 < P; p2++)
                        tryAddBlock(new int[]{0, f1, u1, v1, pairs.get(p2)[0], pairs.get(p2)[1]}, uniqueCols);
                }
            }

            // 2d. 0 fixed points + 3 pairs (p1 minimal under right-multiplication by fixed)
            for (int p1 = 0; p1 < P; p1++) {
                int u1 = pairs.get(p1)[0], v1 = pairs.get(p1)[1];
                if (isInfOrbit[pairOrbit[MUL[v1][INV[u1]]]]) continue;
                boolean isMin = true;
                for (int f : fixed) {
                    if (MUL[u1][f] < u1 || MUL[v1][f] < u1) {
                        isMin = false;
                        break;
                    }
                }
                if (!isMin) continue;
                for (int p2 = 0; p2 < P; p2++) {
                    if (p2 == p1) continue;
                    int u2 = pairs.get(p2)[0], v2 = pairs.get(p2)[1];
                    if (isInfOrbit[pairOrbit[MUL[v2][INV[u2]]]]) continue;
                    for (int p3 = p2 + 1; p3 < P; p3++) {
                        if (p3 == p1) continue;
                        tryAddBlock(new int[]{u1, v1, u2, v2, pairs.get(p3)[0], pairs.get(p3)[1]}, uniqueCols);
                    }
                }
            }
        }
        return new ArrayList<>(uniqueCols.values());
    }

    static boolean stage2(long r0, long r1, long r2, long r3, int mLeft, List<int[]> s2Blocks) {
        if (mLeft == 0) return r0 == 0 && r1 == 0 && r2 == 0 && r3 == 0;
        if (stopPair.get()) return false;

        int row = (r0 != 0) ? Long.numberOfTrailingZeros(r0)
                : (r1 != 0) ? 64 + Long.numberOfTrailingZeros(r1)
                : (r2 != 0) ? 128 + Long.numberOfTrailingZeros(r2)
                : 192 + Long.numberOfTrailingZeros(r3);
        long n0 = (row < 64) ? (r0 & ~(1L << row)) : r0;
        long n1 = (row >= 64 && row < 128) ? (r1 & ~(1L << (row - 64))) : r1;
        long n2 = (row >= 128 && row < 192) ? (r2 & ~(1L << (row - 128))) : r2;
        long n3 = (row >= 192) ? (r3 & ~(1L << (row - 192))) : r3;
        int b1 = rowRep[row];

        int[] cand = new int[15 * mLeft * 8];
        int cLen = 0;
        for (int x = 1; x < N; x++) {
            if (x == b1) continue;
            int r = oidToRow[pairOrbit[x]];
            if (r >= 0 && hasBit(n0, n1, n2, n3, r)) cand[cLen++] = x;
        }

        int[] b = new int[6];
        b[0] = 0; b[1] = b1;
        return buildS2Block(2, 0, cand, cLen, b, n0, n1, n2, n3, mLeft, s2Blocks);
    }

    static boolean buildS2Block(int pos, int startIdx, int[] cand, int cLen, int[] b,
                                long r0, long r1, long r2, long r3, int mLeft, List<int[]> s2Blocks) {
        if (pos == 6) {
            s2Blocks.add(b.clone());
            if (stage2(r0, r1, r2, r3, mLeft - 1, s2Blocks)) return true;
            s2Blocks.remove(s2Blocks.size() - 1);
            return false;
        }
        for (int idx = startIdx; idx <= cLen - (6 - pos); idx++) {
            int x = cand[idx];
            long t0 = r0, t1 = r1, t2 = r2, t3 = r3;
            boolean ok = true;
            for (int i = 0; i < pos; i++) {
                int r = oidToRow[pairOrbit[MUL[x][INV[b[i]]]]];
                if (r < 0) { ok = false; break; }
                if (r < 64) {
                    long bit = 1L << r;
                    if ((t0 & bit) == 0) { ok = false; break; }
                    t0 &= ~bit;
                } else if (r < 128) {
                    long bit = 1L << (r - 64);
                    if ((t1 & bit) == 0) { ok = false; break; }
                    t1 &= ~bit;
                } else if (r < 192) {
                    long bit = 1L << (r - 128);
                    if ((t2 & bit) == 0) { ok = false; break; }
                    t2 &= ~bit;
                } else {
                    long bit = 1L << (r - 192);
                    if ((t3 & bit) == 0) { ok = false; break; }
                    t3 &= ~bit;
                }
            }
            if (ok) {
                b[pos] = x;
                if (buildS2Block(pos + 1, idx + 1, cand, cLen, b, t0, t1, t2, t3, mLeft, s2Blocks)) return true;
            }
        }
        return false;
    }

    static void stage1(long cov0, long cov1, long cov2, long cov3,
                       long sk0, long sk1, long sk2, long sk3,
                       int skipped, boolean odd412, int targetM, List<Integer> chosen, String pairName) {
        if (stopPair.get()) return;
        long sn = stage1Nodes.incrementAndGet();
        if ((sn & 0xFFFF) == 0 && System.currentTimeMillis() > pairDeadlineMs) {
            stopPair.set(true);
            return;
        }

        long rm0 = mand0 & ~cov0, rm1 = mand1 & ~cov1, rm2 = mand2 & ~cov2, rm3 = mand3 & ~cov3;
        boolean doingMand = (rm0 != 0 || rm1 != 0 || rm2 != 0 || rm3 != 0);

        if (!doingMand) {
            if (odd412) return; // S(2,6,406): 5400 finite blocks is EVEN -> even # of |S| in {4,12}
            long pm = postMandNodes.incrementAndGet();
            if (pm == 1) {
                System.out.println("  >>> HIT postMand > 0 on " + pairName + " (m=" + targetM + ")! <<<");
            }
            int uncov = Long.bitCount(full0 & ~cov0) + Long.bitCount(full1 & ~cov1)
                    + Long.bitCount(full2 & ~cov2) + Long.bitCount(full3 & ~cov3);
            if (uncov < 15 * targetM) return;
            if (uncov == 15 * targetM) {
                stage2Calls.incrementAndGet();
                List<int[]> s2Blocks = new ArrayList<>();
                if (stage2(full0 & ~cov0, full1 & ~cov1, full2 & ~cov2, full3 & ~cov3, targetM, s2Blocks)) {
                    if (found.compareAndSet(false, true)) {
                        stopPair.set(true);
                        synchronized (System.out) {
                            System.out.println("\n!!! FOUND S(2,6,406) on " + pairName + " (m=" + targetM + ") !!!");
                            for (int c : chosen) {
                                Block blk = allBlocks.get(c);
                                System.out.println("  S1 stab=" + blk.stab + " " + Arrays.toString(blk.pts));
                            }
                            for (int[] blk : s2Blocks) {
                                System.out.println("  S2 stab=1 " + Arrays.toString(blk));
                            }
                        }
                    }
                }
                return;
            }
        }

        long m0 = doingMand ? rm0 : (full0 & ~cov0 & ~sk0);
        long m1 = doingMand ? rm1 : (full1 & ~cov1 & ~sk1);
        long m2 = doingMand ? rm2 : (full2 & ~cov2 & ~sk2);
        long m3 = doingMand ? rm3 : (full3 & ~cov3 & ~sk3);
        long f0 = cov0 | sk0, f1 = cov1 | sk1, f2 = cov2 | sk2, f3 = cov3 | sk3;

        int[][] activeRowCols = doingMand ? rowCols : rowColsS3;

        int bestRow = -1, bestCount = Integer.MAX_VALUE;
        for (int r = 0; r < rows; r++) {
            if (!hasBit(m0, m1, m2, m3, r)) continue;
            int cnt = 0;
            for (int c : activeRowCols[r]) {
                if ((col0[c] & f0) == 0 && (col1[c] & f1) == 0 && (col2[c] & f2) == 0 && (col3[c] & f3) == 0) {
                    cnt++;
                    if (cnt >= bestCount) break;
                }
            }
            if (cnt == 0 && doingMand) return;
            if (cnt < bestCount) {
                bestCount = cnt;
                bestRow = r;
                if (cnt == 0) break;
            }
        }
        if (bestRow == -1) return;

        for (int c : activeRowCols[bestRow]) {
            if ((col0[c] & f0) == 0 && (col1[c] & f1) == 0 && (col2[c] & f2) == 0 && (col3[c] & f3) == 0) {
                chosen.add(c);
                stage1(cov0 | col0[c], cov1 | col1[c], cov2 | col2[c], cov3 | col3[c],
                        sk0, sk1, sk2, sk3, skipped, odd412 ^ colIs412[c], targetM, chosen, pairName);
                chosen.remove(chosen.size() - 1);
            }
        }

        if (!doingMand && skipped < 15 * targetM) {
            long ns0 = (bestRow < 64) ? (sk0 | (1L << bestRow)) : sk0;
            long ns1 = (bestRow >= 64 && bestRow < 128) ? (sk1 | (1L << (bestRow - 64))) : sk1;
            long ns2 = (bestRow >= 128 && bestRow < 192) ? (sk2 | (1L << (bestRow - 128))) : sk2;
            long ns3 = (bestRow >= 192) ? (sk3 | (1L << (bestRow - 192))) : sk3;
            stage1(cov0, cov1, cov2, cov3, ns0, ns1, ns2, ns3, skipped + 1, odd412, targetM, chosen, pairName);
        }
    }

    static void runPair(String pairName, boolean isCyclic, int[] lNonZero) throws InterruptedException {
        initOrbits(lNonZero);
        allBlocks = generateBlocks(isCyclic);

        int C = allBlocks.size();
        col0 = new long[C]; col1 = new long[C]; col2 = new long[C]; col3 = new long[C];
        colIs412 = new boolean[C];
        List<List<Integer>> rCols = new ArrayList<>();
        for (int r = 0; r < rows; r++) rCols.add(new ArrayList<>());
        for (int c = 0; c < C; c++) {
            Block b = allBlocks.get(c);
            col0[c] = b.w0; col1[c] = b.w1; col2[c] = b.w2; col3[c] = b.w3;
            colIs412[c] = (b.stab == 4 || b.stab == 12);
            for (int r = 0; r < rows; r++) {
                if (hasBit(b.w0, b.w1, b.w2, b.w3, r)) rCols.get(r).add(c);
            }
        }
        rowCols = new int[rows][];
        rowColsS3 = new int[rows][];
        for (int r = 0; r < rows; r++) {
            rowCols[r] = rCols.get(r).stream().mapToInt(Integer::intValue).toArray();
            rowColsS3[r] = Arrays.stream(rowCols[r]).filter(c -> allBlocks.get(c).stab == 3).toArray();
        }

        // Find tightest mandatory row for root branching
        int rootRow = -1, bestCnt = Integer.MAX_VALUE;
        for (int r = 0; r < rows; r++) {
            if (!hasBit(mand0, mand1, mand2, mand3, r)) continue;
            if (rowCols[r].length < bestCnt) {
                bestCnt = rowCols[r].length;
                rootRow = r;
            }
        }
        if (rootRow != -1 && bestCnt == 0) {
            System.out.printf("PAIR %-8s (%s) | rows=%3d cols=%6d | SKIP (uncoverable mand row)%n",
                    pairName, isCyclic ? "C4  " : "C2x2", rows, C);
            return;
        }

        int[] mValues = {0, 1};
        for (int targetM : mValues) {
            long t0 = System.currentTimeMillis();
            stopPair.set(false);
            stage1Nodes.set(0);
            postMandNodes.set(0);
            stage2Calls.set(0);
            pairDeadlineMs = System.currentTimeMillis() + PAIR_TIMEOUT_MS;

            if (rootRow == -1) {
                stage1(0, 0, 0, 0, 0, 0, 0, 0, 0, false, targetM, new ArrayList<>(), pairName);
            } else {
                ExecutorService pool = Executors.newFixedThreadPool(THREADS);
                for (int c : rowCols[rootRow]) {
                    pool.submit(() -> {
                        List<Integer> chosen = new ArrayList<>();
                        chosen.add(c);
                        stage1(col0[c], col1[c], col2[c], col3[c], 0, 0, 0, 0, 0, colIs412[c], targetM, chosen, pairName);
                    });
                }
                pool.shutdown();
                pool.awaitTermination(1, TimeUnit.HOURS);
            }

            String status = found.get() ? "FOUND" : (stopPair.get() ? "TIMEOUT" : "EXHAUSTED");
            System.out.printf("PAIR %-8s (%s) m=%d | rows=%3d cols=%6d | %9s in %5d ms | nodes=%10d postMand=%d s2=%d%n",
                    pairName, isCyclic ? "C4  " : "C2x2", targetM, rows, C,
                    status, System.currentTimeMillis() - t0,
                    stage1Nodes.get(), postMandNodes.get(), stage2Calls.get());

            if (found.get()) return;
            // If m=0 exhausted with postMand=0, no m>=1 can succeed either
            if (!stopPair.get() && postMandNodes.get() == 0) break;
        }
    }

    public static void main(String[] args) throws Exception {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(S26406Finder.class.getResourceAsStream("/gemini/cands_1620.txt")))) {
            String line;
            while ((line = readGapLine(br)) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                if (line.startsWith("GROUP ")) {
                    System.out.println("\n=== " + line + " ===");
                    for (int i = 0; i < N; i++) {
                        String[] parts = readGapLine(br).trim().split("\\s+");
                        for (int j = 0; j < N; j++) {
                            MUL[i][j] = Integer.parseInt(parts[j]);
                            if (MUL[i][j] == 0) INV[i] = j;
                        }
                    }
                } else if (line.startsWith("PAIR ")) {
                    String[] parts = line.split("\\s+");
                    String pairName = parts[1];
                    boolean isCyclic = Boolean.parseBoolean(parts[2]);
                    int[] lNonZero = new int[4];
                    for (int k = 0; k < 4; k++) lNonZero[k] = Integer.parseInt(parts[3 + k]);

                    for (int i = 0; i < N; i++) PHI[0][i] = i;
                    for (int k = 1; k <= 3; k++) {
                        String[] p = readGapLine(br).trim().split("\\s+");
                        for (int i = 0; i < N; i++) PHI[k][i] = Integer.parseInt(p[i]);
                    }

                    runPair(pairName, isCyclic, lNonZero);
                    if (found.get()) return;
                }
            }
        }
    }
}