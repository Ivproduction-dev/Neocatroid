/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2022 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.io;

import android.content.pm.PackageManager;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Build;
import android.util.Log;

import org.catrobat.catroid.CatroidApplication;
import org.catrobat.catroid.content.MediaPlayerWithSoundDetails;
import org.catrobat.catroid.content.SoundBackup;
import org.catrobat.catroid.content.SoundFilePathWithSprite;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.stage.StageActivity;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import androidx.annotation.VisibleForTesting;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

public class SoundManager {
	public static final int MAX_MEDIA_PLAYERS = 7;

	private static final String TAG = SoundManager.class.getSimpleName();
	private static final SoundManager INSTANCE = new SoundManager();

	private final List<MediaPlayerWithSoundDetails> mediaPlayers = new ArrayList<>(MAX_MEDIA_PLAYERS);
	private long lastAllMediaPlayersInUseLogMillis;
	private long lastUnrecognizedFormatLogMillis;
	private long lastNoPreparedSoundLogMillis;
	private volatile float volume = 70.0f;
	private volatile float pan = 0.0f;
	private volatile float pitch = 1.0f;

	private final Set<SoundFilePathWithSprite> recentlyStoppedSoundfilePaths = new HashSet<>();

	private final java.util.Map<String, MediaPlayerWithSoundDetails> preparedSounds = new java.util.HashMap<>();
	private final java.util.Map<String, Float> durationCache = new java.util.HashMap<>();

	private enum PlayState { PREPARING, PLAYING, PAUSED, STOPPED, ERROR }

	private static final class PlayHandle {
		final MediaPlayerWithSoundDetails player;
		final String path;
		final Sprite sprite;
		final int startTimeMillis;
		PlayState state = PlayState.PREPARING;
		boolean prepared;
		boolean cancelled;

		PlayHandle(MediaPlayerWithSoundDetails player, String path, Sprite sprite,
				int startTimeMillis) {
			this.player = player;
			this.path = path;
			this.sprite = sprite;
			this.startTimeMillis = startTimeMillis;
		}
	}

	private final List<PlayHandle> playHandles = new ArrayList<>();
	private final java.util.Deque<PlayHandle> startQueue = new java.util.ArrayDeque<>();
	private final Set<MediaPlayerWithSoundDetails> pendingCachePlayers = new HashSet<>();
	private final Set<MediaPlayerWithSoundDetails> wantPlayCachePlayers = new HashSet<>();
	private long playGeneration;

	@VisibleForTesting
	public SoundManager() {
	}

	public static SoundManager getInstance() {
		return INSTANCE;
	}

	public synchronized void playSoundFile(String soundFilePath, Sprite sprite) {
		playSoundFileWithStartTime(soundFilePath, sprite, 0);
	}


	public synchronized void setVolumeForSound(String soundFilePath, Sprite sprite, float volume) {
		if (volume > 100.0f) {
			volume = 100.0f;
		} else if (volume < 0.0f) {
			volume = 0.0f;
		}

		for (MediaPlayerWithSoundDetails mediaPlayer : mediaPlayers) {
			if (mediaPlayer.isPlaying() &&
					mediaPlayer.getStartedBySprite() == sprite &&
					mediaPlayer.getPathToSoundFile().equals(soundFilePath)) {

				applyVolumeTo(mediaPlayer, volume);
			}
		}
	}

