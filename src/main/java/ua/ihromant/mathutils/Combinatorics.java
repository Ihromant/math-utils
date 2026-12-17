package ua.ihromant.mathutils;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Objects;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public class Combinatorics {
    public static Stream<int[]> permutations(int[] base) {
        int cnt = base.length;
        if (cnt < 2) {
            return Stream.of(base);
        }
        return Stream.iterate(base, Objects::nonNull, Combinatorics::nextPermutation);
    }

    public static int[] nextPermutation(int[] prev) {
        int[] next = prev.clone();
        int last = next.length - 2;
        while (last >= 0) {
            if (next[last] < next[last + 1]) {
                break;
            }
            last--;
        }
        if (last < 0) {
            return null;
        }

        int nextGreater = next.length - 1;
        for (int i = next.length - 1; i > last; i--) {
            if (next[i] > next[last]) {
                nextGreater = i;
                break;
            }
        }

        int temp = next[nextGreater];
        next[nextGreater] = next[last];
        next[last] = temp;

        int left = last + 1;
        int right = next.length - 1;
        while (left < right) {
            int temp1 = next[left];
            next[left++] = next[right];
            next[right--] = temp1;
        }

        return next;
    }

    public static Stream<int[]> choices(int n, int k) {
        return Stream.iterate(IntStream.range(0, k).toArray(), Objects::nonNull, prev -> nextChoice(n, prev));
    }

    public static int[] nextChoice(int cap, int[] prev) {
        int[] next = prev.clone();
        int last = next.length - 1;
        int max = cap;
        while (last >= 0) {
            if (max - next[last] != 1) {
                break;
            }
            max = next[last];
            last--;
        }
        if (last < 0) {
            return null;
        }

        max = next[last];
        int cnt = next.length - last;
        for (int i = 0; i < cnt; i++) {
            next[last + i] = max + i + 1;
        }

        return next;
    }

    public static long combinations(int n, int k) {
        if (n < 2 * k) {
            return combinations(n, n - k);
        }
        if (k == 0) {
            return 1;
        }
        long result = 1;
        for (int i = 1; i <= k; i++) {
            result = result * (n - i + 1) / i;
        }
        return result;
    }

    public static boolean admissible(int t, int v, int k) {
        for (int s = 0; s < t; s++) {
            long left = combinations(v - s, t - s);
            long right = combinations(k - s, t - s);
            if (left % right != 0) {
                return false;
            }
        }
        return true;
    }

    public static int parity(int[] arr) {
        int cnt = 0;
        for (int i = 0; i < arr.length; i++) {
            for (int j = i + 1; j < arr.length; j++) {
                if (arr[i] > arr[j]) {
                    cnt++;
                }
            }
        }
        return cnt;
    }

    public static int compareArr(int[] fst, int[] snd) {
        int len = Math.min(fst.length, snd.length);
        for (int i = 0; i < len; i++) {
            int cmp = Integer.compare(fst[i], snd[i]);
            if (cmp != 0) {
                return cmp;
            }
        }
        return Integer.compare(snd.length, fst.length);
    }

    public static <T> int compareArr(T[] fst, T[] snd, Comparator<T> comp) {
        int len = Math.min(fst.length, snd.length);
        for (int i = 0; i < len; i++) {
            int cmp = comp.compare(fst[i], snd[i]);
            if (cmp != 0) {
                return cmp;
            }
        }
        return snd.length - fst.length;
    }

    public static boolean isPrime(int val) {
        if (val < 2) {
            return false;
        }
        if (val == 2) {
            return true;
        }
        if ((val & 1) == 0) {
            return false;
        }
        for (int i = 3; (long) i * i <= val; i += 2) {
            if (val % i == 0) {
                return false;
            }
        }
        return true;
    }

    public static int[] factorize(int base) {
        if (base <= 1) {
            return new int[0];
        }
        int[] buf = new int[31];
        int cnt = 0;
        while ((base & 1) == 0) {
            buf[cnt++] = 2;
            base >>>= 1;
        }
        for (int f = 3; (long) f * f <= base; f += 2) {
            while (base % f == 0) {
                buf[cnt++] = f;
                base /= f;
            }
        }
        if (base > 1) {
            buf[cnt++] = base;
        }
        return Arrays.copyOf(buf, cnt);
    }

    public static long[] factorize(long base) {
        if (base <= 1) {
            return new long[0];
        }
        long[] buf = new long[63];
        int cnt = 0;
        while ((base & 1L) == 0) {
            buf[cnt++] = 2L;
            base >>>= 1;
        }
        for (long f = 3L; f <= base / f; f += 2L) {
            while (base % f == 0) {
                buf[cnt++] = f;
                base /= f;
            }
        }
        if (base > 1) {
            buf[cnt++] = base;
        }
        return Arrays.copyOf(buf, cnt);
    }

    public static int gcd(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return a;
    }

    public static int euler(int base) {
        if (base <= 0) {
            return 0;
        }
        int result = base;
        int n = base;
        if ((n & 1) == 0) {
            result -= result / 2;
            do {
                n >>>= 1;
            } while ((n & 1) == 0);
        }
        for (int f = 3; (long) f * f <= n; f += 2) {
            if (n % f == 0) {
                result -= result / f;
                do {
                    n /= f;
                } while (n % f == 0);
            }
        }
        if (n > 1) {
            result -= result / n;
        }
        return result;
    }

    public static int[] multipliers(int v) {
        return IntStream.range(1, v).filter(m -> gcd(m, v) == 1).toArray();
    }
}
