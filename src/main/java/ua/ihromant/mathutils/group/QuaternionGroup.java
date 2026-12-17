package ua.ihromant.mathutils.group;

import ua.ihromant.mathutils.NearField;

public class QuaternionGroup implements Group {
    private static final NearField[] VALUES = NearField.values();

    @Override
    public int op(int a, int b) {
        return NearField.MULTIPLICATION_TABLE[a + 1][b + 1].ordinal() - 1;
    }

    @Override
    public int inv(int a) {
        return NearField.INVERSIONS[a + 1].ordinal() - 1;
    }

    @Override
    public int order() {
        return VALUES.length - 1;
    }

    @Override
    public boolean isCommutative() {
        return false;
    }

    @Override
    public String name() {
        return "Q8";
    }

    @Override
    public String elementName(int a) {
        return VALUES[a + 1].name();
    }
}
