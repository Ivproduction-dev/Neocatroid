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

	private transient Bitmap thumbnailBitmap;

	protected transient Integer width;
	protected transient Integer height;

	protected transient Pixmap pixmap = null;
	transient TextureRegion textureRegion = null;
	private transient TextureRegion atlasTextureRegion = null;
	private transient boolean atlasExcluded = false;
	private transient Boolean mostlyBinaryAlpha;
	private transient AlphaMask alphaMask;
	private transient boolean alphaMaskBuilt;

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

	public void setFile(File file) {
		this.file = file;
		fileName = file.getName();
		invalidateAlphaMask();
		LookAtlas.invalidate();
	}

	private void invalidateAlphaMask() {
		alphaMask = null;
		alphaMaskBuilt = false;
		mostlyBinaryAlpha = null;
	}

	public void addRequiredResources(final Brick.ResourcesSet requiredResourcesSet) {
	}

	public void draw(Batch batch, float alpha) {
	}

	public void dispose() {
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
			copy.alphaMask = alphaMask;
			copy.alphaMaskBuilt = alphaMaskBuilt;
			copy.mostlyBinaryAlpha = mostlyBinaryAlpha;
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
		if (pixmap == null) {
			try {
				pixmap = new Pixmap(Gdx.files.absolute(file.getAbsolutePath()));
			} catch (GdxRuntimeException gdxRuntimeException) {
				Log.e(TAG, Log.getStackTraceString(gdxRuntimeException));
				if (gdxRuntimeException.getMessage().startsWith("Couldn't load file:")) {
					pixmap = new Pixmap(1, 1, Pixmap.Format.Alpha);
				}
			} catch (NullPointerException nullPointerException) {
				Log.e(TAG, Log.getStackTraceString(nullPointerException));
			}
		}
		return pixmap;
	}

	public static final class AlphaMask {
		private static final int MAX_MASK_DIMENSION = 256;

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
	}

	public synchronized AlphaMask getAlphaMask() {
		if (alphaMaskBuilt) {
			return alphaMask;
		}
		alphaMaskBuilt = true;
		alphaMask = buildAlphaMask();
		return alphaMask;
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
				for (int i = 0; i < bits.length; i++) {
					bits[i] = -1L;
				}
				if (mostlyBinaryAlpha == null) {
					mostlyBinaryAlpha = true;
				}
				return new AlphaMask(imageWidth, imageHeight, maskWidth, maskHeight,
						0, 0, imageWidth, imageHeight, maskWidth * maskHeight, bits);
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
			}
		} catch (Exception e) {
			mostlyBinaryAlpha = false;
			return false;
		}
		mostlyBinaryAlpha = true;
		return true;
	}

	@VisibleForTesting
	public void setPixmap(Pixmap pixmap) {
		this.pixmap = pixmap;
		invalidateAlphaMask();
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

	public Bitmap getThumbnailBitmap() {
		if (thumbnailBitmap == null && file != null) {
			thumbnailBitmap = ImageEditing.getScaledBitmapFromPath(file.getAbsolutePath(),
					THUMBNAIL_WIDTH,
					THUMBNAIL_HEIGHT,
					ImageEditing.ResizeType.STAY_IN_RECTANGLE_WITH_SAME_ASPECT_RATIO, false);
		}
		return thumbnailBitmap;
	}

	public void invalidateThumbnailBitmap() {
		thumbnailBitmap = null;
	}

	public int[] getMeasure() {
		BitmapFactory.Options options = new BitmapFactory.Options();
		options.inJustDecodeBounds = true;
		BitmapFactory.decodeFile(file.getAbsolutePath(), options);
		width = options.outWidth;
		height = options.outHeight;

		return new int[] {width, height};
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

	public String getImageMimeType() {
		String pathName = file.getAbsolutePath();
		BitmapFactory.Options options = new BitmapFactory.Options();
		options.inJustDecodeBounds = true;
		BitmapFactory.decodeFile(pathName, options);
		return options.outMimeType;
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
