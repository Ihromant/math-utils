package ua.ihromant.mathutils.group;

import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public record GroupProduct(Group... base) implements Group {
    public int fromArr(int... arr) {
        int result = 0;
        for (int i = 0; i < base.length; i++) {
            result = result * base[i].order() + arr[i];
        }
        return result;
    }

    public int[] toArr(int x) {
        int[] result = new int[base.length];
        for (int i = base.length - 1; i >= 0; i--) {
            result[i] = x % base[i].order();
            x = x / base[i].order();
        }
        return result;
    }

    @Override
    public int op(int a, int b) {
        int result = 0;
        int mult = 1;
        for (int i = base.length - 1; i >= 0; i--) {
            Group g = base[i];
            int m = g.order();
            result += g.op(a % m, b % m) * mult;
            mult *= m;
            a /= m;
            b /= m;
        }
        return result;
    }

    @Override
    public int inv(int a) {
        int result = 0;
        int mult = 1;
        for (int i = base.length - 1; i >= 0; i--) {
            Group g = base[i];
            int m = g.order();
            result += g.inv(a % m) * mult;
            mult *= m;
            a /= m;
        }
        return result;
    }

    @Override
    public int order() {
        int res = 1;
        for (Group g : base) {
            res *= g.order();
        }
        return res;
    }

    @Override
    public boolean isCommutative() {
        for (Group g : base) {
            if (!g.isCommutative()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public String name() {
        return Arrays.stream(base).map(Group::name).collect(Collectors.joining("x"));
    }

    @Override
    public String elementName(int a) {
        int[] arr = toArr(a);
        return IntStream.range(0, base.length).mapToObj(i -> base[i].elementName(arr[i])).collect(Collectors.joining(", ", "(", ")"));
    }
}
