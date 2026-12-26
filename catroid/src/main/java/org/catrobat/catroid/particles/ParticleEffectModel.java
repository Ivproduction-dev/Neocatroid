package org.catrobat.catroid.particles;

import org.catrobat.catroid.content.EasingFunctions.EasingType;

import java.io.Serializable;

public class ParticleEffectModel implements Serializable, Cloneable {
    private static final long serialVersionUID = 1L;
    static final int MAX_PARTICLES = 300;

    public enum EmitterMode {
        GRAVITY,
        RADIUS
    }

    public String effectId = "default_particle";
    public EmitterMode mode = EmitterMode.GRAVITY;

    public int maxParticles = MAX_PARTICLES;
    public float duration = -1.0f;
    public float lifetime = 2.0f;
    public float lifetimeVariance = 0.5f;
    public float emissionRate = 50.0f;
    public float respawnDelay = 0.0f;
    public float fadeInTime = 0.1f;
    public float fadeOutTime = 0.3f;

    public float posVarX = 10.0f;
    public float posVarY = 10.0f;

    public float speed = 150.0f;
    public float speedVariance = 30.0f;
    public float angle = 90.0f;
    public float angleVariance = 15.0f;
    public float gravityX = 0.0f;
    public float gravityY = -200.0f;
    public float radialAccel = 0.0f;
    public float radialAccelVariance = 0.0f;
    public float tangentialAccel = 0.0f;
    public float tangentialAccelVariance = 0.0f;
    public float friction = 0.0f;

    public float startRadius = 100.0f;
    public float startRadiusVariance = 10.0f;
    public float endRadius = 0.0f;
    public float endRadiusVariance = 0.0f;
    public float rotatePerSecond = 180.0f;
    public float rotatePerSecondVariance = 30.0f;

    public ParticleCurve sizeCurve = defaultSizeCurve();
    public ParticleCurve spinCurve = defaultSpinCurve();

    public float startR = 1.0f, startG = 0.5f, startB = 0.1f, startA = 1.0f;
    public float startColorVariance = 0.1f;
    public float endR = 1.0f, endG = 0.0f, endB = 0.0f, endA = 0.0f;
    public float endColorVariance = 0.0f;
    public ParticleCurve alphaCurve = defaultAlphaCurve();

    public String textureFileName = "";
    public boolean isAdditive = true;
    public String targetBufferName = "";

    public ParticleEffectModel() {}

    private static ParticleCurve defaultSizeCurve() {
        return new ParticleCurve(32f, 0f, 5f, EasingType.QUAD_OUT);
    }

    private static ParticleCurve defaultSpinCurve() {
        return new ParticleCurve(0f, 360f, 45f, EasingType.LINEAR);
    }

    private static ParticleCurve defaultAlphaCurve() {
        return new ParticleCurve(1f, 0f, 0f, EasingType.QUAD_IN);
    }

    @Override
    public ParticleEffectModel clone() {
        try {
            ParticleEffectModel copy = (ParticleEffectModel) super.clone();
            copy.sizeCurve = sizeCurve == null ? defaultSizeCurve() : new ParticleCurve(sizeCurve);
            copy.spinCurve = spinCurve == null ? defaultSpinCurve() : new ParticleCurve(spinCurve);
            copy.alphaCurve = alphaCurve == null ? defaultAlphaCurve() : new ParticleCurve(alphaCurve);
            return copy;
        } catch (CloneNotSupportedException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
