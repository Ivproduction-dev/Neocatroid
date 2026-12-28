package org.catrobat.catroid.raptor;

import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;

import org.junit.Test;

import java.util.List;

import static org.catrobat.catroid.test.utils.Reflection.getPrivateField;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class PlayableAudioTest {
    @Test
    public void musicKeepsBaseVolumeAndDoesNotRestartAfterCompletion() {
        Music music = mock(Music.class);
        MusicWrapper clip = new MusicWrapper(music, 0.5f, 1f, false);
        clip.play();
        assertTrue(clip.isPlaying());
        clip.update3D(0f, 1f);
        verify(music, never()).play();
        clip.update3D(0.5f, -2f);
        verify(music).setPan(-1f, 0.25f);
        when(music.isPlaying()).thenReturn(true);
        clip.update3D(0f, 0f);
        verify(music).pause();
        when(music.isPlaying()).thenReturn(false);
        assertTrue(clip.isPlaying());
        clip.setVolume(0.25f);
        clip.set3D(false);
        clip.update3D(0.5f, 1f);
        verify(music).setPan(0f, 0.125f);
        assertFalse(clip.isPlaying());
        clip.update3D(1f, 0f);
        verify(music, times(2)).play();
    }

    @Test
    public void returningWithinRangeStartsANewStreamWithTheOriginalPitch() {
        Sound sound = mock(Sound.class);
        when(sound.loop(0.25f, 1f, 0.5f)).thenReturn(7L, 8L);
        SoundWrapper clip = new SoundWrapper(sound, 0.5f, 1f, true);
        clip.play();
        clip.setPitch(1.5f);
        clip.update3D(0f, 0f);
        clip.update3D(0.5f, 0.5f);
        clip.setPitch(1.2f);
        clip.update3D(0f, 0f);
        clip.update3D(0f, 0f);
        assertTrue(clip.isPlaying());
        clip.update3D(0.5f, 0.5f);
        clip.stop();
        clip.dispose();
        assertFalse(clip.isPlaying());
        verify(sound, times(2)).loop(0.25f, 1f, 0.5f);
        verify(sound).setPitch(7L, 1.2f);
        verify(sound).stop(7L);
        verify(sound).stop(8L);
        verify(sound, never()).dispose();
    }

    @Test
    public void defaultOneShotUsesFiveSecondsFromPlayEvenBeforeFirstAudibleFrame() {
        Sound sound = mock(Sound.class);
        when(sound.play(1f, 0.5f, 0f)).thenReturn(5L);
        SoundWrapper clip = new SoundWrapper(sound, 1f, 0.5f, false);
        clip.play();
        clip.update3D(0f, 0f, 4f);
        clip.update3D(1f, 0f, 0.5f);
        assertTrue(clip.isPlaying());
        clip.update3D(1f, 0f, 0.5f);
        assertFalse(clip.isPlaying());
        verify(sound).stop(5L);
    }

    @Test
    public void oneShotTimerIncludesInaudibleFramesAndIgnoresPitch() {
        Sound sound = mock(Sound.class);
        SoundWrapper clip = new SoundWrapper(sound, 1f, 2f, false, 1f);
        clip.play();
        clip.update3D(0f, 0f, 0.25f);
        assertTrue(clip.isPlaying());
        clip.update3D(1f, 0f, 0.25f);
        clip.setPitch(140f);
        clip.update3D(1f, 0f, 0.25f);
        assertTrue(clip.isPlaying());
        clip.update3D(1f, 0f, 0.25f);
        assertFalse(clip.isPlaying());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void sceneClearKeepsIndependentSoundsUntilShutdown() throws Exception {
        ThreeDManager engine = new ThreeDManager();
        PlayableAudio positional = mock(PlayableAudio.class);
        PlayableAudio attached = mock(PlayableAudio.class);
        when(positional.getInstanceName()).thenReturn("source");
        when(attached.getAttachedObjectId()).thenReturn("source");
        try {
            List<PlayableAudio> sounds = (List<PlayableAudio>) getPrivateField(engine, "active3DSounds");
            sounds.add(positional);
            sounds.add(attached);
            engine.clearScene();
            verify(attached).dispose();
            verify(positional, never()).dispose();
            assertTrue(sounds.contains(positional));
        } finally {
            engine.dispose();
        }
        verify(positional).dispose();
    }
}
