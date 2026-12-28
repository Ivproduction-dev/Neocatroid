package org.catrobat.catroid.raptor;

import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.audio.Sound;

import org.junit.Test;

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
    public void soundResumesOnlyItsOwnStreamAndDisposalStopsItOnce() {
        Sound sound = mock(Sound.class);
        when(sound.loop(0.25f, 1.5f, 0.5f)).thenReturn(7L);
        SoundWrapper clip = new SoundWrapper(sound, 0.5f, 1f, true);
        clip.play();
        clip.setPitch(1.5f);
        clip.update3D(0f, 0f);
        clip.update3D(0.5f, 0.5f);
        clip.update3D(0f, 0f);
        clip.update3D(0f, 0f);
        assertTrue(clip.isPlaying());
        clip.update3D(0.5f, 0.5f);
        clip.stop();
        clip.dispose();
        assertFalse(clip.isPlaying());
        verify(sound).loop(0.25f, 1.5f, 0.5f);
        verify(sound).pause(7L);
        verify(sound).resume(7L);
        verify(sound).stop(7L);
        verify(sound, never()).dispose();
    }

    @Test
    public void oneShotExpiresAtItsPitchAdjustedDurationEvenOutsideRange() {
        Sound sound = mock(Sound.class);
        SoundWrapper clip = new SoundWrapper(sound, 1f, 2f, false, 1f);
        clip.play();
        clip.update3D(0f, 0f, 0.25f);
        assertTrue(clip.isPlaying());
        clip.update3D(0f, 0f, 0.25f);
        assertFalse(clip.isPlaying());
    }
}