	public synchronized void playSoundFileWithStartTime(String soundFilePath,
			Sprite sprite, int startTimeInMilSeconds) {
		isValidAudioFormat(soundFilePath);
		if (isSoundReplayBlocked(soundFilePath, sprite)) {
			return;
		}
		stopSameSoundInSprite(soundFilePath, sprite);
		MediaPlayerWithSoundDetails mediaPlayer = getAvailableMediaPlayer();
		if (mediaPlayer != null) {
			PlayHandle handle = new PlayHandle(mediaPlayer, soundFilePath, sprite,
					startTimeInMilSeconds);
			playHandles.add(handle);
			startQueue.add(handle);
			long generation = playGeneration;
			try {
				mediaPlayer.setStartedBySprite(sprite);
				mediaPlayer.setPathToSoundFile(soundFilePath);
				mediaPlayer.setOnPreparedListener(player -> {
					synchronized (SoundManager.this) {
						if (generation != playGeneration) {
							return;
						}
						handle.prepared = true;
						tryStartQueuedSounds();
					}
				});
				mediaPlayer.setOnErrorListener((player, what, extra) -> {
					synchronized (SoundManager.this) {
						if (generation == playGeneration) {
							handle.state = PlayState.ERROR;
							playHandles.remove(handle);
							startQueue.remove(handle);
							try {
								mediaPlayer.reset();
							} catch (Exception ignored) {
							}
							tryStartQueuedSounds();
						}
					}
					return true;
				});
				mediaPlayer.setOnCompletionListener(player -> {
					synchronized (SoundManager.this) {
						if (generation == playGeneration) {
							handle.state = PlayState.STOPPED;
							playHandles.remove(handle);
						}
					}
				});
				mediaPlayer.setDataSource(soundFilePath);
				mediaPlayer.prepareAsync();
			} catch (Exception exception) {
				handle.state = PlayState.ERROR;
				playHandles.remove(handle);
				startQueue.remove(handle);
				Log.e(TAG, "Couldn't play sound file '" + soundFilePath + "'", exception);
				tryStartQueuedSounds();
			}
		}
	}

	private void tryStartQueuedSounds() {
		while (!startQueue.isEmpty()) {
			PlayHandle handle = startQueue.peek();
			if (handle.cancelled) {
				startQueue.poll();
				playHandles.remove(handle);
				handle.state = PlayState.STOPPED;
				if (handle.prepared) {
					try {
						handle.player.reset();
					} catch (Exception ignored) {
					}
				}
				continue;
			}
			if (!handle.prepared) {
				return;
			}
			startQueue.poll();
			try {
				handle.player.seekTo(handle.startTimeMillis);
				if (isPaused) {
					handle.state = PlayState.PAUSED;
					pausedMediaPlayers.add(handle.player);
				} else {
					handle.player.start();
					handle.state = PlayState.PLAYING;
				}
				applyPitchTo(handle.player);
			} catch (Exception exception) {
				handle.state = PlayState.ERROR;
				playHandles.remove(handle);
				Log.e(TAG, "Couldn't start sound file '" + handle.path + "'", exception);
			}
		}
	}

	public synchronized boolean isSoundActive(String soundFilePath, Sprite sprite) {
		for (PlayHandle handle : playHandles) {
			if (handle.sprite == sprite && handle.path.equals(soundFilePath)
					&& handle.state != PlayState.STOPPED
					&& handle.state != PlayState.ERROR && !handle.cancelled) {
				return true;
			}
		}
		return false;
	}

	public synchronized boolean isSoundPreparing(String soundFilePath, Sprite sprite) {
		for (PlayHandle handle : playHandles) {
			if (handle.sprite == sprite && handle.path.equals(soundFilePath)
					&& handle.state == PlayState.PREPARING && !handle.cancelled) {
				return true;
			}
		}
		return false;
	}

	public synchronized void stopSameSoundInSprite(String pathToSoundFile, Sprite sprite) {
		for (PlayHandle handle : new ArrayList<>(playHandles)) {
			if (handle.sprite == sprite && handle.path.equals(pathToSoundFile)) {
				if (handle.state == PlayState.PREPARING) {
					handle.cancelled = true;
					recentlyStoppedSoundfilePaths.add(new SoundFilePathWithSprite(
							handle.path, sprite));
					tryStartQueuedSounds();
				} else if (handle.state == PlayState.PAUSED) {
					handle.cancelled = true;
					handle.state = PlayState.STOPPED;
					pausedMediaPlayers.remove(handle.player);
					playHandles.remove(handle);
					try {
						handle.player.reset();
					} catch (Exception ignored) {
					}
					recentlyStoppedSoundfilePaths.add(new SoundFilePathWithSprite(
							handle.path, sprite));
				}
			}
		}
		for (MediaPlayerWithSoundDetails mediaPlayer : mediaPlayers) {
			if (mediaPlayer.isPlaying() && mediaPlayer.getStartedBySprite() == sprite
					&& mediaPlayer.getPathToSoundFile().equals(pathToSoundFile)) {
				mediaPlayer.stop();
				for (PlayHandle handle : new ArrayList<>(playHandles)) {
					if (handle.player == mediaPlayer
							&& handle.state == PlayState.PLAYING) {
						handle.state = PlayState.STOPPED;
						playHandles.remove(handle);
					}
				}
				recentlyStoppedSoundfilePaths.add(new SoundFilePathWithSprite(
						mediaPlayer.getPathToSoundFile(), sprite));
			}
		}
	}

