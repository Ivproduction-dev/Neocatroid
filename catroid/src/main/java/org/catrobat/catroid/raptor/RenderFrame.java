package org.catrobat.catroid.raptor;

final class RenderFrame {
    int width;
    int height;
    private float elapsed;

    void resize(int screenWidth, int screenHeight, float scale, int aspectMode) {
        width = Math.max(1, (int) (screenWidth * scale));
        height = Math.max(1, (int) (screenHeight * scale));
        float aspect;
        switch (aspectMode) {
            case 1: aspect = 4f / 3f; break;
            case 2: aspect = 16f / 9f; break;
            case 3: aspect = 1f; break;
            default: return;
        }
        if ((int) (height * aspect) > width) {
            height = Math.max(1, (int) (width / aspect));
        } else {
            width = Math.max(1, (int) (height * aspect));
        }
    }

    boolean shouldRender(float delta, int fps, boolean hasFrame) {
        if (!hasFrame || fps <= 0) {
            elapsed = 0f;
            return true;
        }
        elapsed += delta;
        float interval = 1f / fps;
        if (elapsed < interval) return false;
        elapsed %= interval;
        return true;
    }

    static boolean needsBuffer(boolean vfx, float scale, int aspectMode, int fps) {
        return vfx || scale < 1f || aspectMode != 0 || fps > 0;
    }
}
