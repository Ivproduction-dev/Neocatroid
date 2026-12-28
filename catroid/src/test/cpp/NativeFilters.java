package org.catrobat.catroid.paintroid.tools.effects;

import java.util.Arrays;

public final class NativeFilters {
    private static native void filter(int[] pixels, int start, int width, int height, int top, int rows,
            int[] parameters, int[] tone, int[] shifts, int[] scratch);

    private static void run(int[] pixels, int[] params, int offset) {
        int[] gray = new int[256];
        for (int i = 0; i < gray.length; ++i) gray[i] = i * 0x010101;
        filter(pixels, 0, pixels.length, 1, 0, 1, params, gray, new int[]{offset}, new int[pixels.length]);
    }

    public static void main(String[] args) {
        System.load(args[0]);
        int[] params = {255, -1, 35, 1, 100, 1, -1, 0, 0, 2, -1, 0, 0, 0, 0, 0, 0, 0, 0, 2};
        int[] red = {0, 0xffff0000};
        run(red, params, 0);
        assert Arrays.equals(red, new int[]{0, 0xff4c4c4c});

        params[0] = 0;
        params[6] = 1;
        int[] stroke = {0, 0, 0, 0xff000000, 0, 0};
        run(stroke, params, 1);
        assert Arrays.equals(stroke, new int[]{0, 0xff00ffff, 0xffff00ff, 0xffffff00, 0, 0});
        params[19] = 1;
        int[] masked = {0, 0, 0xff000000, 0, 0};
        run(masked, params, 1);
        assert Arrays.equals(masked, new int[]{0, 0, 0xff000000, 0, 0});

        params[19] = 2;
        params[6] = -1;
        params[1] = 0;
        int[] grain = new int[256];
        Arrays.fill(grain, 1, 256, 0xff000000);
        run(grain, params, 0);
        assert (grain[0] >>> 24) == 70;
        assert Arrays.stream(grain, 1, 256).anyMatch(p -> (p & 255) > 30);

        params[1] = -1;
        params[10] = 0;
        params[15] = Float.floatToIntBits(0.1f);
        params[16] = Float.floatToIntBits(180f);
        int[] edge = {0, 0x80ffffff, 0xffffffff};
        run(edge, params, 0);
        assert (edge[0] >>> 24) == 180;
        assert (edge[1] >>> 24) == 218;
        assert edge[2] == 0xff4b4b4b;
    }
}
