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
package org.catrobat.catroid.common;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Log;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.GdxRuntimeException;
import com.danvexteam.lunoscript_annotations.LunoClass;
import com.danvexteam.lunoscript_annotations.LunoFunction;
import com.thoughtworks.xstream.annotations.XStreamAsAttribute;

import org.catrobat.catroid.common.atlas.LookAtlas;
import org.catrobat.catroid.content.bricks.Brick;
import org.catrobat.catroid.io.StorageOperations;
import org.catrobat.catroid.io.ThumbnailCache;
import org.catrobat.catroid.sensing.CollisionInformation;
import org.catrobat.catroid.utils.ImageEditing;

import java.io.File;
import java.io.IOException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

@LunoClass
public class LookData implements Cloneable, Nameable, Serializable {

	private static final long serialVersionUID = 1L;
	private static final String TAG = LookData.class.getSimpleName();

	private static final transient int THUMBNAIL_WIDTH = 150;
	private static final transient int THUMBNAIL_HEIGHT = 150;

	@XStreamAsAttribute
	private String lookId;

	@XStreamAsAttribute
	public String name;
	@XStreamAsAttribute
	public String fileName;

	protected transient File file;

	private transient String thumbnailKey;
	private transient String imageMimeType;

	protected transient Integer width;
	protected transient Integer height;

	protected transient volatile Pixmap pixmap = null;
	transient TextureRegion textureRegion = null;
	private transient TextureRegion atlasTextureRegion = null;
	private transient boolean atlasExcluded = false;
	private transient Boolean mostlyBinaryAlpha;
	private transient volatile AlphaMask alphaMask;
	private transient volatile boolean alphaMaskBuilt;

	private transient Pixmap shaderSourcePixmap = null;
	private transient Pixmap shaderResultPixmap = null;

	private transient CollisionInformation collisionInformation = null;

	private boolean valid = true;

	private boolean isWebRequest = false;

	public static final int HITBOX_MODE_PHYSICS = 0;
	public static final int HITBOX_MODE_FULL = 1;

	private List<HitboxData> hitboxes = null;

	private int hitboxMode = HITBOX_MODE_PHYSICS;

	public LookData() {
	}

	public LookData(String name) {
		this.name = name;
		this.lookId = UUID.randomUUID().toString();
	}

	public LookData(String name, @NonNull File file) {
		this.name = name;
		this.file = file;
		fileName = file.getName();
		this.lookId = UUID.randomUUID().toString();
		LookAtlas.invalidate();
	}

	public String getLookId() {
		return lookId;
	}

	public void setLookId(String lookId) {
		this.lookId = lookId;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (o == null || getClass() != o.getClass()) return false;
		LookData lookData = (LookData) o;
		return Objects.equals(lookId, lookData.lookId);
	}

