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

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;
import android.widget.ImageView;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.R;
import org.catrobat.catroid.ui.animation.EditorMotion;
import org.catrobat.catroid.ui.controller.BackpackListManager;
import org.catrobat.catroid.utils.ImageEditing;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.catrobat.catroid.common.Constants.DEFAULT_IMAGE_EXTENSION;
import static org.catrobat.catroid.common.Constants.SCREENSHOT_AUTOMATIC_FILE_NAME;
import static org.catrobat.catroid.common.Constants.SCREENSHOT_MANUAL_FILE_NAME;
import static org.catrobat.catroid.common.FlavoredConstants.DEFAULT_ROOT_DIRECTORY;

public class ProjectAndSceneScreenshotLoader {

	private class ScreenshotData {
		public String projectName;
		public String sceneName;
		public boolean isBackpackScene;
		public ImageView imageView;
		public String cacheKey;

		ScreenshotData(String projectName, String sceneName, boolean isBackpackScene, ImageView imageView) {
			this.projectName = projectName;
			this.sceneName = sceneName;
			this.isBackpackScene = isBackpackScene;
			this.imageView = imageView;
		}
	}

	private static final int POOL_SIZE = 5;
	private static final int CACHE_MAX_SIZE = 25;
	private static final float LOAD_FACTOR = .75f;
	private static final int INITIAL_VALUE = 13;

	private static final Map<ImageView, String> imageViews = Collections.synchronizedMap(new WeakHashMap<>());
	private static final ExecutorService executorService = Executors.newFixedThreadPool(POOL_SIZE);
	private static final Handler main = new Handler(Looper.getMainLooper());
	private int thumbnailWidth;
	private int thumbnailHeight;

	private static int[] placeholderImages = {R.drawable.catrobat, R.drawable.elephant, R.drawable.lynx,
			R.drawable.panda, R.drawable.pingu, R.drawable.racoon};

