package org.catrobat.catroid.raptor.lod;

import java.util.Arrays;

public final class NativeLodTest {
    public static void main(String[] args) {
        float[] vertices = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0, 0.5f, 0.5f, 0, 0.501f, 0.501f, 0};
        short[] indices = {0, 1, 4, 1, 2, 5, 2, 3, 4, 3, 0, 5, 0, 4, 5};
        short[] original = indices.clone();
        short[] expected = {0, 1, 4, 1, 2, 4, 2, 3, 4, 3, 0, 4};
        for (float ratio : new float[]{0.65f, 0.35f}) {
            short[] result = NativeLODGenerator.nativeSimplifyMesh(vertices, 3, -1, indices, ratio);
            assert Arrays.equals(expected, result);
            assert Arrays.equals(original, indices);
        }
        indices[0] = -1;
        assert NativeLODGenerator.nativeSimplifyMesh(vertices, 3, -1, indices, 0.65f) == indices;
        assert NativeLODGenerator.nativeSimplifyMesh(vertices, 2, -1, original, 0.65f) == original;
    }
}
