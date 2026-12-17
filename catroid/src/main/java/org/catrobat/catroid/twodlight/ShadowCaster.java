package org.catrobat.catroid.twodlight;

import java.util.Set;

public class ShadowCaster {

    public static final int DEFAULT_RAY_COUNT = 64;
    public static final int LOW_END_RAY_COUNT = 48;

    public static class ShadowFan {
        public float[] ringX;
        public float[] ringY;
        public int rayCount;
        public boolean anyHit;

        ShadowFan(float[] ringX, float[] ringY, int rayCount, boolean anyHit) {
            this.ringX = ringX;
            this.ringY = ringY;
            this.rayCount = rayCount;
            this.anyHit = anyHit;
        }
    }

    private static final float[] FULL_DIR_X = new float[DEFAULT_RAY_COUNT + 1];
    private static final float[] FULL_DIR_Y = new float[DEFAULT_RAY_COUNT + 1];
    private static final float[] SPOT_DIR_X = new float[DEFAULT_RAY_COUNT + 1];
    private static final float[] SPOT_DIR_Y = new float[DEFAULT_RAY_COUNT + 1];

    static {
        float fullStartAngle = 0f;
        float fullSweepAngle = (float) (2.0 * Math.PI);
        float spotStartAngle = (float) (-Math.PI / 4.0);
        float spotSweepAngle = (float) (Math.PI / 2.0);
        for (int i = 0; i <= DEFAULT_RAY_COUNT; i++) {
            float fullAngle = fullStartAngle + (float) (i * fullSweepAngle / DEFAULT_RAY_COUNT);
            FULL_DIR_X[i] = (float) Math.cos(fullAngle);
            FULL_DIR_Y[i] = (float) Math.sin(fullAngle);
            float spotAngle = spotStartAngle + (float) (i * spotSweepAngle / DEFAULT_RAY_COUNT);
            SPOT_DIR_X[i] = (float) Math.cos(spotAngle);
            SPOT_DIR_Y[i] = (float) Math.sin(spotAngle);
        }
    }

    private final float[] outHit = new float[2];
    private final ShadowFan reusableFan = new ShadowFan(new float[1], new float[1], 0, false);

    private ShadowFan fanResult(float[] ringX, float[] ringY, int rayCount, boolean anyHit) {
        reusableFan.ringX = ringX;
        reusableFan.ringY = ringY;
        reusableFan.rayCount = rayCount;
        reusableFan.anyHit = anyHit;
        return reusableFan;
    }

    public ShadowFan computeFan(Light2D light, LightRaycaster raycaster, Set<String> noShadowSprites,
            int rayCount) {
        if (rayCount <= 0) {
            rayCount = DEFAULT_RAY_COUNT;
        }
        return computeFan(light, raycaster, noShadowSprites, rayCount,
                new float[rayCount + 1], new float[rayCount + 1]);
    }

    public ShadowFan computeFan(Light2D light, LightRaycaster raycaster, Set<String> noShadowSprites,
            int rayCount, float[] ringX, float[] ringY) {
        if (light == null) {
            return new ShadowFan(new float[1], new float[1], 0, false);
        }
        if (rayCount <= 0) {
            rayCount = DEFAULT_RAY_COUNT;
        }
        float centerX = light.getX();
        float centerY = light.getY();
        float radius = light.getRadius();
        int type = light.getLightType();

        float startAngle = 0f;
        float sweepAngle = (float) (2.0 * Math.PI);
        if (type == Light2D.TYPE_SPOTLIGHT) {
            startAngle = (float) (-Math.PI / 4.0); // -45 deg
            sweepAngle = (float) (Math.PI / 2.0);  // 90 deg cone
        }

        float[] tableDirX = null;
        float[] tableDirY = null;
        if (rayCount == DEFAULT_RAY_COUNT) {
            if (type == Light2D.TYPE_SPOTLIGHT) {
                tableDirX = SPOT_DIR_X;
                tableDirY = SPOT_DIR_Y;
            } else {
                tableDirX = FULL_DIR_X;
                tableDirY = FULL_DIR_Y;
            }
        }
        boolean anyHit = false;
        if (raycaster == null || radius <= 0f) {
            fillSector(centerX, centerY, radius, startAngle, sweepAngle, ringX, ringY, rayCount,
                    tableDirX, tableDirY);
            return fanResult(ringX, ringY, rayCount, false);
        }
        for (int i = 0; i <= rayCount; i++) {
            float dirX;
            float dirY;
            if (tableDirX != null) {
                dirX = tableDirX[i];
                dirY = tableDirY[i];
            } else {
                float angle = startAngle + (float) (i * sweepAngle / rayCount);
                dirX = (float) Math.cos(angle);
                dirY = (float) Math.sin(angle);
            }
            float endX = centerX + dirX * radius;
            float endY = centerY + dirY * radius;
            float fraction = 1f;
            try {
                fraction = raycaster.castRay(centerX, centerY, endX, endY, noShadowSprites, outHit);
            } catch (Exception e) {
                fraction = 1f;
            }
            fraction = Math.max(0f, Math.min(1f, fraction));
            if (fraction < 1f) {
                anyHit = true;
                ringX[i] = outHit[0];
                ringY[i] = outHit[1];
            } else {
                ringX[i] = endX;
                ringY[i] = endY;
            }
        }
        return fanResult(ringX, ringY, rayCount, anyHit);
    }

    public ShadowFan computeFan(float centerX, float centerY, float radius,
            LightRaycaster raycaster, Set<String> noShadowSprites, int rayCount) {
        Light2D temp = new Light2D("", centerX, centerY, radius, 1f, 0xFFFFFF);
        return computeFan(temp, raycaster, noShadowSprites, rayCount);
    }

    public ShadowFan computeFan(float centerX, float centerY, float radius,
            LightRaycaster raycaster, Set<String> noShadowSprites) {
        return computeFan(centerX, centerY, radius, raycaster, noShadowSprites, DEFAULT_RAY_COUNT);
    }

    private void fillSector(float centerX, float centerY, float radius, float startAngle, float sweepAngle,
            float[] ringX, float[] ringY, int rayCount, float[] tableDirX, float[] tableDirY) {
        for (int i = 0; i <= rayCount; i++) {
            if (tableDirX != null) {
                ringX[i] = centerX + tableDirX[i] * radius;
                ringY[i] = centerY + tableDirY[i] * radius;
            } else {
                float angle = startAngle + (float) (i * sweepAngle / rayCount);
                ringX[i] = centerX + (float) Math.cos(angle) * radius;
                ringY[i] = centerY + (float) Math.sin(angle) * radius;
            }
        }
    }
}
