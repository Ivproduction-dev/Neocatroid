package org.catrobat.catroid.raptor;

import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;

public class MusicWrapper implements PlayableAudio {
    private final Music music;
    private String instanceName;
    private boolean playing;
    private boolean streaming;
    private boolean disposed;

    private final Vector3 position = new Vector3();
    private String attachedToObjectId;
    private float baseVolume = 1.0f;
    private float maxDistance = 250f;
    private boolean is3D = true;

    public MusicWrapper(Music music, float volume, float pitch, boolean loop) {
        this.music = music;
        this.baseVolume = volume;
        music.setLooping(loop);
    }

    @Override public void play() { playing = !disposed; }

    @Override
    public void stop() {
        if (playing) music.stop();
        playing = false;
        streaming = false;
    }

    @Override
    public void dispose() {
        if (disposed) return;
        stop();
        music.dispose();
        disposed = true;
    }

    @Override
    public boolean isPlaying() {
        if (streaming && !music.isPlaying()) {
            streaming = false;
            playing = false;
        }
        return playing;
    }

    @Override public void setInstanceName(String name) { this.instanceName = name; }
    @Override public String getInstanceName() { return instanceName; }

    @Override public void setPosition(Vector3 pos) { this.position.set(pos); }
    @Override public Vector3 getPosition() { return position; }

    @Override public void setAttachedObjectId(String id) { this.attachedToObjectId = id; }
    @Override public String getAttachedObjectId() { return attachedToObjectId; }

    @Override
    public void update3D(float volume, float pan) {
        if (!isPlaying()) return;
        float gain = MathUtils.clamp(volume * baseVolume, 0f, 1f);
        if (is3D && gain <= 0.001f) {
            if (streaming) music.pause();
            streaming = false;
            return;
        }
        music.setPan(is3D ? MathUtils.clamp(pan, -1f, 1f) : 0f, gain);
        if (!streaming) {
            music.play();
            streaming = true;
        }
    }

    @Override
    public void setVolume(float volume) {
        setBaseVolume(volume);
    }

    @Override
    public void setPitch(float pitch) {
    }

    @Override
    public void setBaseVolume(float volume) {
        this.baseVolume = volume;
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
