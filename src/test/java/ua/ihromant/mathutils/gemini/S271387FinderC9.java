package ua.ihromant.mathutils.gemini;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public class S271387FinderC9 {
    static final int V = 1387; // 19 * 73
    static final int THREADS = 24;
    static final long TIMEOUT_MS = 30_000L;

    static int[] diffRow = new int[V];
    static int[] rowRep = new int[77];
    static final long FULL0 = -1L;
    static final long FULL1 = (1L << (77 - 64)) - 1L;

    static List<Block> s3Blocks;
    static long[] col0, col1;
    static int[][] rowCols;

    static AtomicBoolean stop = new AtomicBoolean(false);
    static AtomicBoolean found = new AtomicBoolean(false);
    static AtomicLong s1Nodes = new AtomicLong(0);
    static AtomicLong s2Calls = new AtomicLong(0);
    static long deadlineMs;

    static class Block {
        final int[] pts;
        final long w0, w1;
        Block(int[] pts, long w0, long w1) {
            this.pts = pts; this.w0 = w0; this.w1 = w1;
        }
    }

    static boolean hasBit(long w0, long w1, int r) {
        return r < 64 ? ((w0 & (1L << r)) != 0) : ((w1 & (1L << (r - 64))) != 0);
    }

    static int mod(int x) {
        int r = x % V;
        return r < 0 ? r + V : r;
    }

    static List<Integer> findC9Generators() {
        List<Integer> gens = new ArrayList<>();
        Set<Set<Integer>> seenGroups = new HashSet<>();
        for (int g = 2; g < V; g++) {
            int cur = 1;
            Set<Integer> grp = new HashSet<>();
            boolean ok = true;
            for (int k = 1; k <= 9; k++) {
                cur = (cur * g) % V;
                if (k < 9 && (cur % 19 == 1 || cur % 73 == 1)) { ok = false; break; }
                grp.add(cur);
            }
            if (ok && cur == 1 && grp.size() == 9 && seenGroups.add(grp)) {
                gens.add(g);
            }
        }
        return gens;
    }

    static void initOrbits(int gen) {
        Arrays.fill(diffRow, -1);
        int rows = 0;
        for (int d = 1; d < V; d++) {
            if (diffRow[d] != -1) continue;
            rowRep[rows] = d;
            int cur = d;
            for (int k = 0; k < 9; k++) {
                diffRow[cur] = rows;
                diffRow[V - cur] = rows;
                cur = (cur * gen) % V;
            }
            rows++;
        }
        if (rows != 77) throw new IllegalStateException("Expected 77 rows, got " + rows);
    }

    static List<Block> generateS3Blocks(int gen) {
        int rho = (gen * gen % V) * gen % V; // order 3
        int rho2 = (rho * rho) % V;

        Map<String, Block> unique = new HashMap<>();
        int[] counts = new int[77];
        int[] used = new int[21];

        // B = {0, a, rho*a, rho2*a, b, rho*b, rho2*b}; fix a to one rep per row
        for (int ra = 0; ra < 77; ra++) {
            int a = rowRep[ra];
            int a1 = (a * rho) % V, a2 = (a * rho2) % V;
            for (int b = 1; b < V; b++) {
                if (b == a || b == a1 || b == a2) continue;
                int b1 = (b * rho) % V, b2 = (b * rho2) % V;
                int[] pts = {0, a, a1, a2, b, b1, b2};

                int uLen = 0;
                boolean ok = true;
                for (int i = 0; i < 7 && ok; i++) {
                    for (int j = i + 1; j < 7; j++) {
                        int r = diffRow[mod(pts[i] - pts[j])];
                        if (counts[r] == 0) used[uLen++] = r;
                        counts[r]++;
                        if (counts[r] > 3) { ok = false; break; }
                    }
                }
                if (ok && uLen == 7) {
                    long w0 = 0, w1 = 0;
                    for (int k = 0; k < 7; k++) {
                        int r = used[k];
                        if (r < 64) w0 |= (1L << r);
                        else w1 |= (1L << (r - 64));
                    }
                    unique.putIfAbsent(w0 + ":" + w1, new Block(pts, w0, w1));
                }
                for (int k = 0; k < uLen; k++) counts[used[k]] = 0;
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
            int o1 = diffRow[mod(x - d)];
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
                int r = diffRow[mod(x - b[i])];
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
                       int skipped, int targetM, List<Integer> chosen, int gen) {
        if (stop.get()) return;
        long sn = s1Nodes.incrementAndGet();
        if ((sn & 0xFFFF) == 0 && System.currentTimeMillis() > deadlineMs) {
            stop.set(true);
            return;
        }

        int uncov = Long.bitCount(FULL0 & ~cov0) + Long.bitCount(FULL1 & ~cov1);
        if (uncov == 21 * targetM) {
            s2Calls.incrementAndGet();
            List<int[]> s2 = new ArrayList<>();
            if (stage2(FULL0 & ~cov0, FULL1 & ~cov1, targetM, s2)) {
                if (found.compareAndSet(false, true)) {
                    stop.set(true);
                    synchronized (System.out) {
                        System.out.println("\n!!! FOUND S(2,7,1387) on gen=" + gen + " (m=" + targetM + ") !!!");
                        for (int c : chosen) System.out.println("  S3 " + Arrays.toString(s3Blocks.get(c).pts));
                        for (int[] blk : s2) System.out.println("  S1 " + Arrays.toString(blk));
                    }
                }
            }
            return;
        }

        long m0 = FULL0 & ~cov0 & ~sk0;
        long m1 = FULL1 & ~cov1 & ~sk1;
        long f0 = cov0 | sk0, f1 = cov1 | sk1;

        int bestRow = -1, bestCnt = Integer.MAX_VALUE;
        for (int r = 0; r < 77; r++) {
            if (!hasBit(m0, m1, r)) continue;
            int cnt = 0;
            for (int c : rowCols[r]) {
                if ((col0[c] & f0) == 0 && (col1[c] & f1) == 0) {
                    cnt++;
                    if (cnt >= bestCnt) break;
                }
            }
            if (cnt == 0 && skipped >= 21 * targetM) return;
            if (cnt < bestCnt) {
                bestCnt = cnt;
                bestRow = r;
                if (cnt == 0) break;
            }
        }
        if (bestRow == -1) return;

        for (int c : rowCols[bestRow]) {
            if ((col0[c] & f0) == 0 && (col1[c] & f1) == 0) {
                chosen.add(c);
                stage1(cov0 | col0[c], cov1 | col1[c], sk0, sk1, skipped, targetM, chosen, gen);
                chosen.remove(chosen.size() - 1);
            }
        }

        if (skipped < 21 * targetM) {
            long ns0 = bestRow < 64 ? (sk0 | (1L << bestRow)) : sk0;
            long ns1 = bestRow >= 64 ? (sk1 | (1L << (bestRow - 64))) : sk1;
            stage1(cov0, cov1, ns0, ns1, skipped + 1, targetM, chosen, gen);
        }
    }

    public static void main(String[] args) throws Exception {
        List<Integer> gens = findC9Generators();
        System.out.println("Found " + gens.size() + " fixed-point-free C9 multipliers: " + gens);

        for (int gen : gens) {
            initOrbits(gen);
            s3Blocks = generateS3Blocks(gen);
            int C = s3Blocks.size();
            col0 = new long[C]; col1 = new long[C];
            List<List<Integer>> rCols = new ArrayList<>();
            for (int r = 0; r < 77; r++) rCols.add(new ArrayList<>());
            for (int c = 0; c < C; c++) {
                Block b = s3Blocks.get(c);
                col0[c] = b.w0; col1[c] = b.w1;
                for (int r = 0; r < 77; r++) if (hasBit(b.w0, b.w1, r)) rCols.get(r).add(c);
            }
            rowCols = new int[77][];
            int rootRow = 0;
            for (int r = 0; r < 77; r++) {
                rowCols[r] = rCols.get(r).stream().mapToInt(Integer::intValue).toArray();
                if (rowCols[r].length < rowCols[rootRow].length) rootRow = r;
            }

            for (int m : new int[]{0, 1, 2}) {
                long t0 = System.currentTimeMillis();
                stop.set(false);
                s1Nodes.set(0);
                s2Calls.set(0);
                deadlineMs = t0 + TIMEOUT_MS;

                ExecutorService pool = Executors.newFixedThreadPool(THREADS);
                for (int c : rowCols[rootRow]) {
                    pool.submit(() -> {
                        List<Integer> chosen = new ArrayList<>();
                        chosen.add(c);
                        stage1(col0[c], col1[c], 0, 0, 0, m, chosen, gen);
                    });
                }
                if (m > 0) {
                    long ns0 = rootRow < 64 ? (1L << rootRow) : 0L;
                    long ns1 = rootRow >= 64 ? (1L << (rootRow - 64)) : 0L;
                    pool.submit(() -> stage1(0, 0, ns0, ns1, 1, m, new ArrayList<>(), gen));
                }
                pool.shutdown();
                pool.awaitTermination(1, TimeUnit.HOURS);

                String status = found.get() ? "FOUND" : (stop.get() ? "TIMEOUT" : "EXHAUSTED");
                System.out.printf("gen=%4d m=%d | s3Cols=%5d | %9s in %5d ms | nodes=%10d s2=%d%n",
                        gen, m, C, status, System.currentTimeMillis() - t0, s1Nodes.get(), s2Calls.get());
                if (found.get()) return;
            }
        }
    }
}