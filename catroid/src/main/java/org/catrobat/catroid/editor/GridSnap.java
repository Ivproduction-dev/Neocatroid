package org.catrobat.catroid.editor;

final class GridSnap {
    volatile boolean enabled;
    private volatile float step = 1f;

    String stepText() {
        return new java.math.BigDecimal(Float.toString(step)).stripTrailingZeros().toPlainString();
    }

    boolean apply(String input) {
        float value;
        try {
            value = Float.parseFloat(input.trim().replace(',', '.'));
        } catch (NumberFormatException invalid) {
            return false;
        }
        if (!Float.isFinite(value) || value <= 0f) return false;
        step = value;
        enabled = true;
        return true;
    }

    float snap(float value) {
        double spacing = step;
        return (float) (Math.floor(value / spacing + 0.5) * spacing);
    }
}
