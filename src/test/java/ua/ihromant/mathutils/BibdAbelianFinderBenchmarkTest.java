package ua.ihromant.mathutils;

import org.junit.jupiter.api.Test;
import ua.ihromant.mathutils.BibdAbelianFinderTest.ShortBlockOrbit;
import ua.ihromant.mathutils.BibdAbelianFinderTest.State;
import ua.ihromant.mathutils.group.CyclicProduct;
import ua.ihromant.mathutils.group.Group;
import ua.ihromant.mathutils.group.TableGroup;
import ua.ihromant.mathutils.util.FixBS;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class BibdAbelianFinderBenchmarkTest {
    private record BenchCase(Group group, int k, int expectedUnique) {}

    private static final List<BenchCase> FAST_CASES = List.of(
            new BenchCase(new CyclicProduct(5, 5), 3, 3),
            new BenchCase(new CyclicProduct(5, 5), 4, 1),
            new BenchCase(new CyclicProduct(3, 3, 5), 5, 1),
            new BenchCase(new CyclicProduct(7, 7), 4, 12)
    );

    @Test
    public void benchFast() {
        for (BenchCase c : FAST_CASES) {
            runBenchmark(c);
        }
    }

    @Test
    public void bench49k3() {
        runBenchmark(new BenchCase(new CyclicProduct(7, 7), 3, 3862));
    }

    @Test
    public void bench81() {
        runBenchmark(new BenchCase(new CyclicProduct(3, 3, 9), 5, 0));
        runBenchmark(new BenchCase(new CyclicProduct(9, 9), 5, 14));
        runBenchmark(new BenchCase(new CyclicProduct(3, 27), 5, 72));
    }

    @Test
    public void bench121() {
        runBenchmark(new BenchCase(new CyclicProduct(11, 11), 6, 20));
    }

    @Test
    public void bench125() {
        runBenchmark(new BenchCase(new CyclicProduct(5, 25), 6, 32));
        runBenchmark(new BenchCase(new CyclicProduct(5, 5, 5), 6, 8));
    }

    @Test
    public void bench126() {
        runBenchmark(new BenchCase(new CyclicProduct(2, 3, 3, 7), 6, 24));
    }

    //@Test
    public void bench169() {
        runBenchmark(new BenchCase(new CyclicProduct(13, 13), 7, 7));
    }

    @Test
    public void bench169Sample() {
        runSampleBenchmark(new CyclicProduct(13, 13), 7, 1000);
    }

    @Test
    public void bench175Sample() {
        runSampleBenchmark(new CyclicProduct(5, 5, 7), 7, 1000);
    }

    //@Test
    public void bench175() {
        runBenchmark(new BenchCase(new CyclicProduct(5, 5, 7), 7, 3));
    }

    private void runBenchmark(BenchCase c) {
        Group group = c.group();
        int k = c.k();
        int v = group.order();
        int blocksNeeded = v / k / (k - 1);
        int rest = v % (k * (k - 1));
        TableGroup table = group.asTable();
        FixBS[][] mirrorMask = BibdAbelianFinderTest.buildMirrorMask(table, k);
        int[][] auths = group.auth();
        List<ShortBlockOrbit> orbits = BibdAbelianFinderTest.shortBlockOrbits(table, k, auths);

        int totalFirstBlocks = 0;
        int totalRaw = 0;
        long uniqueCount = 0;
        long firstNanos = 0;
        long searchNanos = 0;
        long filterNanos = 0;
        List<int[][]> allCanonical = new ArrayList<>();

        for (ShortBlockOrbit orbit : orbits) {
            long t0 = System.nanoTime();
            List<int[]> firstBlocks = BibdAbelianFinderTest.findFirstBlocks(table, mirrorMask, k, orbit.filter(), orbit.stabAuths());
            long t1 = System.nanoTime();

            List<int[][]> rawDesigns;
            if (blocksNeeded == 1) {
                rawDesigns = firstBlocks.stream().map(init -> new int[][]{init}).toList();
            } else {
                rawDesigns = Collections.synchronizedList(new ArrayList<>());
                firstBlocks.parallelStream().forEach(init -> {
                    int[][] design = new int[blocksNeeded][k];
                    System.arraycopy(init, 0, design[0], 0, k);
                    State initial = State.forDesign(table, mirrorMask, orbit.filter(), design, k, 1);
                    BibdAbelianFinderTest.calcCycles(initial, 1, 2, 1, rawDesigns::add);
                });
            }
            long t2 = System.nanoTime();

            List<int[][]> orbitCanonical = rawDesigns.parallelStream()
                    .flatMap(des -> BibdAbelianFinderTest.collectCanonicalMirrors(des, orbit.stabAuths(), table).stream())
                    .toList();
            long t3 = System.nanoTime();

            if (rest == k || rest == k - 1) {
                int[] sb = BibdAbelianFinderTest.buildShortBlock(orbit.filter(), v, k, rest);
                for (int[][] des : orbitCanonical) {
                    int[][] full = Arrays.copyOf(des, des.length + 1);
                    full[des.length] = sb;
                    allCanonical.add(full);
                }
            } else {
                allCanonical.addAll(orbitCanonical);
            }

            totalFirstBlocks += firstBlocks.size();
            totalRaw += rawDesigns.size();
            uniqueCount += orbitCanonical.size();
            firstNanos += (t1 - t0);
            searchNanos += (t2 - t1);
            filterNanos += (t3 - t2);
        }

        long nonIso = -1;
        if (allCanonical.size() <= 500) {
            nonIso = allCanonical.parallelStream()
                    .map(full -> new FixBS(Liner.byDiffFamily(table, full).graphData().canonical()))
                    .distinct()
                    .count();
        }

        System.out.printf("%s (v=%d, k=%d, orbits=%d) | firstBlocks=%d (%.2fs) | raw=%d | unique=%d | nonIso=%d | search=%.2fs | filter=%.2fs%n",
                group.name(), v, k, orbits.size(),
                totalFirstBlocks, firstNanos / 1e9,
                totalRaw, uniqueCount, nonIso,
                searchNanos / 1e9, filterNanos / 1e9);

        if (c.expectedUnique() >= 0) {
            assertEquals(c.expectedUnique(), uniqueCount,
                    "Unique count mismatch for " + group.name() + ", k=" + k);
        }
    }

    private void runSampleBenchmark(Group group, int k, int sampleSize) {
        int v = group.order();
        int blocksNeeded = v / k / (k - 1);
        TableGroup table = group.asTable();
        FixBS[][] mirrorMask = BibdAbelianFinderTest.buildMirrorMask(table, k);
        int[][] auths = group.auth();
        List<ShortBlockOrbit> orbits = BibdAbelianFinderTest.shortBlockOrbits(table, k, auths);

        record Task(FixBS filter, int[] init) {}
        long t0 = System.nanoTime();
        List<Task> allTasks = new ArrayList<>();
        for (ShortBlockOrbit orbit : orbits) {
            for (int[] init : BibdAbelianFinderTest.findFirstBlocks(table, mirrorMask, k, orbit.filter(), orbit.stabAuths())) {
                allTasks.add(new Task(orbit.filter(), init));
            }
        }
        long t1 = System.nanoTime();

        List<Task> sample = new ArrayList<>(allTasks);
        Collections.shuffle(sample, new java.util.Random(42));
        if (sample.size() > sampleSize) {
            sample = sample.subList(0, sampleSize);
        }

        List<int[][]> rawDesigns = Collections.synchronizedList(new ArrayList<>());
        if (blocksNeeded == 1) {
            sample.forEach(task -> rawDesigns.add(new int[][]{task.init()}));
        } else {
            sample.parallelStream().forEach(task -> {
                int[][] design = new int[blocksNeeded][k];
                System.arraycopy(task.init(), 0, design[0], 0, k);
                State initial = State.forDesign(table, mirrorMask, task.filter(), design, k, 1);
                BibdAbelianFinderTest.calcCycles(initial, 1, 2, 1, rawDesigns::add);
            });
        }
        long t2 = System.nanoTime();

        double searchSec = (t2 - t1) / 1e9;
        double estFullSec = searchSec * allTasks.size() / sample.size();
        System.out.printf("%s (v=%d, k=%d, orbits=%d) | firstBlocks=%d (%.2fs) | sample=%d | raw=%d | search=%.2fs | estFull=%.1fs (%.1f min)%n",
                group.name(), v, k, orbits.size(),
                allTasks.size(), (t1 - t0) / 1e9,
                sample.size(), rawDesigns.size(),
                searchSec, estFullSec, estFullSec / 60.0);
    }
}