	@Override
	public int hashCode() {
		return lookId == null ? 0 : lookId.hashCode();
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public boolean getIsWebRequest() {
		return isWebRequest;
	}

	public void setIsWebRequest(Boolean isWebRequest) {
		this.isWebRequest = isWebRequest;
	}

	public String getXstreamFileName() {
		if (file != null) {
			throw new IllegalStateException("This should be used only to deserialize the Object."
					+ " You should use @getFile() instead.");
		}
		return fileName;
	}

	public File getFile() {
		return file;
	}

	public synchronized void setFile(File file) {
		invalidateThumbnailBitmap();
		this.file = file;
		fileName = file.getName();
		invalidateAlphaMask();
		atlasTextureRegion = null;
		LookAtlas.invalidateLook(this);
	}

	private synchronized void invalidateAlphaMask() {
		alphaMaskBuilt = false;
		alphaMask = null;
		mostlyBinaryAlpha = null;
	}

	public void addRequiredResources(final Brick.ResourcesSet requiredResourcesSet) {
	}

	public void draw(Batch batch, float alpha) {
	}

	public synchronized void dispose() {
		invalidateAlphaMask();
		if (shaderSourcePixmap != null) {
			shaderSourcePixmap.dispose();
			shaderSourcePixmap = null;
		}
		shaderResultPixmap = null;
		if (pixmap != null) {
			pixmap.dispose();
			pixmap = null;
		}
		if (textureRegion != null) {
			if (!LookAtlas.ownsTexture(textureRegion.getTexture())) {
				textureRegion.getTexture().dispose();
			}
			textureRegion = null;
		}
		atlasTextureRegion = null;
	}

	@SuppressWarnings("MethodDoesntCallSuperMethod")
	@Override
	public LookData clone() {
		try {
			LookData copy = new LookData(name, StorageOperations.duplicateFile(file));
			if (hitboxes != null && !hitboxes.isEmpty()) {
				List<HitboxData> copiedBoxes = new ArrayList<>();
				for (HitboxData hb : hitboxes) {
					copiedBoxes.add(hb.copy());
				}
				copy.hitboxes = copiedBoxes;
			}
			copy.hitboxMode = hitboxMode;
			return copy;
		} catch (IOException e) {
			throw new RuntimeException(TAG + ": Could not copy file: " + file.getAbsolutePath());
		}
	}

	public TextureRegion getTextureRegion() {
		TextureRegion atlasRegion = atlasTextureRegion;
		if (atlasRegion == null) {
			atlasRegion = atlasExcluded ? null : LookAtlas.regionFor(this);
			atlasTextureRegion = atlasRegion;
		}
		if (atlasRegion != null) {
			return atlasRegion;
		}
		if (textureRegion == null) {
			textureRegion = new TextureRegion(new Texture(getPixmap()));
		}
		return textureRegion;
	}

	@VisibleForTesting
	public void setTextureRegion(TextureRegion textureRegion) {
		this.textureRegion = textureRegion;
		this.atlasTextureRegion = null;
		this.atlasExcluded = true;
	}

	public boolean isAtlasExcluded() {
		return atlasExcluded;
	}

	public Pixmap getPixmap() {
		Pixmap loaded = pixmap;
		return loaded != null ? loaded : loadPixmap();
	}

	public synchronized long preloadPixmap(long remainingBytes) {
		if (file == null || !valid) return 0;
		if (pixmap == null) {
			readImageBounds();
			if (!ImageEditing.canDecode(width, height) || (long) width * height * 4 > remainingBytes) return 0;
			if (loadPixmap() == null) return 0;
		}
		getAlphaMask();
		return pixmap.getPixels().capacity();
	}

	public synchronized boolean fitsAtlas(long remainingPixels) {
		if (pixmap != null || file == null) return true;
		readImageBounds();
		return width <= 0 || height <= 0 || (long) width * height <= remainingPixels;
	}

	// Stage initialization, the atlas and background preload can all request the same look.
	private synchronized Pixmap loadPixmap() {
		if (pixmap != null || file == null || Gdx.files == null) return pixmap;
		readImageBounds();
		try {
			Pixmap loaded = ImageEditing.canDecode(width, height)
					? new Pixmap(Gdx.files.absolute(file.getAbsolutePath()))
					: new Pixmap(1, 1, Pixmap.Format.Alpha);
			invalidateAlphaMask();
			pixmap = loaded;
		} catch (GdxRuntimeException error) {
			Log.e(TAG, Log.getStackTraceString(error));
			if (error.getMessage() != null && error.getMessage().startsWith("Couldn't load file:")) {
				invalidateAlphaMask();
				pixmap = new Pixmap(1, 1, Pixmap.Format.Alpha);
			}
		}
		return pixmap;
	}

	public static final class AlphaMask {
		private static final int MAX_MASK_DIMENSION = 256;
		private static final int MAX_DRAW_SPANS = 20;

		private final int imageWidth;
		private final int imageHeight;
		private final int maskWidth;
		private final int maskHeight;
		private final int minX;
		private final int minY;
		private final int maxX;
		private final int maxY;
		private final int opaqueCellCount;
		private final long[] bits;
		private final int cropMinX;
		private final int cropMinY;
		private final int cropMaxX;
		private final int cropMaxY;
		private volatile int[] drawSpans;
		private volatile boolean drawSpansBuilt;
		private volatile boolean drawSpanDenseReject;
		private long drawSpanArea;

		private AlphaMask(int imageWidth, int imageHeight, int maskWidth, int maskHeight,
				int minX, int minY, int maxX, int maxY, int opaqueCellCount, long[] bits) {
			this.imageWidth = imageWidth;
			this.imageHeight = imageHeight;
			this.maskWidth = maskWidth;
			this.maskHeight = maskHeight;
			this.minX = minX;
			this.minY = minY;
			this.maxX = maxX;
			this.maxY = maxY;
			this.opaqueCellCount = opaqueCellCount;
			this.bits = bits;
			this.cropMinX = Math.max(0, minX - 1);
			this.cropMinY = Math.max(0, minY - 1);
			this.cropMaxX = Math.min(imageWidth, maxX + 1);
			this.cropMaxY = Math.min(imageHeight, maxY + 1);
		}

		public int getImageWidth() {
			return imageWidth;
		}

		public int getImageHeight() {
			return imageHeight;
		}

		public int getMaskWidth() {
			return maskWidth;
		}

		public int getMaskHeight() {
			return maskHeight;
		}

		public int getMinX() {
			return minX;
		}

		public int getMinY() {
			return minY;
		}

		public int getMaxX() {
			return maxX;
		}

		public int getMaxY() {
			return maxY;
		}

		public int getOpaqueCellCount() {
			return opaqueCellCount;
		}

		public int getCropMinX() {
			return cropMinX;
		}

		public int getCropMinY() {
			return cropMinY;
		}

		public int getCropMaxX() {
			return cropMaxX;
		}

		public int getCropMaxY() {
			return cropMaxY;
		}

		public boolean isDrawSpanDenseReject() {
			return drawSpanDenseReject;
		}

		public void markDrawSpanDenseReject() {
			drawSpanDenseReject = true;
		}

		public boolean isEmpty() {
			return opaqueCellCount == 0;
		}

		public boolean isOpaqueCell(int cellX, int cellY) {
			if (cellX < 0 || cellY < 0 || cellX >= maskWidth || cellY >= maskHeight) {
				return false;
			}
			int index = cellY * maskWidth + cellX;
			return (bits[index >> 6] & (1L << (index & 63))) != 0L;
		}

		public boolean isOpaquePixel(int pixelX, int pixelY) {
			if (pixelX < 0 || pixelY < 0 || pixelX >= imageWidth || pixelY >= imageHeight) {
				return false;
			}
			int cellX = (int) ((long) pixelX * maskWidth / imageWidth);
			int cellY = (int) ((long) pixelY * maskHeight / imageHeight);
			return isOpaqueCell(cellX, cellY);
		}

		public boolean isOpaqueAtImagePoint(float pixelX, float pixelY) {
			if (!(pixelX >= 0f) || !(pixelY >= 0f) || pixelX >= imageWidth || pixelY >= imageHeight) {
				return false;
			}
			int cellX = (int) (pixelX * maskWidth / imageWidth);
			int cellY = (int) (pixelY * maskHeight / imageHeight);
			return isOpaqueCell(cellX, cellY);
		}

		public int[] getDrawSpans() {
			if (!drawSpansBuilt) {
				synchronized (this) {
					if (!drawSpansBuilt) {
						drawSpans = buildDrawSpans();
						drawSpansBuilt = true;
					}
				}
			}
			return drawSpans;
		}

		public long getDrawSpanArea() {
			return drawSpanArea;
		}

		private static final class SpanLeaf {
			private int x0;
			private int y0;
			private int x1;
			private int y1;
			private int gain;
			private int[] left;
			private int[] right;

			private SpanLeaf(int[] rect) {
				x0 = rect[0];
				y0 = rect[1];
				x1 = rect[2];
				y1 = rect[3];
			}
		}

		private int[] buildDrawSpans() {
			drawSpanArea = 0L;
			if (opaqueCellCount == 0 || opaqueCellCount >= maskWidth * maskHeight) {
				return null;
			}
			int[] root = trimCellRect(0, 0, maskWidth, maskHeight);
			if (root == null) {
				return null;
			}
			long rootArea = (long) (root[2] - root[0]) * (root[3] - root[1]);
			ArrayList<SpanLeaf> leaves = new ArrayList<>();
			SpanLeaf rootLeaf = new SpanLeaf(root);
			computeBestSplit(rootLeaf);
			leaves.add(rootLeaf);
			while (leaves.size() < MAX_DRAW_SPANS) {
				int bestIndex = -1;
				int bestGain = 0;
				for (int i = 0; i < leaves.size(); i++) {
					if (leaves.get(i).gain > bestGain) {
						bestGain = leaves.get(i).gain;
						bestIndex = i;
					}
				}
				if (bestIndex < 0 || (long) bestGain * 200L < rootArea) {
					break;
				}
				SpanLeaf leaf = leaves.remove(bestIndex);
				if (leaf.left != null) {
					SpanLeaf child = new SpanLeaf(leaf.left);
					computeBestSplit(child);
					leaves.add(child);
				}
				if (leaf.right != null) {
					SpanLeaf child = new SpanLeaf(leaf.right);
					computeBestSplit(child);
					leaves.add(child);
				}
			}
			if (leaves.size() < 2) {
				return null;
			}
			int[] spans = new int[leaves.size() * 4];
			long area = 0L;
			for (int i = 0; i < leaves.size(); i++) {
				SpanLeaf leaf = leaves.get(i);
				int pixelX0 = cellBoundaryX(leaf.x0);
				int pixelY0 = cellBoundaryY(leaf.y0);
				int pixelX1 = cellBoundaryX(leaf.x1);
				int pixelY1 = cellBoundaryY(leaf.y1);
				spans[i * 4] = pixelX0;
				spans[i * 4 + 1] = pixelY0;
				spans[i * 4 + 2] = pixelX1;
				spans[i * 4 + 3] = pixelY1;
				area += (long) (pixelX1 - pixelX0) * (pixelY1 - pixelY0);
			}
			long bboxArea = (long) (maxX - minX) * (maxY - minY);
			if (area >= bboxArea) {
				return null;
			}
			drawSpanArea = area;
			long cropArea = (long) (cropMaxX - cropMinX) * (cropMaxY - cropMinY);
			drawSpanDenseReject = area * 4L > cropArea * 3L;
			return spans;
		}

		private int cellBoundaryX(int cellX) {
			return (int) (((long) cellX * imageWidth + maskWidth - 1) / maskWidth);
		}

		private int cellBoundaryY(int cellY) {
			return (int) (((long) cellY * imageHeight + maskHeight - 1) / maskHeight);
		}

		private int[] trimCellRect(int x0, int y0, int x1, int y1) {
			int minCellX = x1;
			int minCellY = y1;
			int maxCellX = x0;
			int maxCellY = y0;
			for (int y = y0; y < y1; y++) {
				int rowIndex = y * maskWidth;
				for (int x = x0; x < x1; x++) {
					int index = rowIndex + x;
					if ((bits[index >> 6] & (1L << (index & 63))) != 0L) {
						if (x < minCellX) {
							minCellX = x;
						}
						if (y < minCellY) {
							minCellY = y;
						}
						if (x + 1 > maxCellX) {
							maxCellX = x + 1;
						}
						if (y + 1 > maxCellY) {
							maxCellY = y + 1;
						}
					}
				}
			}
			if (maxCellX <= minCellX || maxCellY <= minCellY) {
				return null;
			}
			return new int[]{minCellX, minCellY, maxCellX, maxCellY};
		}

		private void computeBestSplit(SpanLeaf leaf) {
			leaf.gain = 0;
			leaf.left = null;
			leaf.right = null;
			int width = leaf.x1 - leaf.x0;
			int height = leaf.y1 - leaf.y0;
			if (width < 2 && height < 2) {
				return;
			}
			int[] colMinY = new int[width];
			int[] colMaxY = new int[width];
			int[] rowMinX = new int[height];
			int[] rowMaxX = new int[height];
			for (int i = 0; i < width; i++) {
				colMinY[i] = leaf.y1;
				colMaxY[i] = leaf.y0;
			}
			for (int i = 0; i < height; i++) {
				rowMinX[i] = leaf.x1;
				rowMaxX[i] = leaf.x0;
			}
			for (int y = leaf.y0; y < leaf.y1; y++) {
				int rowIndex = y * maskWidth;
				for (int x = leaf.x0; x < leaf.x1; x++) {
					int index = rowIndex + x;
					if ((bits[index >> 6] & (1L << (index & 63))) == 0L) {
						continue;
					}
					int col = x - leaf.x0;
					int row = y - leaf.y0;
					if (y < colMinY[col]) {
						colMinY[col] = y;
					}
					if (y + 1 > colMaxY[col]) {
						colMaxY[col] = y + 1;
					}
					if (x < rowMinX[row]) {
						rowMinX[row] = x;
					}
					if (x + 1 > rowMaxX[row]) {
						rowMaxX[row] = x + 1;
					}
				}
			}
			int leafArea = width * height;
			int[] prefFirst = new int[width + 1];
			int[] prefLast = new int[width + 1];
			int[] prefMinY = new int[width + 1];
			int[] prefMaxY = new int[width + 1];
			prefFirst[0] = -1;
			prefLast[0] = -1;
			prefMinY[0] = leaf.y1;
			prefMaxY[0] = leaf.y0;
			for (int i = 0; i < width; i++) {
				prefFirst[i + 1] = prefFirst[i];
				prefLast[i + 1] = prefLast[i];
				prefMinY[i + 1] = prefMinY[i];
				prefMaxY[i + 1] = prefMaxY[i];
				if (colMaxY[i] > colMinY[i]) {
					if (prefFirst[i + 1] < 0) {
						prefFirst[i + 1] = leaf.x0 + i;
					}
					prefLast[i + 1] = leaf.x0 + i + 1;
					prefMinY[i + 1] = Math.min(prefMinY[i + 1], colMinY[i]);
					prefMaxY[i + 1] = Math.max(prefMaxY[i + 1], colMaxY[i]);
				}
			}
			int[] suffFirst = new int[width + 1];
			int[] suffLast = new int[width + 1];
			int[] suffMinY = new int[width + 1];
			int[] suffMaxY = new int[width + 1];
			suffFirst[width] = -1;
			suffLast[width] = -1;
			suffMinY[width] = leaf.y1;
			suffMaxY[width] = leaf.y0;
			for (int i = width - 1; i >= 0; i--) {
				suffFirst[i] = suffFirst[i + 1];
				suffLast[i] = suffLast[i + 1];
				suffMinY[i] = suffMinY[i + 1];
				suffMaxY[i] = suffMaxY[i + 1];
				if (colMaxY[i] > colMinY[i]) {
					suffFirst[i] = leaf.x0 + i;
					if (suffLast[i] < 0) {
						suffLast[i] = leaf.x0 + i + 1;
					}
					suffMinY[i] = Math.min(suffMinY[i], colMinY[i]);
					suffMaxY[i] = Math.max(suffMaxY[i], colMaxY[i]);
				}
			}
			for (int i = 1; i < width; i++) {
				int leftArea = prefFirst[i] < 0 ? 0
						: (prefLast[i] - prefFirst[i]) * (prefMaxY[i] - prefMinY[i]);
				int rightArea = suffFirst[i] < 0 ? 0
						: (suffLast[i] - suffFirst[i]) * (suffMaxY[i] - suffMinY[i]);
				int gain = leafArea - leftArea - rightArea;
				if (gain > leaf.gain) {
					leaf.gain = gain;
					leaf.left = prefFirst[i] < 0 ? null
							: new int[]{prefFirst[i], prefMinY[i], prefLast[i], prefMaxY[i]};
					leaf.right = suffFirst[i] < 0 ? null
							: new int[]{suffFirst[i], suffMinY[i], suffLast[i], suffMaxY[i]};
				}
			}
			int[] prefFirstRow = new int[height + 1];
			int[] prefLastRow = new int[height + 1];
			int[] prefMinX = new int[height + 1];
			int[] prefMaxX = new int[height + 1];
			prefFirstRow[0] = -1;
			prefLastRow[0] = -1;
			prefMinX[0] = leaf.x1;
			prefMaxX[0] = leaf.x0;
			for (int i = 0; i < height; i++) {
				prefFirstRow[i + 1] = prefFirstRow[i];
				prefLastRow[i + 1] = prefLastRow[i];
				prefMinX[i + 1] = prefMinX[i];
				prefMaxX[i + 1] = prefMaxX[i];
				if (rowMaxX[i] > rowMinX[i]) {
					if (prefFirstRow[i + 1] < 0) {
						prefFirstRow[i + 1] = leaf.y0 + i;
					}
					prefLastRow[i + 1] = leaf.y0 + i + 1;
					prefMinX[i + 1] = Math.min(prefMinX[i + 1], rowMinX[i]);
					prefMaxX[i + 1] = Math.max(prefMaxX[i + 1], rowMaxX[i]);
				}
			}
			int[] suffFirstRow = new int[height + 1];
			int[] suffLastRow = new int[height + 1];
			int[] suffMinX = new int[height + 1];
			int[] suffMaxX = new int[height + 1];
			suffFirstRow[height] = -1;
			suffLastRow[height] = -1;
			suffMinX[height] = leaf.x1;
			suffMaxX[height] = leaf.x0;
			for (int i = height - 1; i >= 0; i--) {
				suffFirstRow[i] = suffFirstRow[i + 1];
				suffLastRow[i] = suffLastRow[i + 1];
				suffMinX[i] = suffMinX[i + 1];
				suffMaxX[i] = suffMaxX[i + 1];
				if (rowMaxX[i] > rowMinX[i]) {
					suffFirstRow[i] = leaf.y0 + i;
					if (suffLastRow[i] < 0) {
						suffLastRow[i] = leaf.y0 + i + 1;
					}
					suffMinX[i] = Math.min(suffMinX[i], rowMinX[i]);
					suffMaxX[i] = Math.max(suffMaxX[i], rowMaxX[i]);
				}
			}
			for (int i = 1; i < height; i++) {
				int topArea = prefFirstRow[i] < 0 ? 0
						: (prefMaxX[i] - prefMinX[i]) * (prefLastRow[i] - prefFirstRow[i]);
				int bottomArea = suffFirstRow[i] < 0 ? 0
						: (suffMaxX[i] - suffMinX[i]) * (suffLastRow[i] - suffFirstRow[i]);
				int gain = leafArea - topArea - bottomArea;
				if (gain > leaf.gain) {
					leaf.gain = gain;
					leaf.left = prefFirstRow[i] < 0 ? null
							: new int[]{prefMinX[i], prefFirstRow[i], prefMaxX[i], prefLastRow[i]};
					leaf.right = suffFirstRow[i] < 0 ? null
							: new int[]{suffMinX[i], suffFirstRow[i], suffMaxX[i], suffLastRow[i]};
				}
			}
		}

	}

	public AlphaMask peekAlphaMask() {
		return alphaMaskBuilt ? alphaMask : null;
	}

	public TextureRegion peekTextureRegion() {
		TextureRegion region = atlasTextureRegion;
		return region != null ? region : textureRegion;
	}

	public AlphaMask getAlphaMask() {
		if (alphaMaskBuilt) {
			return alphaMask;
		}
		synchronized (this) {
			if (alphaMaskBuilt) {
				return alphaMask;
			}
			AlphaMask builtMask = buildAlphaMask();
			alphaMask = builtMask;
			alphaMaskBuilt = true;
			return builtMask;
		}
	}

	private AlphaMask buildAlphaMask() {
		try {
			Pixmap map = getPixmap();
			if (map == null) {
				if (mostlyBinaryAlpha == null) {
					mostlyBinaryAlpha = false;
				}
				return null;
			}
			int imageWidth = map.getWidth();
			int imageHeight = map.getHeight();
			if (imageWidth <= 0 || imageHeight <= 0) {
				if (mostlyBinaryAlpha == null) {
					mostlyBinaryAlpha = false;
				}
				return null;
			}
			int maskWidth = Math.min(imageWidth, AlphaMask.MAX_MASK_DIMENSION);
			int maskHeight = Math.min(imageHeight, AlphaMask.MAX_MASK_DIMENSION);
			long[] bits = new long[(maskWidth * maskHeight + 63) >> 6];
			Pixmap.Format format = map.getFormat();
			int stride;
			int offset;
			boolean nibbleAlpha = false;
			if (format == Pixmap.Format.RGBA8888) {
				stride = 4;
				offset = 3;
			} else if (format == Pixmap.Format.Alpha) {
				stride = 1;
				offset = 0;
			} else if (format == Pixmap.Format.LuminanceAlpha) {
				stride = 2;
				offset = 1;
			} else if (format == Pixmap.Format.RGBA4444) {
				stride = 2;
				offset = 0;
				nibbleAlpha = true;
			} else {
				if (mostlyBinaryAlpha == null) {
					mostlyBinaryAlpha = false;
				}
				return null;
			}
			long neededBytes = (long) imageWidth * imageHeight * stride;
			java.nio.ByteBuffer pixels = map.getPixels();
			if (pixels == null || neededBytes > Integer.MAX_VALUE || pixels.capacity() < neededBytes) {
				if (mostlyBinaryAlpha == null) {
					mostlyBinaryAlpha = false;
				}
				return null;
			}
			int minX = imageWidth;
			int minY = imageHeight;
			int maxX = 0;
			int maxY = 0;
			int opaqueCellCount = 0;
			boolean semiTransparent = false;
			int cellY = 0;
			int nextCellYBoundary = (int) (((long) imageHeight + maskHeight - 1) / maskHeight);
			for (int y = 0; y < imageHeight; y++) {
				while (y >= nextCellYBoundary && cellY < maskHeight - 1) {
					cellY++;
					nextCellYBoundary = (int) (((long) (cellY + 1) * imageHeight + maskHeight - 1) / maskHeight);
				}
				int rowIndex = y * imageWidth * stride + offset;
				int cellX = 0;
				int nextCellXBoundary = (int) (((long) imageWidth + maskWidth - 1) / maskWidth);
				for (int x = 0; x < imageWidth; x++) {
					while (x >= nextCellXBoundary && cellX < maskWidth - 1) {
						cellX++;
						nextCellXBoundary = (int) (((long) (cellX + 1) * imageWidth + maskWidth - 1) / maskWidth);
					}
					int raw = pixels.get(rowIndex + x * stride) & 0xFF;
					int alpha = nibbleAlpha ? (raw & 0x0F) * 17 : raw;
					if (alpha == 0) {
						continue;
					}
					if (alpha < 255) {
						semiTransparent = true;
					}
					if (x < minX) {
						minX = x;
					}
					if (x + 1 > maxX) {
						maxX = x + 1;
					}
					if (y < minY) {
						minY = y;
					}
					if (y + 1 > maxY) {
						maxY = y + 1;
					}
					int index = cellY * maskWidth + cellX;
					long bit = 1L << (index & 63);
					if ((bits[index >> 6] & bit) == 0L) {
						bits[index >> 6] |= bit;
						opaqueCellCount++;
					}
				}
			}
			if (mostlyBinaryAlpha == null) {
				mostlyBinaryAlpha = !semiTransparent;
			}
			if (opaqueCellCount == 0) {
				minX = 0;
				minY = 0;
				maxX = 0;
				maxY = 0;
			}
			return new AlphaMask(imageWidth, imageHeight, maskWidth, maskHeight,
					minX, minY, maxX, maxY, opaqueCellCount, bits);
		} catch (Exception e) {
			if (mostlyBinaryAlpha == null) {
				mostlyBinaryAlpha = false;
			}
			return null;
		}
	}

	public boolean hasMostlyBinaryAlpha() {
		if (mostlyBinaryAlpha != null) {
			return mostlyBinaryAlpha;
		}
		Pixmap map = getPixmap();
		if (map == null) {
			mostlyBinaryAlpha = false;
			return false;
		}
		int total = map.getWidth() * map.getHeight();
		if (total <= 0) {
			mostlyBinaryAlpha = false;
			return false;
		}
		Pixmap.Format format = map.getFormat();
		try {
			if (format == Pixmap.Format.RGBA8888) {
				java.nio.ByteBuffer pixels = map.getPixels();
				for (int index = 3; index < total * 4; index += 4) {
					int alpha = pixels.get(index) & 0xFF;
					if (alpha > 0 && alpha < 255) {
						mostlyBinaryAlpha = false;
						return false;
					}
				}
			} else if (format == Pixmap.Format.Alpha) {
				java.nio.ByteBuffer pixels = map.getPixels();
				for (int index = 0; index < total; index++) {
					int alpha = pixels.get(index) & 0xFF;
					if (alpha > 0 && alpha < 255) {
						mostlyBinaryAlpha = false;
						return false;
					}
				}
			} else if (format == Pixmap.Format.LuminanceAlpha) {
				java.nio.ByteBuffer pixels = map.getPixels();
				for (int index = 1; index < total * 2; index += 2) {
					int alpha = pixels.get(index) & 0xFF;
					if (alpha > 0 && alpha < 255) {
						mostlyBinaryAlpha = false;
						return false;
					}
				}
			} else if (format == Pixmap.Format.RGBA4444) {
				java.nio.ByteBuffer pixels = map.getPixels();
				for (int index = 0; index < total * 2; index += 2) {
					int alpha = (pixels.get(index) & 0x0F) * 17;
					if (alpha > 0 && alpha < 255) {
						mostlyBinaryAlpha = false;
						return false;
					}
				}
			} else {
				mostlyBinaryAlpha = false;
				return false;
			}
		} catch (Exception e) {
			mostlyBinaryAlpha = false;
			return false;
		}
		mostlyBinaryAlpha = true;
		return true;
	}

	@VisibleForTesting
	public synchronized void setPixmap(Pixmap pixmap) {
		invalidateAlphaMask();
		this.pixmap = pixmap;
	}

	public void setEffectPixmap(Pixmap effectPixmap) {
		TextureRegion oldRegion = textureRegion != null ? textureRegion : atlasTextureRegion;
		setPixmap(effectPixmap);
		if (oldRegion != null && !LookAtlas.ownsTexture(oldRegion.getTexture())
				&& oldRegion.getTexture().getWidth() == effectPixmap.getWidth()
				&& oldRegion.getTexture().getHeight() == effectPixmap.getHeight()
				&& oldRegion.getTexture().getTextureData().getFormat() == effectPixmap.getFormat()
				&& oldRegion.getTexture().getMinFilter() != Texture.TextureFilter.MipMap
				&& oldRegion.getTexture().getMinFilter() != Texture.TextureFilter.MipMapLinearLinear
				&& oldRegion.getTexture().getMinFilter() != Texture.TextureFilter.MipMapLinearNearest
				&& oldRegion.getTexture().getMinFilter() != Texture.TextureFilter.MipMapNearestLinear
				&& oldRegion.getTexture().getMinFilter() != Texture.TextureFilter.MipMapNearestNearest) {
			oldRegion.getTexture().draw(effectPixmap, 0, 0);
			oldRegion.setRegion(0, 0, effectPixmap.getWidth(), effectPixmap.getHeight());
			textureRegion = oldRegion;
			atlasTextureRegion = null;
			atlasExcluded = true;
			return;
		}
		TextureRegion newRegion = new TextureRegion(new Texture(effectPixmap));
		if (oldRegion != null) {
			newRegion.flip(oldRegion.isFlipX(), oldRegion.isFlipY());
			if (!LookAtlas.ownsTexture(oldRegion.getTexture())) {
				oldRegion.getTexture().dispose();
			}
		}
		setTextureRegion(newRegion);
	}

	public Pixmap getShaderSourcePixmap() {
		return shaderSourcePixmap;
	}

	public void setShaderSourcePixmap(Pixmap pixmap) {
		shaderSourcePixmap = pixmap;
	}

	public Pixmap getShaderResultPixmap() {
		return shaderResultPixmap;
	}

	public void setShaderResultPixmap(Pixmap pixmap) {
		shaderResultPixmap = pixmap;
	}

	public synchronized Bitmap getThumbnailBitmap() {
		if (file == null) return null;
		String key = "look:" + file.getAbsolutePath() + ":" + file.lastModified() + ":" + file.length();
		if (thumbnailKey != null && !key.equals(thumbnailKey)) {
			invalidateThumbnailBitmap();
		}
		thumbnailKey = key;
		return ThumbnailCache.SHARED.load(key, () -> ImageEditing.getScaledBitmapFromPath(file.getAbsolutePath(),
				getMeasure(), THUMBNAIL_WIDTH, THUMBNAIL_HEIGHT,
				ImageEditing.ResizeType.STAY_IN_RECTANGLE_WITH_SAME_ASPECT_RATIO, false));
	}

	public synchronized void invalidateThumbnailBitmap() {
		if (thumbnailKey != null) ThumbnailCache.SHARED.remove(thumbnailKey);
		thumbnailKey = null;
		imageMimeType = null;
		width = null;
		height = null;
	}

	private void readImageBounds() {
		if (width == null || height == null) {
			BitmapFactory.Options options = ImageEditing.readBounds(file.getAbsolutePath());
			width = options.outWidth;
			height = options.outHeight;
			imageMimeType = options.outMimeType;
		}
	}

	public synchronized int[] getMeasure() {
		readImageBounds();
		return new int[] {width, height};
	}

	public Bitmap decodeBitmap() {
		int[] dimensions = getMeasure();
		return ImageEditing.decodeSampled(file.getAbsolutePath(), dimensions[0], dimensions[1], 1);
	}

	public void clearCollisionInformation() {
		collisionInformation = null;
	}

	public CollisionInformation getCollisionInformation() {
		if (collisionInformation == null) {
			collisionInformation = new CollisionInformation(this);
		}
		return collisionInformation;
	}

	public synchronized String getImageMimeType() {
		readImageBounds();
		return imageMimeType;
	}

	public boolean isValid() {
		return valid;
	}

	public void invalidate() {
		valid = false;
	}

	public List<HitboxData> getHitboxes() {
		if (hitboxes == null) {
			hitboxes = new ArrayList<>();
		}
		return hitboxes;
	}

	public void setHitboxes(List<HitboxData> hitboxes) {
		this.hitboxes = hitboxes;
	}

	public boolean hasCustomHitboxes() {
		return hitboxes != null && !hitboxes.isEmpty();
	}

	public int getHitboxMode() {
		return hitboxMode;
	}

	public void setHitboxMode(int hitboxMode) {
		this.hitboxMode = hitboxMode;
	}

	public boolean isFullHitboxMode() {
		return hitboxMode == HITBOX_MODE_FULL;
	}
}