	private Map<String, Bitmap> imageCache = Collections.synchronizedMap(new LinkedHashMap<String, Bitmap>(
			INITIAL_VALUE, LOAD_FACTOR, true) {

		private static final long serialVersionUID = 1L;

		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
			return size() > CACHE_MAX_SIZE;
		}
	});

	public ProjectAndSceneScreenshotLoader(int thumbnailWidth, int thumbnailHeight) {
		this.thumbnailWidth = thumbnailWidth;
		this.thumbnailHeight = thumbnailHeight;
	}

	public void loadAndShowScreenshot(String projectName, String sceneName, boolean isBackpackScene, ImageView
			imageView) {

		String screenShotName = screenshotCacheKey(projectName, sceneName, isBackpackScene);

		imageView.clearAnimation();
		hideLoading(imageView);
		imageViews.put(imageView, screenShotName);
		Bitmap bitmap = imageCache.get(screenShotName);
		if (bitmap != null) {
			imageView.setImageBitmap(bitmap);
		} else {
			imageView.setImageBitmap(null);
			ScreenshotData screenshotData = new ScreenshotData(projectName, sceneName, isBackpackScene, imageView);
			screenshotData.cacheKey = screenShotName;
			main.postAtTime(() -> {
				if (imageViewReused(screenshotData) || !imageView.isShown() || !(imageView.getParent() instanceof ViewGroup)) return;
				ViewGroup parent = (ViewGroup) imageView.getParent();
				ViewStub stub = parent.findViewById(R.id.thumbnail_loading_stub);
				View indicator = stub == null ? parent.findViewById(R.id.thumbnail_loading) : stub.inflate();
				if (indicator != null) indicator.setVisibility(View.VISIBLE);
			}, screenshotData, android.os.SystemClock.uptimeMillis() + 180L);
			executorService.submit(new ScreenshotLoader(screenshotData));
		}
	}

	private void hideLoading(ImageView image) {
		if (image.getParent() instanceof ViewGroup) {
			View indicator = ((ViewGroup) image.getParent()).findViewById(R.id.thumbnail_loading);
			if (indicator != null) indicator.setVisibility(View.GONE);
		}
	}

	private String screenshotCacheKey(String projectName, String sceneName, boolean isBackpackScene) {
		String screenShotName = isBackpackScene + "/" + projectName + "/" + sceneName;
		File screenshotFile = existingScreenshotFile(projectName, sceneName, isBackpackScene);
		if (screenshotFile != null) {
			screenShotName = screenShotName.concat("@")
					.concat(String.valueOf(screenshotFile.lastModified()))
					.concat(":")
					.concat(String.valueOf(screenshotFile.length()));
		}
		return screenShotName;
	}

	private File existingScreenshotFile(String projectName, String sceneName, boolean isBackpackScene) {
		if (projectName == null && !isBackpackScene) {
			return null;
		}
		File directory;
		if (sceneName != null) {
			if (isBackpackScene) {
				directory = new File(BackpackListManager.getInstance().backpackSceneDirectory, sceneName);
			} else {
				directory = new File(new File(DEFAULT_ROOT_DIRECTORY, projectName), sceneName);
			}
		} else {
			directory = new File(DEFAULT_ROOT_DIRECTORY, projectName);
		}
		File manualScreenshotFile = new File(directory, SCREENSHOT_MANUAL_FILE_NAME);
		if (manualScreenshotFile.exists() && manualScreenshotFile.length() > 0) {
			return manualScreenshotFile;
		}
		File automaticScreenshotFile = new File(directory, SCREENSHOT_AUTOMATIC_FILE_NAME);
		return automaticScreenshotFile.exists() ? automaticScreenshotFile : null;
	}

	public File getScreenshotFile(String projectName, String sceneName, boolean isBackpackScene) {
		ScreenshotData screenshotData = new ScreenshotData(projectName, sceneName, isBackpackScene, null);
		ScreenshotLoader screenshotLoader = new ScreenshotLoader(screenshotData);
		return screenshotLoader.getScreenshotFile();
	}

	public String getScreenshotSceneName(File projectDir) {
		FilenameFilter filter = new FilenameFilter() {

			public boolean accept(File f, String name) {
				return name.endsWith(DEFAULT_IMAGE_EXTENSION);
			}
		};
		File[] projectScreenshots = projectDir.listFiles(filter);
		if (projectScreenshots == null || projectScreenshots.length != 0) {
			return null;
		}
		List<File> screenshots = new ArrayList<>();
		for (File scene : projectDir.listFiles()) {
			File[] sceneScreenshots = scene.listFiles(filter);
			if (sceneScreenshots != null && sceneScreenshots.length > 0) {
				screenshots.addAll(Arrays.asList(sceneScreenshots));
			}
		}
		if (screenshots.isEmpty()) {
			return null;
		}
		Collections.sort(screenshots, new Comparator<File>() {
			@Override
			public int compare(File screenshot2, File screenshot1) {
				return Long.compare(screenshot1.lastModified(), screenshot2.lastModified());
			}
		});
		for (File screenshot : screenshots) {
			if (screenshot.getName().equals(SCREENSHOT_MANUAL_FILE_NAME)) {
				return screenshot.getParentFile().getName();
			}
		}
		return screenshots.get(0).getParentFile().getName();
	}

	class ScreenshotLoader implements Runnable {
		ScreenshotData projectAndSceneScreenshotData;

		ScreenshotLoader(ScreenshotData screenshotData) {
			this.projectAndSceneScreenshotData = screenshotData;
		}

		@Override
		public void run() {
			if (imageViewReused(projectAndSceneScreenshotData)) {
				main.removeCallbacksAndMessages(projectAndSceneScreenshotData);
				return;
			}
			Bitmap bitmap = null;
			try {
				File file = getScreenshotFile();
				String path = file.getAbsolutePath();
				if (file.exists() && ImageEditing.getImageDimensions(path)[0] >= 0) {
					bitmap = ImageEditing.getScaledBitmapFromPath(path, thumbnailWidth, thumbnailHeight,
							ImageEditing.ResizeType.FILL_RECTANGLE_WITH_SAME_ASPECT_RATIO, true);
					if (bitmap != null) imageCache.put(projectAndSceneScreenshotData.cacheKey, bitmap);
				}
			} catch (RuntimeException error) {
				Log.w("ScreenshotLoader", "Cannot load project thumbnail", error);
			} finally {
				main.removeCallbacksAndMessages(projectAndSceneScreenshotData);
				Bitmap loaded = bitmap;
				main.post(() -> {
					if (imageViewReused(projectAndSceneScreenshotData)) return;
					ImageView image = projectAndSceneScreenshotData.imageView;
					hideLoading(image);
					image.setImageBitmap(loaded);
					if (loaded != null && image.isShown()) EditorMotion.from(image.getContext()).revealRow(image);
				});
			}
		}

		File getScreenshotFile() {
			File manualScreenshotFile;
			File automaticScreenShotFile;
			if (projectAndSceneScreenshotData.sceneName != null) {
				if (projectAndSceneScreenshotData.isBackpackScene) {
					File sceneDir =
							new File(BackpackListManager.getInstance().backpackSceneDirectory,
							projectAndSceneScreenshotData.sceneName);
					manualScreenshotFile = new File(sceneDir, SCREENSHOT_MANUAL_FILE_NAME);
					automaticScreenShotFile = new File(sceneDir, SCREENSHOT_AUTOMATIC_FILE_NAME);
				} else {
					File sceneDir = new File(new File(DEFAULT_ROOT_DIRECTORY,
							projectAndSceneScreenshotData.projectName), projectAndSceneScreenshotData.sceneName);
					manualScreenshotFile = new File(sceneDir, SCREENSHOT_MANUAL_FILE_NAME);
					automaticScreenShotFile = new File(sceneDir, SCREENSHOT_AUTOMATIC_FILE_NAME);
				}
			} else {
				File projectDir = new File(DEFAULT_ROOT_DIRECTORY, projectAndSceneScreenshotData.projectName);
				manualScreenshotFile = new File(projectDir, SCREENSHOT_MANUAL_FILE_NAME);
				automaticScreenShotFile = new File(projectDir, SCREENSHOT_AUTOMATIC_FILE_NAME);
				if (!automaticScreenShotFile.exists() && !manualScreenshotFile.exists()) {
					int random = new Random().nextInt(placeholderImages.length);
					try {
						ResourceImporter.createImageFileFromResourcesInDirectory(ProjectManager.getInstance().getApplicationContext().getResources(),
								placeholderImages[random],
								projectDir,
								SCREENSHOT_AUTOMATIC_FILE_NAME,
								1);
					} catch (IOException e) {
						Log.e(ProjectAndSceneScreenshotLoader.class.getSimpleName(),
								"Cannot create placeholder image for project" + projectDir.getAbsolutePath(), e);
					}
					automaticScreenShotFile = new File(projectDir, SCREENSHOT_AUTOMATIC_FILE_NAME);
				}
			}

			if (manualScreenshotFile.exists() && manualScreenshotFile.length() > 0) {
				automaticScreenShotFile.delete();
				return manualScreenshotFile;
			} else {
				manualScreenshotFile.delete();
				return automaticScreenShotFile;
			}
		}
	}

	private boolean imageViewReused(ScreenshotData projectScreenshotData) {
		String tag = imageViews.get(projectScreenshotData.imageView);
		String screenshotName = projectScreenshotData.cacheKey;
		if (screenshotName == null) {
			screenshotName = screenshotCacheKey(projectScreenshotData.projectName,
					projectScreenshotData.sceneName,
					projectScreenshotData.isBackpackScene);
		}
		return (tag == null || !tag.equals(screenshotName));
	}
}
