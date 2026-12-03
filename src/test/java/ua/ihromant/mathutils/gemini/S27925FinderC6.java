package ua.ihromant.mathutils.gemini;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public class S27925FinderC6 {
    static final int V = 925;
    static final int ROWS = 82; // 10 mandatory + 72 regular
    static final int THREADS = 24;
    static final long TIMEOUT_MS = 30_000L;

    static final int[][] SUB = new int[V][V];
    static final int[] NEG = new int[V];
    static final int[] RHO = new int[V];
    static final int[] RHO2 = new int[V];
    static final int[] SIG = new int[V];

    static final int[] diffRow = new int[V];
    static final int[] rowRep = new int[ROWS];
    static final int[] pairStab = new int[ROWS];
    static final long FULL0 = -1L;
    static final long FULL1 = (1L << (ROWS - 64)) - 1L;
    static long mand0, mand1;

    static List<Block> allBlocks;
    static long[] col0, col1;
    static int[][] rowCols;
    static int[][] rowColsNonMand;

    static AtomicBoolean stop = new AtomicBoolean(false);
    static AtomicBoolean found = new AtomicBoolean(false);
    static AtomicLong s1Nodes = new AtomicLong(0);
    static AtomicLong postMandNodes = new AtomicLong(0);
    static AtomicLong s2Calls = new AtomicLong(0);
    static long deadlineMs;

    static class Block {
        final int[] pts;
        final int stab;
        final long w0, w1;
        Block(int[] pts, int stab, long w0, long w1) {
            this.pts = pts; this.stab = stab; this.w0 = w0; this.w1 = w1;
        }
    }

    static boolean hasBit(long w0, long w1, int r) {
        return r < 64 ? ((w0 & (1L << r)) != 0) : ((w1 & (1L << (r - 64))) != 0);
    }

    static int encode(int x1, int x2, int y) {
        return (x1 * 5 + x2) * 37 + y;
    }

    static void initGroup(boolean invert37) {
        for (int a = 0; a < V; a++) {
            int ay = a % 37, a2 = (a / 37) % 5, a1 = a / 185;
            NEG[a] = encode((5 - a1) % 5, (5 - a2) % 5, (37 - ay) % 37);
            RHO[a] = encode((4 * a2) % 5, (a1 + 4 * a2) % 5, (10 * ay) % 37);
            SIG[a] = invert37
                    ? encode(a1, a2, (37 - ay) % 37)
                    : encode((5 - a1) % 5, (5 - a2) % 5, ay);
            for (int b = 0; b < V; b++) {
                int by = b % 37, b2 = (b / 37) % 5, b1 = b / 185;
                SUB[a][b] = encode((a1 - b1 + 5) % 5, (a2 - b2 + 5) % 5, (ay - by + 37) % 37);
            }
        }
        for (int a = 0; a < V; a++) RHO2[a] = RHO[RHO[a]];

        Arrays.fill(diffRow, -1);
        int rows = 0;
        mand0 = mand1 = 0;
        for (int d = 1; d < V; d++) {
            if (diffRow[d] != -1) continue;
            rowRep[rows] = d;
            int sz = 0;
            int cur = d;
            for (int k = 0; k < 3; k++) {
                int[] imgs = {cur, NEG[cur], SIG[cur], NEG[SIG[cur]]};
                for (int x : imgs) {
                    if (diffRow[x] == -1) { diffRow[x] = rows; sz++; }
                }
                cur = RHO[cur];
            }
            pairStab[rows] = 12 / sz; // 2 if mandatory (sz=6), 1 if regular (sz=12)
            if (pairStab[rows] > 1) {
                if (rows < 64) mand0 |= (1L << rows);
                else mand1 |= (1L << (rows - 64));
            }
            rows++;
        }
        if (rows != ROWS) throw new IllegalStateException("Expected " + ROWS + " rows, got " + rows);
    }

    static void tryAdd(int[] pts, int expectedStab, int[] counts, int[] used, Map<String, Block> unique) {
        int uLen = 0;
        for (int i = 0; i < 7; i++) {
            for (int j = i + 1; j < 7; j++) {
                int r = diffRow[SUB[pts[i]][pts[j]]];
                if (counts[r] == 0) used[uLen++] = r;
                counts[r]++;
            }
        }
        boolean ok = true;
        for (int k = 0; k < uLen; k++) {
            int r = used[k];
            if (counts[r] * pairStab[r] != expectedStab) { ok = false; break; }
        }
        if (ok) {
            long w0 = 0, w1 = 0;
            for (int k = 0; k < uLen; k++) {
                int r = used[k];
                if (r < 64) w0 |= (1L << r);
                else w1 |= (1L << (r - 64));
            }
            unique.putIfAbsent(w0 + ":" + w1, new Block(pts.clone(), expectedStab, w0, w1));
        }
        for (int k = 0; k < uLen; k++) counts[used[k]] = 0;
    }

    static List<Block> generateBlocks() {
        Map<String, Block> unique = new HashMap<>();
        int[] counts = new int[ROWS];
        int[] used = new int[21];

        // 1. |S| = 6: {0} U H*a
        for (int r = 0; r < ROWS; r++) {
            if (pairStab[r] > 1) continue;
            int a = rowRep[r];
            int sa = SIG[a];
            tryAdd(new int[]{0, a, RHO[a], RHO2[a], sa, RHO[sa], RHO2[sa]}, 6, counts, used, unique);
        }

        // 2. |S| = 3: {0} U {a, rho a, rho2 a} U {b, rho b, rho2 b}
        for (int ra = 0; ra < ROWS; ra++) {
            if (pairStab[ra] > 1) continue;
            int a = rowRep[ra], a1 = RHO[a], a2 = RHO2[a];
            for (int b = 1; b < V; b++) {
                if (b == a || b == a1 || b == a2) continue;
                tryAdd(new int[]{0, a, a1, a2, b, RHO[b], RHO2[b]}, 3, counts, used, unique);
            }
        }

        // 3. |S| = 2: sigma-invariant containing 0
        List<Integer> fixed = new ArrayList<>();
        List<int[]> pairs = new ArrayList<>();
        boolean[] seen = new boolean[V];
        seen[0] = true;
        for (int x = 1; x < V; x++) {
            if (seen[x]) continue;
            int sx = SIG[x];
            if (sx == x) {
                seen[x] = true;
                fixed.add(x);
            } else {
                seen[x] = seen[sx] = true;
                pairs.add(new int[]{x, sx});
            }
        }
        int F = fixed.size(), P = pairs.size();

        // 3a. 3 fixed points {0, f1, f2} + 2 sigma-pairs
        for (int i = 0; i < F; i++) {
            int f1 = fixed.get(i);
            int r1 = diffRow[f1];
            for (int j = i + 1; j < F; j++) {
                int f2 = fixed.get(j);
                int r2 = diffRow[f2], r12 = diffRow[SUB[f1][f2]];
                if (r1 == r2 || r1 == r12 || r2 == r12) continue;
                for (int p1 = 0; p1 < P; p1++) {
                    int u1 = pairs.get(p1)[0], v1 = pairs.get(p1)[1];
                    int rp1 = diffRow[SUB[u1][v1]];
                    if (rp1 == r1 || rp1 == r2 || rp1 == r12) continue;
                    for (int p2 = p1 + 1; p2 < P; p2++) {
                        int u2 = pairs.get(p2)[0], v2 = pairs.get(p2)[1];
                        int rp2 = diffRow[SUB[u2][v2]];
                        if (rp2 == rp1) continue;
                        tryAdd(new int[]{0, f1, f2, u1, v1, u2, v2}, 2, counts, used, unique);
                    }
                }
            }
        }

        // 3b. 1 fixed point {0} + 3 sigma-pairs (fix p1 to canonical rep per diffRow)
        boolean[] usedP1Row = new boolean[ROWS];
        for (int p1 = 0; p1 < P; p1++) {
            int u1 = pairs.get(p1)[0], v1 = pairs.get(p1)[1];
            int ro1 = diffRow[u1];
            if (usedP1Row[ro1]) continue;
            usedP1Row[ro1] = true;
            int rp1 = diffRow[SUB[u1][v1]];
            for (int p2 = 0; p2 < P; p2++) {
                if (p2 == p1) continue;
                int u2 = pairs.get(p2)[0], v2 = pairs.get(p2)[1];
                int rp2 = diffRow[SUB[u2][v2]];
                if (rp2 == rp1) continue;
                for (int p3 = p2 + 1; p3 < P; p3++) {
                    if (p3 == p1) continue;
                    int u3 = pairs.get(p3)[0], v3 = pairs.get(p3)[1];
                    int rp3 = diffRow[SUB[u3][v3]];
                    if (rp3 == rp1 || rp3 == rp2) continue;
                    tryAdd(new int[]{0, u1, v1, u2, v2, u3, v3}, 2, counts, used, unique);
                }
            }
        }

        return new ArrayList<>(unique.values());
    }

    static boolean stage2(long r0, long r1, int mLeft, List<int[]> s2Blocks) {
        if (mLeft == 0) return r0 == 0 && r1 == 0;
        if (stop.get()) return false;

        int row = (r0 != 0) ? Long.numberOfTrailingZeros(r0) : (64 + Long.numberOfTrailingZeros(r1));
        long n0 = row < 64 ? (r0 & ~(1L << row)) : r0;
        long n1 = row >= 64 ? (r1 & ~(1L << (row - 64))) : r1;
        int d = rowRep[row];

        int[] cand = new int[V];
        int cLen = 0;
        for (int x = 1; x < V; x++) {
            if (x == d) continue;
            int o0 = diffRow[x];
            if (!hasBit(n0, n1, o0)) continue;
            int o1 = diffRow[SUB[x][d]];
            if (o1 == o0 || !hasBit(n0, n1, o1)) continue;
            cand[cLen++] = x;
        }

        int[] b = new int[7];
        b[0] = 0; b[1] = d;
        return buildS2Block(2, 0, cand, cLen, b, n0, n1, mLeft, s2Blocks);
    }

    static boolean buildS2Block(int pos, int startIdx, int[] cand, int cLen, int[] b,
                                long r0, long r1, int mLeft, List<int[]> s2Blocks) {
        if (pos == 7) {
            s2Blocks.add(b.clone());
            if (stage2(r0, r1, mLeft - 1, s2Blocks)) return true;
            s2Blocks.remove(s2Blocks.size() - 1);
            return false;
        }
        for (int idx = startIdx; idx <= cLen - (7 - pos); idx++) {
            int x = cand[idx];
            long t0 = r0, t1 = r1;
            boolean ok = true;
            for (int i = 0; i < pos; i++) {
                int r = diffRow[SUB[x][b[i]]];
                if (r < 64) {
                    long bit = 1L << r;
                    if ((t0 & bit) == 0) { ok = false; break; }
                    t0 &= ~bit;
                } else {
                    long bit = 1L << (r - 64);
                    if ((t1 & bit) == 0) { ok = false; break; }
                    t1 &= ~bit;
                }
            }
            if (ok) {
                b[pos] = x;
                if (buildS2Block(pos + 1, idx + 1, cand, cLen, b, t0, t1, mLeft, s2Blocks)) return true;
            }
        }
        return false;
    }

    static void stage1(long cov0, long cov1, long sk0, long sk1,
                       int skipped, int targetM, List<Integer> chosen, String label) {
        if (stop.get()) return;
        long sn = s1Nodes.incrementAndGet();
        if ((sn & 0xFFFF) == 0 && System.currentTimeMillis() > deadlineMs) {
            stop.set(true);
            return;
        }

        long rm0 = mand0 & ~cov0, rm1 = mand1 & ~cov1;
        boolean doingMand = (rm0 != 0 || rm1 != 0);

        if (!doingMand) {
            int uncov = Long.bitCount(FULL0 & ~cov0) + Long.bitCount(FULL1 & ~cov1);
            if (uncov % 7 != 0 || uncov < 21 * targetM) return;

            if (postMandNodes.incrementAndGet() == 1) {
                System.out.println("  >>> HIT postMand > 0 on " + label + " (m=" + targetM + ", uncov=" + uncov + ")! <<<");
            }
            if (uncov == 21 * targetM) {
                s2Calls.incrementAndGet();
                List<int[]> s2 = new ArrayList<>();
                if (stage2(FULL0 & ~cov0, FULL1 & ~cov1, targetM, s2)) {
                    if (found.compareAndSet(false, true)) {
                        stop.set(true);
                        synchronized (System.out) {
                            System.out.println("\n!!! FOUND S(2,7,925) on " + label + " (m=" + targetM + ") !!!");
                            for (int c : chosen) {
                                Block blk = allBlocks.get(c);
                                System.out.println("  S" + blk.stab + " " + Arrays.toString(blk.pts));
                            }
                            for (int[] blk : s2) System.out.println("  S1 " + Arrays.toString(blk));
                        }
                    }
                }
                return;
            }
        }

        long m0 = doingMand ? rm0 : (FULL0 & ~cov0 & ~sk0);
        long m1 = doingMand ? rm1 : (FULL1 & ~cov1 & ~sk1);
        long f0 = cov0 | sk0, f1 = cov1 | sk1;
        int[][] activeCols = doingMand ? rowCols : rowColsNonMand;

        int bestRow = -1, bestCnt = Integer.MAX_VALUE;
        for (int r = 0; r < ROWS; r++) {
            if (!hasBit(m0, m1, r)) continue;
            int cnt = 0;
            for (int c : activeCols[r]) {
                if ((col0[c] & f0) == 0 && (col1[c] & f1) == 0) {
                    cnt++;
                    if (cnt >= bestCnt) break;
                }
            }
            if (cnt == 0 && (doingMand || skipped >= 21 * targetM)) return;
            if (cnt < bestCnt) {
                bestCnt = cnt;
                bestRow = r;
                if (cnt == 0) break;
            }
        }
        if (bestRow == -1) return;

        for (int c : activeCols[bestRow]) {
            if ((col0[c] & f0) == 0 && (col1[c] & f1) == 0) {
                chosen.add(c);
                stage1(cov0 | col0[c], cov1 | col1[c], sk0, sk1, skipped, targetM, chosen, label);
                chosen.remove(chosen.size() - 1);
            }
        }

        if (!doingMand && skipped < 21 * targetM) {
            long ns0 = bestRow < 64 ? (sk0 | (1L << bestRow)) : sk0;
            long ns1 = bestRow >= 64 ? (sk1 | (1L << (bestRow - 64))) : sk1;
            stage1(cov0, cov1, ns0, ns1, skipped + 1, targetM, chosen, label);
        }
    }

    static void runCase(boolean invert37) throws InterruptedException {
        String label = invert37 ? "C6(inv37)" : "C6(inv25)";
        initGroup(invert37);
        allBlocks = generateBlocks();
        int C = allBlocks.size();
        col0 = new long[C]; col1 = new long[C];
        List<List<Integer>> rCols = new ArrayList<>();
        for (int r = 0; r < ROWS; r++) rCols.add(new ArrayList<>());
        for (int c = 0; c < C; c++) {
            Block b = allBlocks.get(c);
            col0[c] = b.w0; col1[c] = b.w1;
            for (int r = 0; r < ROWS; r++) if (hasBit(b.w0, b.w1, r)) rCols.get(r).add(c);
        }
        rowCols = new int[ROWS][];
        rowColsNonMand = new int[ROWS][];
        int rootRow = -1, bestCnt = Integer.MAX_VALUE;
        for (int r = 0; r < ROWS; r++) {
            rowCols[r] = rCols.get(r).stream().mapToInt(Integer::intValue).toArray();
            rowColsNonMand[r] = Arrays.stream(rowCols[r]).filter(c -> allBlocks.get(c).stab == 3).toArray();
            if (pairStab[r] > 1 && rowCols[r].length < bestCnt) {
                bestCnt = rowCols[r].length;
                rootRow = r;
            }
        }
        System.out.println("\n=== " + label + " | rows=" + ROWS + " cols=" + C + " minMandDeg=" + bestCnt + " ===");
        if (bestCnt == 0) { System.out.println("SKIP (uncoverable mand row)"); return; }

        for (int m : new int[]{0, 1}) {
            long t0 = System.currentTimeMillis();
            stop.set(false);
            s1Nodes.set(0);
            postMandNodes.set(0);
            s2Calls.set(0);
            deadlineMs = t0 + TIMEOUT_MS;

            ExecutorService pool = Executors.newFixedThreadPool(THREADS);
            for (int c : rowCols[rootRow]) {
                pool.submit(() -> {
                    List<Integer> chosen = new ArrayList<>();
                    chosen.add(c);
                    stage1(col0[c], col1[c], 0, 0, 0, m, chosen, label);
                });
            }
            pool.shutdown();
            pool.awaitTermination(1, TimeUnit.HOURS);

            String status = found.get() ? "FOUND" : (stop.get() ? "TIMEOUT" : "EXHAUSTED");
            System.out.printf("%s m=%d | %9s in %5d ms | nodes=%10d postMand=%d s2=%d%n",
                    label, m, status, System.currentTimeMillis() - t0,
                    s1Nodes.get(), postMandNodes.get(), s2Calls.get());
            if (found.get()) return;
        }
    }

    public static void main(String[] args) throws Exception {
        runCase(true);
        if (!found.get()) runCase(false);
    }
}