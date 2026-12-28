package org.catrobat.catroid.raptor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Sound;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;

public class SoundWrapper implements PlayableAudio {
    private final Sound sound;
    private long instanceId = -1;
    private String instanceName;
    private float baseVolume;
    private final float pitch;
    private final boolean loop;
    private final float durationSeconds;
    private float elapsedSeconds;
    private boolean playing;
    private float lastGain;
    private float lastPan;

    private final Vector3 position = new Vector3();
    private String attachedToObjectId;
    private float maxDistance = 250f;
    private boolean is3D = true;

    public SoundWrapper(Sound sound, float volume, float pitch, boolean loop) {
        this(sound, volume, pitch, loop, 5f);
    }

    public SoundWrapper(Sound sound, float volume, float pitch, boolean loop, float durationSeconds) {
        this.sound = sound;
        this.baseVolume = volume;
        this.pitch = pitch;
        this.loop = loop;
        this.durationSeconds = Math.max(0.1f, durationSeconds);
    }

    @Override
    public void play() {
        stop();
        elapsedSeconds = 0f;
        playing = true;
    }

    @Override
    public void stop() {
        stopStream();
        playing = false;
    }

    private void stopStream() {
        if (instanceId != -1) sound.stop(instanceId);
        instanceId = -1;
    }

    @Override public void dispose() { stop(); }
    @Override public boolean isPlaying() { return playing; }

    @Override public void setInstanceName(String name) { this.instanceName = name; }
    @Override public String getInstanceName() { return instanceName; }

    @Override public void setPosition(Vector3 pos) { this.position.set(pos); }
    @Override public Vector3 getPosition() { return position; }

    @Override public void setAttachedObjectId(String id) { this.attachedToObjectId = id; }
    @Override public String getAttachedObjectId() { return attachedToObjectId; }

    @Override
    public void update3D(float volume, float pan) {
        update3D(volume, pan, Gdx.graphics == null ? 0f : Gdx.graphics.getDeltaTime());
    }

    void update3D(float volume, float pan, float deltaSeconds) {
        if (!playing) return;
        float gain = MathUtils.clamp(volume * baseVolume, 0f, 1f);
        float stereo = is3D ? MathUtils.clamp(pan, -1f, 1f) : 0f;
        if (!loop) {
            elapsedSeconds += deltaSeconds;
            if (elapsedSeconds >= durationSeconds) {
                stop();
                return;
            }
        }
        if (gain <= 0.001f) {
            stopStream();
            return;
        }
        if (instanceId == -1) {
            instanceId = loop ? sound.loop(gain, pitch, stereo) : sound.play(gain, pitch, stereo);
        } else if (Math.abs(gain - lastGain) > 0.005f || Math.abs(stereo - lastPan) > 0.005f) {
            sound.setPan(instanceId, stereo, gain);
        } else {
            return;
        }
        lastGain = gain;
        lastPan = stereo;
    }

    @Override
    public void setVolume(float volume) {
        baseVolume = volume;
        lastGain = -1f;
    }

    @Override
    public void setPitch(float pitch) {
        if (instanceId != -1) sound.setPitch(instanceId, pitch);
    }

    @Override
    public void setBaseVolume(float volume) {
        setVolume(volume);
    }

    @Override
    public float getBaseVolume() {
        return baseVolume;
    }

    @Override
    public void setMaxDistance(float maxDistance) {
        this.maxDistance = maxDistance;
    }

    @Override
    public float getMaxDistance() {
        return this.maxDistance;
    }

    @Override
    public void set3D(boolean is3D) {
        this.is3D = is3D;
    }

    @Override
    public boolean is3D() {
        return is3D;
    }
}