	public synchronized Set<SoundFilePathWithSprite> getRecentlyStoppedSoundfilePaths() {
		return recentlyStoppedSoundfilePaths;
	}

	public synchronized float getDurationOfSoundFile(String pathToSoundfile) {
		java.io.File file = new java.io.File(pathToSoundfile);
		String cacheKey = pathToSoundfile + "|" + file.lastModified() + "|" + file.length();
		Float cached = durationCache.get(cacheKey);
		if (cached != null) {
			return cached;
		}
		float duration = 0f;
		android.media.MediaMetadataRetriever retriever = new android.media.MediaMetadataRetriever();
		try {
			retriever.setDataSource(pathToSoundfile);
			String value = retriever.extractMetadata(
					android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
			if (value != null) {
				duration = Float.parseFloat(value);
			}
		} catch (Exception exception) {
			Log.e(TAG, "Couldn't read duration of sound file '" + pathToSoundfile + "'", exception);
		} finally {
			try {
				retriever.release();
			} catch (Exception ignored) {
			}
		}
		if (durationCache.size() > 256) {
			durationCache.clear();
		}
		durationCache.put(cacheKey, duration);
		return duration;
	}

	private MediaPlayerWithSoundDetails getAvailableMediaPlayer() {
		for (MediaPlayerWithSoundDetails mediaPlayer : mediaPlayers) {
			if (!mediaPlayer.isPlaying() && !isPlayerBusy(mediaPlayer)) {
				mediaPlayer.reset();
				return mediaPlayer;
			}
		}

		if (mediaPlayers.size() < MAX_MEDIA_PLAYERS) {
			MediaPlayerWithSoundDetails mediaPlayer = new MediaPlayerWithSoundDetails();
			mediaPlayers.add(mediaPlayer);
			setVolume(volume);
			return mediaPlayer;
		}
		long nowMillis = System.currentTimeMillis();
		if (nowMillis - lastAllMediaPlayersInUseLogMillis >= 1000L) {
			lastAllMediaPlayersInUseLogMillis = nowMillis;
			Log.d(TAG, "All MediaPlayer instances in use");
		}
		return null;
	}

	private boolean isPlayerBusy(MediaPlayerWithSoundDetails mediaPlayer) {
		if (pausedMediaPlayers.contains(mediaPlayer)) {
			return true;
		}
		for (PlayHandle handle : playHandles) {
			if (handle.player == mediaPlayer
					&& (handle.state == PlayState.PREPARING
					|| handle.state == PlayState.PAUSED)) {
				return true;
			}
		}
		return false;
	}

	public synchronized void setVolume(float volume) {
		if (volume > 100.0f) {
			volume = 100.0f;
		} else if (volume < 0.0f) {
			volume = 0.0f;
		}

		this.volume = volume;
		for (MediaPlayer mediaPlayer : mediaPlayers) {
			applyVolumeTo(mediaPlayer);
		}
	}

	public float getVolume() {
		return this.volume;
	}

	public synchronized void setPan(float panValue) {
		if (panValue > 1.0f) {
			panValue = 1.0f;
		} else if (panValue < -1.0f) {
			panValue = -1.0f;
		}

		this.pan = panValue;
		for (MediaPlayer mediaPlayer : mediaPlayers) {
			applyVolumeTo(mediaPlayer);
		}
	}

	public float getPan() {
		return this.pan;
	}

	public synchronized void setPitch(float pitchValue) {
		if (pitchValue > 2.0f) {
			pitchValue = 2.0f;
		} else if (pitchValue < 0.5f) {
			pitchValue = 0.5f;
		}

		this.pitch = pitchValue;
		for (MediaPlayer mediaPlayer : mediaPlayers) {
			applyPitchTo(mediaPlayer);
		}
	}

	public float getPitch() {
		return this.pitch;
	}

	private void applyVolumeTo(MediaPlayer mediaPlayer) {
		applyVolumeTo(mediaPlayer, this.volume);
	}

	private void applyVolumeTo(MediaPlayer mediaPlayer, float volumePercent) {
		float vol = volumePercent * 0.01f;
		float left = vol * (1.0f - pan);
		float right = vol * (1.0f + pan);
		if (left < 0.0f) {
			left = 0.0f;
		} else if (left > 1.0f) {
			left = 1.0f;
		}
		if (right < 0.0f) {
			right = 0.0f;
		} else if (right > 1.0f) {
			right = 1.0f;
		}
		mediaPlayer.setVolume(left, right);
	}

	private void applyPitchTo(MediaPlayer mediaPlayer) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
			return;
		}
		try {
			PlaybackParams params = mediaPlayer.getPlaybackParams();
			if (params != null) {
				mediaPlayer.setPlaybackParams(params.setPitch(pitch));
			}
		} catch (Exception exception) {
			Log.d(TAG, "Couldn't set playback pitch", exception);
		}
	}

	private static final String[] VALID_AUDIO_EXTENSIONS = {
			".mp3", ".wav", ".ogg", ".m4a", ".flac", ".aac", ".wma", ".mid", ".midi", ".xmf", ".mxmf"};

	private void isValidAudioFormat(String path) {
		if (path == null) return;
		for (String extension : VALID_AUDIO_EXTENSIONS) {
			if (endsWithIgnoreCase(path, extension)) {
				return;
			}
		}
		long nowMillis = System.currentTimeMillis();
		if (nowMillis - lastUnrecognizedFormatLogMillis >= 1000L) {
			lastUnrecognizedFormatLogMillis = nowMillis;
			Log.w(TAG, "Unrecognized audio format: " + path);
		}
	}

	private static boolean endsWithIgnoreCase(String path, String extension) {
		int pathLength = path.length();
		int extensionLength = extension.length();
		if (pathLength < extensionLength) {
			return false;
		}
		int offset = pathLength - extensionLength;
		for (int i = 0; i < extensionLength; i++) {
			char pathChar = path.charAt(offset + i);
			if (pathChar >= 'A' && pathChar <= 'Z') {
				pathChar = (char) (pathChar + ('a' - 'A'));
			}
			if (pathChar != extension.charAt(i)) {
				return false;
			}
		}
		return true;
	}

	private boolean isPaused = false;
	private final Set<MediaPlayerWithSoundDetails> pausedMediaPlayers = new HashSet<>();

	public synchronized boolean isMediaPlayerPaused(MediaPlayerWithSoundDetails mediaPlayer) {
		return isPaused && pausedMediaPlayers.contains(mediaPlayer);
	}

	public synchronized boolean isPaused() {
		return isPaused;
	}

	public synchronized void clear() {
		playGeneration++;
		for (PlayHandle handle : playHandles) {
			handle.cancelled = true;
			handle.state = PlayState.STOPPED;
		}
		playHandles.clear();
		startQueue.clear();
		pendingCachePlayers.clear();
		wantPlayCachePlayers.clear();
		isPaused = false;
		pausedMediaPlayers.clear();
		for (MediaPlayerWithSoundDetails mediaPlayer : mediaPlayers) {
			mediaPlayer.reset();
			mediaPlayer.release();
		}
		mediaPlayers.clear();
		for (MediaPlayerWithSoundDetails preparedPlayer : preparedSounds.values()) {
			preparedPlayer.release();
		}
		preparedSounds.clear();

		recentlyStoppedSoundfilePaths.clear();
		mutedSoundsUntil.clear();
		mutedSoundsMinExpiryMillis = Long.MAX_VALUE;
	}

	public synchronized void pause() {
		isPaused = true;
		pausedMediaPlayers.clear();
		for (MediaPlayerWithSoundDetails mediaPlayer : mediaPlayers) {
			if (mediaPlayer.isPlaying()) {
				try {
					mediaPlayer.pause();
					pausedMediaPlayers.add(mediaPlayer);
					for (PlayHandle handle : playHandles) {
						if (handle.player == mediaPlayer
								&& handle.state == PlayState.PLAYING) {
							handle.state = PlayState.PAUSED;
						}
					}
				} catch (Exception e) {
					Log.w(TAG, "Failed to pause mediaPlayer", e);
				}
			} else if (!isPlayerBusy(mediaPlayer)) {
				mediaPlayer.reset();
			}
		}
	}

	public synchronized void resume() {
		isPaused = false;
		for (MediaPlayerWithSoundDetails mediaPlayer : pausedMediaPlayers) {
			try {
				mediaPlayer.start();
				for (PlayHandle handle : playHandles) {
					if (handle.player == mediaPlayer
							&& handle.state == PlayState.PAUSED) {
						handle.state = PlayState.PLAYING;
					}
				}
			} catch (Exception exception) {
				Log.w(TAG, "Failed to resume mediaPlayer", exception);
			}
		}
		pausedMediaPlayers.clear();
	}

	public synchronized void stopAllSounds() {
		stopAllSounds(0L);
	}

	public synchronized void stopAllSounds(long replayBlockMillis) {
		long blockedUntil = replayBlockMillis > 0
				? System.currentTimeMillis() + replayBlockMillis : 0L;
		for (PlayHandle handle : new ArrayList<>(playHandles)) {
			if (handle.state == PlayState.PREPARING
					|| handle.state == PlayState.PAUSED) {
				handle.cancelled = true;
				if (blockedUntil > 0L) {
					mutedSoundsUntil.put(new SoundFilePathWithSprite(
							handle.path, handle.sprite), blockedUntil);
				}
				if (handle.state == PlayState.PAUSED) {
					handle.state = PlayState.STOPPED;
					playHandles.remove(handle);
					try {
						handle.player.reset();
					} catch (Exception ignored) {
					}
				}
			}
		}
		tryStartQueuedSounds();
		for (MediaPlayerWithSoundDetails cachePlayer : pendingCachePlayers) {
			try {
				cachePlayer.setOnPreparedListener(null);
				cachePlayer.reset();
			} catch (Exception ignored) {
			}
		}
		pendingCachePlayers.clear();
		wantPlayCachePlayers.clear();
		for (MediaPlayerWithSoundDetails cachePlayer : preparedSounds.values()) {
			if (pausedMediaPlayers.contains(cachePlayer)) {
				try {
					cachePlayer.reset();
				} catch (Exception ignored) {
				}
			}
		}
		pausedMediaPlayers.clear();
		for (MediaPlayer mediaPlayer : mediaPlayers) {
			if (mediaPlayer.isPlaying()) {
				mediaPlayer.stop();
				if (blockedUntil > 0L && mediaPlayer instanceof MediaPlayerWithSoundDetails) {
					MediaPlayerWithSoundDetails details = (MediaPlayerWithSoundDetails) mediaPlayer;
					mutedSoundsUntil.put(new SoundFilePathWithSprite(
							details.getPathToSoundFile(), details.getStartedBySprite()), blockedUntil);
				}
			}
		}
		for (PlayHandle handle : new ArrayList<>(playHandles)) {
			if (handle.state == PlayState.PLAYING) {
				handle.state = PlayState.STOPPED;
				playHandles.remove(handle);
			}
		}
		if (blockedUntil > 0L) {
			recomputeMutedSoundsMinExpiry();
		}
	}

	private final java.util.Map<SoundFilePathWithSprite, Long> mutedSoundsUntil = new java.util.HashMap<>();
	private long mutedSoundsMinExpiryMillis = Long.MAX_VALUE;

	private void recomputeMutedSoundsMinExpiry() {
		long minExpiryMillis = Long.MAX_VALUE;
		for (Long expiryMillis : mutedSoundsUntil.values()) {
			if (expiryMillis < minExpiryMillis) {
				minExpiryMillis = expiryMillis;
			}
		}
		mutedSoundsMinExpiryMillis = minExpiryMillis;
	}

	public synchronized boolean isSoundReplayBlocked(String soundFilePath, Sprite sprite) {
		if (mutedSoundsUntil.isEmpty()) {
			return false;
		}
		long now = System.currentTimeMillis();
		if (now >= mutedSoundsMinExpiryMillis) {
			java.util.Iterator<java.util.Map.Entry<SoundFilePathWithSprite, Long>> iterator =
					mutedSoundsUntil.entrySet().iterator();
			while (iterator.hasNext()) {
				if (iterator.next().getValue() <= now) {
					iterator.remove();
				}
			}
			recomputeMutedSoundsMinExpiry();
		}
		return mutedSoundsUntil.containsKey(new SoundFilePathWithSprite(soundFilePath, sprite));
	}

	public synchronized void clearMutedSounds() {
		mutedSoundsUntil.clear();
		mutedSoundsMinExpiryMillis = Long.MAX_VALUE;
	}

	public List<SoundBackup> getPlayingSoundBackups() {
		List<SoundBackup> backupList = new ArrayList<>();
		for (MediaPlayerWithSoundDetails mediaPlayer : mediaPlayers) {
			if (mediaPlayer.isPlaying()) {
				backupList.add(new SoundBackup(mediaPlayer.getPathToSoundFile(), mediaPlayer.getStartedBySprite(), mediaPlayer.getCurrentPosition()));
			}
		}
		return backupList;
	}


	public synchronized boolean prepareSound(String cacheName, String soundFilePath, Sprite sprite) {
		isValidAudioFormat(soundFilePath);
		if (preparedSounds.containsKey(cacheName)) {
			MediaPlayerWithSoundDetails oldPlayer = preparedSounds.get(cacheName);
			if (oldPlayer != null) {
				oldPlayer.release();
			}
		}

		try {
			MediaPlayerWithSoundDetails mediaPlayer = new MediaPlayerWithSoundDetails();
			mediaPlayer.setStartedBySprite(sprite);
			mediaPlayer.setPathToSoundFile(soundFilePath);
			applyVolumeTo(mediaPlayer);
			preparedSounds.put(cacheName, mediaPlayer);
			pendingCachePlayers.add(mediaPlayer);
			long generation = playGeneration;
			mediaPlayer.setOnPreparedListener(player -> {
				synchronized (SoundManager.this) {
					pendingCachePlayers.remove(mediaPlayer);
					if (generation != playGeneration
							|| !wantPlayCachePlayers.remove(mediaPlayer)) {
						return;
					}
					try {
						mediaPlayer.seekTo(0);
						if (isPaused) {
							pausedMediaPlayers.add(mediaPlayer);
						} else {
							mediaPlayer.start();
						}
						applyPitchTo(mediaPlayer);
					} catch (Exception e) {
						Log.e(TAG, "Could not start sound from cache", e);
					}
				}
			});
			mediaPlayer.setOnErrorListener((player, what, extra) -> {
				synchronized (SoundManager.this) {
					pendingCachePlayers.remove(mediaPlayer);
					wantPlayCachePlayers.remove(mediaPlayer);
				}
				return true;
			});
			mediaPlayer.setDataSource(soundFilePath);
			mediaPlayer.prepareAsync();
			return true;
		} catch (Exception exception) {
			Log.e(TAG, "Couldn't prepare sound file '" + soundFilePath + "' for cache name '" + cacheName + "'", exception);
			return false;
		}
	}

	public synchronized boolean playSoundFromCache(String cacheName) {
		MediaPlayerWithSoundDetails mediaPlayer = preparedSounds.get(cacheName);
		if (mediaPlayer == null) {
			long nowMillis = System.currentTimeMillis();
			if (nowMillis - lastNoPreparedSoundLogMillis >= 1000L) {
				lastNoPreparedSoundLogMillis = nowMillis;
				Log.e(TAG, "No prepared sound found for cache name: " + cacheName);
			}
			return false;
		}

		if (pendingCachePlayers.contains(mediaPlayer) && !mediaPlayer.isPlaying()) {
			wantPlayCachePlayers.add(mediaPlayer);
			return true;
		}

		if (mediaPlayer.isPlaying()) {
			try {
				mediaPlayer.stop();
			} catch (Exception ignored) {
			}
			pendingCachePlayers.add(mediaPlayer);
			long generation = playGeneration;
			mediaPlayer.setOnPreparedListener(player -> {
				synchronized (SoundManager.this) {
					pendingCachePlayers.remove(mediaPlayer);
					if (generation != playGeneration) {
						return;
					}
					try {
						mediaPlayer.seekTo(0);
						if (isPaused) {
							pausedMediaPlayers.add(mediaPlayer);
						} else {
							mediaPlayer.start();
						}
						applyPitchTo(mediaPlayer);
					} catch (Exception e) {
						Log.e(TAG, "Could not start sound from cache", e);
					}
				}
			});
			try {
				mediaPlayer.prepareAsync();
			} catch (Exception e) {
				pendingCachePlayers.remove(mediaPlayer);
				Log.e(TAG, "Could not re-prepare sound from cache", e);
				return false;
			}
			return true;
		}

		mediaPlayer.seekTo(0);
		if (isPaused) {
			pausedMediaPlayers.add(mediaPlayer);
		} else {
			mediaPlayer.start();
		}
		applyPitchTo(mediaPlayer);
		return true;
	}

	public List<MediaPlayerWithSoundDetails> getMediaPlayers() {
		return mediaPlayers;
	}
}
