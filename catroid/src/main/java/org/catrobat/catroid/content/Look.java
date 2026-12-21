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
package org.catrobat.catroid.content;

import android.graphics.Bitmap;
import android.graphics.Camera;
import android.graphics.Canvas;
import android.graphics.Movie;
import android.graphics.Paint;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.util.Log;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.ParticleEffect;
import com.badlogic.gdx.graphics.g2d.ParticleEmitter;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Polygon;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.EventListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.viewport.Viewport;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.danvexteam.lunoscript_annotations.LunoClass;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.common.HitboxData;
import org.catrobat.catroid.common.LookData;
import org.catrobat.catroid.common.ThreadScheduler;
import org.catrobat.catroid.common.TilemapLookData;
import org.catrobat.catroid.content.actions.ScriptSequenceAction;
import org.catrobat.catroid.content.actions.ScriptSequenceActionWithWaiter;
import org.catrobat.catroid.content.eventids.EventId;
import org.catrobat.catroid.content.tilemap.TilemapRuntime;
import org.catrobat.catroid.content.tilemap.TilemapRuntimeManager;
import org.catrobat.catroid.physics.ParticleConstants;
import org.catrobat.catroid.sensing.CollisionInformation;
import org.catrobat.catroid.utils.PerformanceTracker;
import org.catrobat.catroid.utils.TouchUtil;
import org.jetbrains.annotations.Nullable;

import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.concurrent.atomic.AtomicBoolean;

import androidx.annotation.IntDef;
import androidx.annotation.VisibleForTesting;

import static org.catrobat.catroid.physics.ParticleConstants.LIFE_HIGH_MAX_ACTIVE;
import static org.catrobat.catroid.physics.ParticleConstants.LIFE_HIGH_MAX_DEAD;
import static org.catrobat.catroid.physics.ParticleConstants.PARTICLE_SCALE;

@LunoClass
public class Look extends Image {

	@Nullable
	public Vector2 getPosition() {
		return new Vector2(getX(), getY());
	}

	@Retention(RetentionPolicy.SOURCE)
	@IntDef({ROTATION_STYLE_LEFT_RIGHT_ONLY, ROTATION_STYLE_ALL_AROUND, ROTATION_STYLE_NONE})
	public @interface RotationStyle {}
	public static final int ROTATION_STYLE_LEFT_RIGHT_ONLY = 0;
	public static final int ROTATION_STYLE_ALL_AROUND = 1;
	public static final int ROTATION_STYLE_NONE = 2;

	public static final float DEGREE_UI_OFFSET = 90.0f;
	private static final float COLOR_SCALE = 200.0f;


	private static int globalFrameTicker = 0;
	private static int currentUpdateBucket = 0;
	private static int updateBucketCounter = 0;
	private static final int UPDATE_BUCKETS = 4;
	private int myUpdateBucket = -1;
	private int lastTriggerFrame = Integer.MIN_VALUE;

	private static int lastDrawFrame = -1;
	private static Batch lastDrawBatch;
	private static Texture lastDrawTexture;
	private static float lastDrawU, lastDrawV, lastDrawU2, lastDrawV2;
	private static float lastDrawX, lastDrawY, lastDrawWidth, lastDrawHeight;
	private static float lastDrawImageX, lastDrawImageY, lastDrawImageWidth, lastDrawImageHeight;
	private static float lastDrawOriginX, lastDrawOriginY, lastDrawScaleX, lastDrawScaleY, lastDrawRotation;
	private static float lastDrawColorR, lastDrawColorG, lastDrawColorB, lastDrawColorA, lastDrawAlpha;
	private static int lastDrawBlendSrc, lastDrawBlendDst;
	private static ShaderProgram lastDrawShader;
	private static final float[] lastDrawProjection = new float[16];
	private static final float[] lastDrawTransform = new float[16];
	private static boolean lastDrawValid = false;

	private final AtomicBoolean collisionDirty = new AtomicBoolean(true);

	private boolean assumesConvexPolygons = true;
	private boolean lookVisible = true;
	private boolean simultaneousMovementXY = false;
	private int lookListIndexBeforeLookRequest = -1;
	protected LookData lookData;

	private static BrightnessContrastHueShader sharedShader;
	private static float sharedBrightness;
	private static float sharedHue;
	private static boolean sharedUniformsValid = false;
	private boolean effectShaderReady = false;
	private boolean useCustomShader = false;
	public LookData lookData2 = null;
	public Sprite sprite;
	protected float alpha = 1f;
	protected float brightness = 1f;
	protected float hue = 0f;

	protected float height = 1f;
	protected float width = 1f;
	protected Pixmap pixmap;

	private transient OrthographicCamera gameCamera;
	private transient Viewport gameViewport;
	private transient Stage uiStage;
	private int rotationMode = ROTATION_STYLE_ALL_AROUND;
	private float rotation = 90f;
	private float realRotation = rotation;
	private ThreadScheduler scheduler;
	private ParticleEffect particleEffect;

	public boolean hasParticleEffect = false;
	public boolean isAdditive = true;

	private boolean isParticleEffectPaused = false;

    public boolean drawOnlyInBuffer = false;

    public String maskBufferName = null;
    public int maskMode = 0;

    private transient List<GifFrameData> gifFrames;
    private transient int gifCurrentFrame;
    private transient float gifFrameTimer;
    private transient boolean gifPlaying;

    private transient List<TextureRegion> spritesheetFrames;
    private transient int spritesheetCurrentFrame;
    private transient float spritesheetFrameTimer;
    private transient float spritesheetSpeed;
    private transient boolean spritesheetPlaying;
    private transient TextureRegion savedSpritesheetRegion;

    private transient float cornerTLX, cornerTLY, cornerTRX, cornerTRY, cornerBRX, cornerBRY, cornerBLX, cornerBLY;
    private transient boolean hasCornerOffsets;
    private static final String CORNER_VERTEX_SHADER = "attribute vec2 a_position;\n"
            + "attribute vec2 a_texCoord0;\n"
            + "uniform mat4 u_projTrans;\n"
            + "varying vec2 v_texCoords;\n"
            + "void main() {\n"
            + "  v_texCoords = a_texCoord0;\n"
            + "  gl_Position = u_projTrans * vec4(a_position, 0.0, 1.0);\n"
            + "}";
    private static final String CORNER_FRAGMENT_SHADER = "#ifdef GL_ES\nprecision mediump float;\n#endif\n"
            + "varying vec2 v_texCoords;\n"
            + "uniform sampler2D u_texture;\n"
            + "uniform float u_alpha;\n"
            + "void main() {\n"
            + "  gl_FragColor = texture2D(u_texture, v_texCoords) * u_alpha;\n"
            + "}";

    private static class GifFrameData {
        TextureRegion textureRegion;
        float duration;

        GifFrameData(TextureRegion region, float dur) {
            this.textureRegion = region;
            this.duration = dur;
        }
    }

    private final transient float[] hitboxVertices = new float[8];
    private final transient float[] spanVertices = new float[20];
	private transient LookData.AlphaMask cachedCropMask;
	private transient boolean cachedCropFlipX;
	private transient boolean cachedCropFlipY;
	private transient float cachedCropImageWidth;
	private transient float cachedCropImageHeight;
	private transient float cachedCropOffsetX;
	private transient float cachedCropOffsetY;
	private transient float cachedCropWidth;
	private transient float cachedCropHeight;

	private void updateCropCache(LookData.AlphaMask mask, boolean flipX, boolean flipY,
			float imageWidth, float imageHeight) {
		if (cachedCropMask == mask && cachedCropFlipX == flipX && cachedCropFlipY == flipY
				&& cachedCropImageWidth == imageWidth && cachedCropImageHeight == imageHeight) {
			return;
		}
		int srcMinX = mask.getCropMinX();
		int srcMinY = mask.getCropMinY();
		int srcMaxX = mask.getCropMaxX();
		int srcMaxY = mask.getCropMaxY();
		cachedCropOffsetX = (flipX ? mask.getImageWidth() - srcMaxX : srcMinX)
				* imageWidth / mask.getImageWidth();
		cachedCropOffsetY = (flipY ? srcMinY : mask.getImageHeight() - srcMaxY)
				* imageHeight / mask.getImageHeight();
		cachedCropWidth = (srcMaxX - srcMinX) * imageWidth / mask.getImageWidth();
		cachedCropHeight = (srcMaxY - srcMinY) * imageHeight / mask.getImageHeight();
		cachedCropMask = mask;
		cachedCropFlipX = flipX;
		cachedCropFlipY = flipY;
		cachedCropImageWidth = imageWidth;
		cachedCropImageHeight = imageHeight;
	}
    private transient boolean cameraCullRectValid;
    private transient Batch cameraCullBatch;
    private transient float cameraCullMinX;
    private transient float cameraCullMinY;
    private transient float cameraCullMaxX;
    private transient float cameraCullMaxY;
    private static Batch cullCacheBatch;
    private static OrthographicCamera cullCacheCamera;
    private static Viewport cullCacheViewport;
    private static int cullCacheFrame;
    private static boolean cullCacheValid;
    private static boolean cullCacheOk;
    private static float cullCacheMinX;
    private static float cullCacheMinY;
    private static float cullCacheMaxX;
    private static float cullCacheMaxY;
    private static float cullCacheKey0;
    private static float cullCacheKey1;
    private static float cullCacheKey2;
    private static float cullCacheKey3;
    private static float cullCacheKey4;
    private static float cullCacheKey5;
    private static float cullCacheKey6;
    private static float cullCacheKey7;
    private static float cullCacheKey8;
    private static float cullCacheKey9;
    private static float cullCacheKey10;
    private static float cullCacheKey11;
    private static float cullCacheKey12;
    private static float cullCacheKey13;
    private static float cullCacheKey14;
    private static float cullCacheKey15;
    private static float cullCacheKey16;
    private static float cullCacheKey17;
    private static float cullCacheKey18;
    private static int cullCacheScreenWidth;
    private static int cullCacheScreenHeight;
    private final transient Polygon hitboxPolygon = new Polygon(hitboxVertices);
    private transient Rectangle cachedHitbox;
    private transient float cachedHitboxX;
    private transient float cachedHitboxY;
    private transient float cachedHitboxWidth;
    private transient float cachedHitboxHeight;
    private transient float cachedHitboxRotation;
    private transient Rectangle cachedOpaqueHitbox;
    private transient LookData.AlphaMask cachedOpaqueMask;
    private transient float cachedOpaqueX;
    private transient float cachedOpaqueY;
    private transient float cachedOpaqueWidth;
    private transient float cachedOpaqueHeight;
    private transient float cachedOpaqueOriginX;
    private transient float cachedOpaqueOriginY;
    private transient float cachedOpaqueScaleX;
    private transient float cachedOpaqueScaleY;
    private transient float cachedOpaqueRotation;
    private transient boolean cachedOpaqueFlipped;

    private static final Object collisionDirtyLock = new Object();
    private static ArrayList<Look> collisionDirtyQueue = new ArrayList<>();
    private static ArrayList<Look> touchingDirtyQueue = new ArrayList<>();
    private static ArrayList<Look> spareCollisionDirtyQueue;
    private static ArrayList<Look> spareTouchingDirtyQueue;
    private static boolean collisionDirtyOverflow;
    private static boolean touchingDirtyOverflow;
    private static long collisionDirtyVersion;
    private boolean collisionDirtyQueued;
    private boolean touchingDirtyQueued;

    public void markCollisionDirty() {
        synchronized (collisionDirtyLock) {
            collisionDirtyVersion++;
            if (!collisionDirtyQueued) {
                if (collisionDirtyQueue.size() > 8192) {
                    clearCollisionDirtyQueue();
                    collisionDirtyOverflow = true;
                }
                collisionDirtyQueue.add(this);
                collisionDirtyQueued = true;
            }
            if (!touchingDirtyQueued) {
                if (touchingDirtyQueue.size() > 8192) {
                    clearTouchingDirtyQueue();
                    touchingDirtyOverflow = true;
                }
                touchingDirtyQueue.add(this);
                touchingDirtyQueued = true;
            }
        }
    }

    private static void clearCollisionDirtyQueue() {
        for (int i = 0; i < collisionDirtyQueue.size(); i++) {
            collisionDirtyQueue.get(i).collisionDirtyQueued = false;
        }
        collisionDirtyQueue.clear();
    }

    private static void clearTouchingDirtyQueue() {
        for (int i = 0; i < touchingDirtyQueue.size(); i++) {
            touchingDirtyQueue.get(i).touchingDirtyQueued = false;
        }
        touchingDirtyQueue.clear();
    }

    public static long getCollisionDirtyVersion() {
        synchronized (collisionDirtyLock) {
            return collisionDirtyVersion;
        }
    }

    public static List<Look> consumeCollisionDirtyLooks() {
        synchronized (collisionDirtyLock) {
            if (collisionDirtyOverflow) {
                collisionDirtyOverflow = false;
                clearCollisionDirtyQueue();
                return null;
            }
            if (collisionDirtyQueue.isEmpty()) {
                return java.util.Collections.emptyList();
            }
            ArrayList<Look> dirty = collisionDirtyQueue;
            collisionDirtyQueue = spareCollisionDirtyQueue != null
                    ? spareCollisionDirtyQueue : new ArrayList<>();
            spareCollisionDirtyQueue = null;
            for (int i = 0; i < dirty.size(); i++) {
                dirty.get(i).collisionDirtyQueued = false;
            }
            return dirty;
        }
    }

    public static List<Look> consumeTouchingDirtyLooks() {
        synchronized (collisionDirtyLock) {
            if (touchingDirtyOverflow) {
                touchingDirtyOverflow = false;
                clearTouchingDirtyQueue();
                return null;
            }
            if (touchingDirtyQueue.isEmpty()) {
                return java.util.Collections.emptyList();
            }
            ArrayList<Look> dirty = touchingDirtyQueue;
            touchingDirtyQueue = spareTouchingDirtyQueue != null
                    ? spareTouchingDirtyQueue : new ArrayList<>();
            spareTouchingDirtyQueue = null;
            for (int i = 0; i < dirty.size(); i++) {
                dirty.get(i).touchingDirtyQueued = false;
            }
            return dirty;
        }
    }

    public static void releaseCollisionDirtyLooks(List<Look> dirty) {
        if (dirty instanceof ArrayList) {
            synchronized (collisionDirtyLock) {
                ArrayList<Look> list = (ArrayList<Look>) dirty;
                list.clear();
                if (spareCollisionDirtyQueue == null && list != collisionDirtyQueue) {
                    spareCollisionDirtyQueue = list;
                }
            }
        }
    }

    public static void releaseTouchingDirtyLooks(List<Look> dirty) {
        if (dirty instanceof ArrayList) {
            synchronized (collisionDirtyLock) {
                ArrayList<Look> list = (ArrayList<Look>) dirty;
                list.clear();
                if (spareTouchingDirtyQueue == null && list != touchingDirtyQueue) {
                    spareTouchingDirtyQueue = list;
                }
            }
        }
    }

	public Look(final Sprite sprite) {
		this.sprite = sprite;
		myUpdateBucket = Math.floorMod(++updateBucketCounter, UPDATE_BUCKETS);
		scheduler = new ThreadScheduler(this);
		setBounds(0f, 0f, 0f, 0f);
		setOrigin(0f, 0f);
		setScale(1f, 1f);
		setRotation(0f);
		setTouchable(Touchable.enabled);
		setAssumesConvexPolygons(false);
		addListeners();
	}

	private transient SwipeController swipeController;

	private SwipeController getSwipeController() {
		if (swipeController == null) {
			swipeController = new SwipeController(sprite);
		}
		return swipeController;
	}

	protected void addListeners() {
		this.addListener(new InputListener() {
			@Override
			public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
				if(getTouchable() == Touchable.disabled) {
					return false;
				}
				if (!isLookVisible()) {
					return false;
				}

				float stageX = event.getStageX();
				float stageY = event.getStageY();

				Polygon[] collisionPolygons = getCurrentCollisionPolygon();
				for (Polygon poly : collisionPolygons) {
					if (poly.contains(stageX, stageY)) {
						if (sprite != null && sprite.isSwipeable() && pointer == 0) {
							return getSwipeController().onTouchDown(stageX, stageY);
						}
						EventWrapper e = new EventWrapper(new EventId(EventId.TAP), false);
						sprite.look.fire(e);
						return true;
					}
				}

				setTouchable(Touchable.disabled);
				Actor target = getParent().hit(stageX, stageY, true);
				if (target != null) {
					target.fire(event);
				}
				setTouchable(Touchable.enabled);

				return false;
			}

			@Override
			public void touchDragged(InputEvent event, float x, float y, int pointer) {
				if (pointer == 0 && swipeController != null) {
					swipeController.onTouchDragged(event.getStageX(), event.getStageY());
				}
				if (sprite != null && isLookVisible()) {
					sprite.look.fire(new EventWrapper(new EventId(EventId.FINGER_MOVED_OVER_SPRITE), false));
				}
			}

			@Override
			public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
				if (pointer == 0 && swipeController != null) {
					swipeController.onTouchUp(event.getStageX(), event.getStageY());
				}
				if (sprite != null && isLookVisible()) {
					sprite.look.fire(new EventWrapper(new EventId(EventId.SPRITE_RELEASED), false));
				}
			}
		});
		this.addListener(new EventWrapperListener(this));
	}

	public void setRenderingContext(OrthographicCamera gameCamera, Viewport gameViewport, Stage uiStage) {
		if (this.gameCamera != gameCamera || this.gameViewport != gameViewport || this.uiStage != uiStage) {
			this.gameCamera = gameCamera;
			this.gameViewport = gameViewport;
			this.uiStage = uiStage;
			markCollisionDirty();
		}
	}

	@Override
	protected void setStage(Stage stage) {
		if (getStage() != stage) {
			super.setStage(stage);
			markCollisionDirty();
		}
	}

	public boolean isPinnedToCamera() {
		return getStage() != null && getStage() == uiStage;
	}

	public void setAssumesConvexPolygons(boolean convex) {
		this.assumesConvexPolygons = convex;
	}

	public boolean getAssumesConvexPolygons() {
		return assumesConvexPolygons;
	}

	public synchronized boolean isLookVisible() {
		return lookVisible;
	}

	public synchronized void setLookVisible(boolean lookVisible) {
		this.lookVisible = lookVisible;
		super.setVisible(lookVisible);
		if (lookVisible) {
			setTouchable(Touchable.enabled);
		} else {
			setTouchable(Touchable.disabled);
		}
	}

	public synchronized int getLookListIndexBeforeLookRequest() {
		return lookListIndexBeforeLookRequest;
	}

	public synchronized void setLookListIndexBeforeLookRequest(int lookListIndexBeforeLookRequest) {
		this.lookListIndexBeforeLookRequest = lookListIndexBeforeLookRequest;
	}

    public void destroy() {
        notifyAllWaiters();
        setLookVisible(false);

        for (EventListener listener : getListeners()) {
            removeListener(listener);
        }
        getActions().clear();
        scheduler = null;
        sprite = null;
        lookData = null;

        effectShaderReady = false;
        clearParticleEffect();
        stopGif();
        stopSpritesheet();

        super.remove();
    }

	@Override
	public boolean remove() {
		return super.remove();
	}

	public void copyTo(final Look destination) {
		destination.setLookVisible(this.isLookVisible());
		float[] center = centerScratch.get();
		getCenterInUserInterfaceDimensionUnit(center);
		destination.setPositionInUserInterfaceDimensionUnit(center[0], center[1]);
		destination.setSizeInUserInterfaceDimensionUnit(this.getSizeInUserInterfaceDimensionUnit());
		destination.setTransparencyInUserInterfaceDimensionUnit(this.getTransparencyInUserInterfaceDimensionUnit());
		destination.setColorInUserInterfaceDimensionUnit(this.getColorInUserInterfaceDimensionUnit());

		destination.setRotationMode(this.getRotationMode());
		destination.setMotionDirectionInUserInterfaceDimensionUnit(this.getMotionDirectionInUserInterfaceDimensionUnit());
		destination.setBrightnessInUserInterfaceDimensionUnit(this.getBrightnessInUserInterfaceDimensionUnit());
		destination.setScaleX(this.getScaleX());
		destination.setScaleY(this.getScaleY());
		destination.hasParticleEffect = hasParticleEffect;
		destination.isAdditive = isAdditive;
	}

	public boolean doTouchDown(float x, float y, int pointer) {
		if (!isLookVisible()) {
			return false;
		}

		Polygon[] polygons = getCurrentCollisionPolygon();

		this.addListener(new InputListener() {
			@Override
			public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
				if (!isLookVisible()) {
					return false;
				}

				Polygon[] collisionPolygons = getCurrentCollisionPolygon();
				for (Polygon poly : collisionPolygons) {
					if (poly.contains(event.getStageX(), event.getStageY())) {
						EventWrapper e = new EventWrapper(new EventId(EventId.TAP), false);
						sprite.look.fire(e);
						return true;
					}
				}

				setTouchable(Touchable.disabled);
				Actor target = getParent().hit(event.getStageX(), event.getStageY(), true);
				if (target != null) {
					target.fire(event);
				}
				setTouchable(Touchable.enabled);
				return false;
			}
		});
		return false;
	}

    public synchronized void createBrightnessContrastHueShader() {
        effectShaderReady = true;
        ensureSharedShader();
        sharedUniformsValid = false;
    }

    private static BrightnessContrastHueShader ensureSharedShader() {
        if (sharedShader == null) {
            sharedShader = new BrightnessContrastHueShader();
            sharedUniformsValid = false;
        }
        return sharedShader;
    }

    public static void clearEffectShader(Batch batch) {
        if (batch != null && sharedShader != null && batch.getShader() == sharedShader) {
            batch.setShader(null);
        }
    }

    public static void invalidateEffectShaderUniforms() {
        sharedUniformsValid = false;
    }

    public static void disposeSharedEffectShader() {
        if (sharedShader != null) {
            sharedShader.dispose();
            sharedShader = null;
        }
        sharedUniformsValid = false;
    }

    private boolean applyEffectShader(Batch batch) {
        ShaderProgram currentShader = batch.getShader();
        boolean foreignShader = currentShader != null && currentShader != sharedShader;
        if (currentShader != sharedShader) {
            batch.setShader(sharedShader);
        }
        if (!sharedUniformsValid || sharedBrightness != brightness || sharedHue != hue) {
            if (batch.isDrawing()) {
                batch.flush();
            }
            sharedShader.uploadBrightnessAndHue(brightness, hue);
            sharedBrightness = brightness;
            sharedHue = hue;
            sharedUniformsValid = true;
        }
        return foreignShader;
    }

	public ParticleEffect getParticleEffect() {
		if (particleEffect == null) {
			initialiseParticleEffect();
		}
		return particleEffect;
	}

	private void initialiseParticleEffect() {
		particleEffect = new ParticleEffect();
		particleEffect.load(Gdx.files.internal("particles"), Gdx.files.internal(""));
		particleEffect.start();
	}

	public void pauseParticleEffect() {
		isParticleEffectPaused = true;
	}

	public void resumeParticleEffect() {
		isParticleEffectPaused = false;
	}

	@VisibleForTesting
	public boolean isParticleEffectPaused() {
		return isParticleEffectPaused;
	}

	public void clearParticleEffect() {
		if (particleEffect != null) {
			particleEffect.dispose();
			particleEffect = null;
		}
	}

	public void setHeightV(Float value) {
		height = value;
		markCollisionDirty();
		this.setScaleY(value);
	}

	public void setWidthV(Float value) {
		width = value;
		markCollisionDirty();
		this.setScaleX(value);
	}

	public ParticleEmitter getParticleEmitter() {
		return getParticleEffect().getEmitters().first();
	}

	private void setupParticleEffects(ParticleEmitter particleEmitter) {
		particleEmitter.setPosition(
				sprite.look.getX() + sprite.look.getWidth() / 2f,
				sprite.look.getY() + sprite.look.getHeight() / 2f);

		float spriteSize = sprite.look.getSizeInUserInterfaceDimensionUnit() / 2;

		float pScale = 1;
		if (sprite.getLookList().size() == 0) {
			pScale = spriteSize / PARTICLE_SCALE;
		}

		particleEmitter.getXScale().setHigh(spriteSize);
		particleEmitter.getVelocity().setHighMin(ParticleConstants.VELOCITY_HIGH_MIN * pScale);
		particleEmitter.getVelocity().setHighMax(ParticleConstants.VELOCITY_HIGH_MAX * pScale);
		particleEmitter.getGravity().setHigh(ProjectManager.getInstance().getCurrentlyPlayingScene().getPhysicsWorld().getGravity().y);
		particleEmitter.setAdditive(isAdditive);
	}

	private void fadeInParticles() {
		ParticleEmitter particleEmitter = getParticleEmitter();
		setupParticleEffects(particleEmitter);
		particleEmitter.setContinuous(true);
		particleEmitter.getLife().setHighMax(LIFE_HIGH_MAX_ACTIVE);

		particleEffect.update(Gdx.graphics.getDeltaTime());
	}

	private void fadeOutParticles() {
		ParticleEmitter particleEmitter = getParticleEmitter();
		setupParticleEffects(particleEmitter);
		particleEmitter.setContinuous(false);
		particleEmitter.getLife().setHighMax(LIFE_HIGH_MAX_DEAD);

		particleEffect.update(Gdx.graphics.getDeltaTime());
	}

	@Override
	public synchronized void draw(Batch batch, float parentAlpha) {
		if (PerformanceTracker.enabled) {
			PerformanceTracker.drawCalls++;
		}
		boolean shouldLog = false;

		if (shouldLog) {
			Log.d("ShaderDebug", "    [Draw] >>> Drawing Look for: " + sprite.getName());
		}

        if (drawOnlyInBuffer && !org.catrobat.catroid.content.RenderTextureManager.INSTANCE.isRenderingToBuffer()) {
            lastDrawValid = false;
            return;
        }

        if (org.catrobat.catroid.fast2d.mirror.MirrorScene.suppressClassicDraw(sprite)) {
            lastDrawValid = false;
            return;
        }

		boolean particlesDead = !hasParticleEffect && particleEffect != null
				&& particleEffect.isComplete();
		if (!isParticleEffectPaused && !particlesDead) {
			if (hasParticleEffect) {
				fadeInParticles();
			} else if (particleEffect != null) {
				fadeOutParticles();
			}
		}

		if (particleEffect != null && !particlesDead) {
			if (shouldLog) Log.d("ShaderDebug", "    [Draw] Drawing particle effect.");
			lastDrawValid = false;
			clearEffectShader(batch);
			particleEffect.draw(batch);
			batch.setBlendFunction(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
		}

		if (isOutsideGameCamera(batch)) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.culledDraws++;
			}
			lastDrawValid = false;
			return;
		}

		boolean lookVisibleNow = isLookVisible();
		if (lookData instanceof TilemapLookData) {
			if (lookVisibleNow && alpha != 0.0f) {
				lastDrawValid = false;
				drawTilemap(batch, (TilemapLookData) lookData);
			}
			return;
		}

		if (hasCornerOffsets) {
			lastDrawValid = false;
			if (lookVisibleNow && alpha > 0.0f) {
				drawCornerMesh(batch);
			}
			return;
		}

		Drawable currentDrawable = getDrawable();
		if (!lookVisibleNow || currentDrawable == null) {
			if (shouldLog) {
				Log.w("ShaderDebug", "    [Draw] Look is NOT drawn. isLookVisible: " + lookVisibleNow + ", getDrawable() is null: " + (currentDrawable == null));
			}
			return;
		}

		if (shouldLog) {
			Log.d("ShaderDebug", "    [Draw] Look is visible and has drawable. Alpha: " + this.alpha);
			Log.d("ShaderDebug", "    [Draw] Batch blend func (SRC): " + batch.getBlendSrcFunc() + ", (DST): " + batch.getBlendDstFunc());
			Log.d("ShaderDebug", "    [Draw] Position (X,Y): " + getX() + "," + getY() + " | Size (W,H): " + getWidth() + "," + getHeight());
		}

		if (this.alpha <= 0.0f) {
			return;
		}

		boolean useShader = useCustomShader && effectShaderReady && ensureSharedShader().isCompiled();
		if (!useShader) {
			clearEffectShader(batch);
		}
		TextureRegion renderRegion = currentDrawable instanceof TextureRegionDrawable
				? ((TextureRegionDrawable) currentDrawable).getRegion()
				: null;
		if (!useShader && renderRegion != null && lookData != null
				&& alpha >= 1f && getColor().a >= 1f
				&& lookData.hasMostlyBinaryAlpha()) {
			if (checkAndRememberDuplicateDraw(batch, renderRegion)) {
				return;
			}
		} else {
			lastDrawValid = false;
		}
		boolean foreignShader = useShader && applyEffectShader(batch);
		if (lookVisibleNow) {
			if (!drawCropped(batch, renderRegion)) {
				if (PerformanceTracker.enabled) {
					PerformanceTracker.fullQuadDraws++;
				}
				super.draw(batch, this.alpha);
			}
		}
		if (foreignShader) {
			batch.setShader(null);
		}


		if (shouldLog) {
			Log.d("ShaderDebug", "    [Draw] <<< super.draw() called.");
		}

		Drawable drawable = currentDrawable;
		if (drawable != null) {
			if (shouldLog) {
				Log.d("ShaderDebug", "    [Draw] Drawable class: " + drawable.getClass().getSimpleName());
			}
			if (drawable instanceof TextureRegionDrawable) {
				TextureRegion region = ((TextureRegionDrawable) drawable).getRegion();
				if (shouldLog) {
					Log.d("ShaderDebug", "    [Draw] TextureRegion: " + region);
					Log.d("ShaderDebug", "    [Draw] Texture is null: " + (region.getTexture() == null));
				}
			}
		}

	}

	private boolean drawCropped(Batch batch, TextureRegion region) {
		if (region == null || lookData == null || lookData instanceof TilemapLookData
				|| gifPlaying || spritesheetPlaying || hasCornerOffsets
				|| (useCustomShader && batch.getShader() != sharedShader)
				|| batch.getBlendSrcFunc() != GL20.GL_SRC_ALPHA
				|| batch.getBlendDstFunc() != GL20.GL_ONE_MINUS_SRC_ALPHA
				|| maskBufferName != null || maskMode != 0
				|| region.getTexture() == null) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.cropRejectEarly++;
			}
			return false;
		}
		if (region != lookData.peekTextureRegion()) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.cropRejectIdentity++;
			}
			return false;
		}
		validate();
		float imageWidth = getImageWidth();
		float imageHeight = getImageHeight();
		if (!(getWidth() > 0f) || !(getHeight() > 0f)
				|| !(imageWidth > 0f) || !(imageHeight > 0f)
				|| getScaleX() == 0f || getScaleY() == 0f
				|| !Float.isFinite(getX()) || !Float.isFinite(getY())
				|| !Float.isFinite(imageWidth) || !Float.isFinite(imageHeight)
				|| !Float.isFinite(getScaleX()) || !Float.isFinite(getScaleY())
				|| !Float.isFinite(getRotation())) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.cropRejectEarly++;
			}
			return false;
		}
		LookData.AlphaMask mask = lookData.getAlphaMask();
		if (mask == null) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.cropRejectMask++;
			}
			return false;
		}
		if (region.getRegionWidth() != mask.getImageWidth()
				|| region.getRegionHeight() != mask.getImageHeight()) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.cropRejectSize++;
			}
			return false;
		}
		if (mask.isEmpty()) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.cropDraws++;
			}
			return true;
		}
		int srcMinX = mask.getCropMinX();
		int srcMinY = mask.getCropMinY();
		int srcWidth = mask.getCropMaxX() - srcMinX;
		int srcHeight = mask.getCropMaxY() - srcMinY;
		if (srcWidth <= 0 || srcHeight <= 0) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.cropRejectEarly++;
			}
			return false;
		}
		boolean flipX = region.isFlipX();
		boolean flipY = region.isFlipY();
		if (mask.isDrawSpanDenseReject()) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.spanRejectDense++;
			}
		} else if (batch instanceof SpriteBatch && drawSpans(batch, region, mask,
				imageWidth, imageHeight, srcWidth, srcHeight, flipX, flipY)) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.spanDraws++;
			}
			return true;
		}
		updateCropCache(mask, flipX, flipY, imageWidth, imageHeight);
		float offsetX = cachedCropOffsetX;
		float offsetY = cachedCropOffsetY;
		float width = cachedCropWidth;
		float height = cachedCropHeight;
		batch.setColor(getColor().r, getColor().g, getColor().b, getColor().a * alpha);
		batch.draw(region.getTexture(),
				getX() + getImageX() + offsetX,
				getY() + getImageY() + offsetY,
				getOriginX() - getImageX() - offsetX,
				getOriginY() - getImageY() - offsetY,
				width, height, getScaleX(), getScaleY(), getRotation(),
				region.getRegionX() + srcMinX,
				region.getRegionY() + srcMinY,
				srcWidth, srcHeight, flipX, flipY);
		if (PerformanceTracker.enabled) {
			PerformanceTracker.cropDraws++;
		}
		return true;
	}

	private boolean drawSpans(Batch batch, TextureRegion region, LookData.AlphaMask mask,
			float imageWidth, float imageHeight, int srcWidth, int srcHeight,
			boolean flipX, boolean flipY) {
		float displayedWidth = srcWidth * imageWidth / mask.getImageWidth()
				* Math.abs(getScaleX());
		float displayedHeight = srcHeight * imageHeight / mask.getImageHeight()
				* Math.abs(getScaleY());
		double displayedArea = (double) displayedWidth * displayedHeight;
		if (!(displayedArea >= 4096.0)) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.spanRejectArea++;
			}
			return false;
		}
		int[] spans = mask.getDrawSpans();
		if (spans == null || spans.length < 8) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.spanRejectNone++;
			}
			return false;
		}
		long bboxArea = (long) srcWidth * srcHeight;
		long spanArea = mask.getDrawSpanArea();
		if (spanArea <= 0L || spanArea * 4L > bboxArea * 3L) {
			if (spanArea > 0L) {
				mask.markDrawSpanDenseReject();
			}
			if (PerformanceTracker.enabled) {
				PerformanceTracker.spanRejectDense++;
			}
			return false;
		}
		double savedArea = displayedArea * (1.0 - (double) spanArea / (double) bboxArea);
		int spanCount = spans.length / 4;
		if (!(savedArea >= (spanCount - 1) * 1024.0)) {
			if (PerformanceTracker.enabled) {
				PerformanceTracker.spanRejectSaving++;
			}
			return false;
		}
		Texture texture = region.getTexture();
		float invTexWidth = 1f / texture.getWidth();
		float invTexHeight = 1f / texture.getHeight();
		float cos = MathUtils.cosDeg(getRotation());
		float sin = MathUtils.sinDeg(getRotation());
		boolean cullSpans = cameraCullRectValid && cameraCullBatch == batch;
		float spanImageX = 0f;
		float spanImageY = 0f;
		float spanOriginX = 0f;
		float spanOriginY = 0f;
		float spanScaleX = 0f;
		float spanScaleY = 0f;
		float spanCenterBaseX = 0f;
		float spanCenterBaseY = 0f;
		float spanPixelScaleX = 0f;
		float spanPixelScaleY = 0f;
		float absCos = 0f;
		float absSin = 0f;
		if (cullSpans) {
			spanImageX = getImageX();
			spanImageY = getImageY();
			spanOriginX = getOriginX();
			spanOriginY = getOriginY();
			spanScaleX = getScaleX();
			spanScaleY = getScaleY();
			spanCenterBaseX = getX() + spanOriginX;
			spanCenterBaseY = getY() + spanOriginY;
			spanPixelScaleX = imageWidth / mask.getImageWidth();
			spanPixelScaleY = imageHeight / mask.getImageHeight();
			absCos = Math.abs(cos);
			absSin = Math.abs(sin);
		}
		boolean colorSet = false;
		float packedColor = 0f;
		for (int i = 0; i < spans.length; i += 4) {
			int x0 = spans[i];
			int y0 = spans[i + 1];
			int x1 = spans[i + 2];
			int y1 = spans[i + 3];
			if (cullSpans) {
				float left = spanImageX + (flipX ? mask.getImageWidth() - x1 : x0) * spanPixelScaleX;
				float right = spanImageX + (flipX ? mask.getImageWidth() - x0 : x1) * spanPixelScaleX;
				float bottom = spanImageY + (flipY ? y0 : mask.getImageHeight() - y1) * spanPixelScaleY;
				float top = spanImageY + (flipY ? y1 : mask.getImageHeight() - y0) * spanPixelScaleY;
				float localCenterX = ((left + right) * 0.5f - spanOriginX) * spanScaleX;
				float localCenterY = ((bottom + top) * 0.5f - spanOriginY) * spanScaleY;
				float halfWidth = (right - left) * 0.5f * spanScaleX;
				float halfHeight = (top - bottom) * 0.5f * spanScaleY;
				float worldCenterX = spanCenterBaseX + cos * localCenterX - sin * localCenterY;
				float worldCenterY = spanCenterBaseY + sin * localCenterX + cos * localCenterY;
				float extentX = absCos * Math.abs(halfWidth) + absSin * Math.abs(halfHeight);
				float extentY = absSin * Math.abs(halfWidth) + absCos * Math.abs(halfHeight);
				if (worldCenterX + extentX < cameraCullMinX
						|| worldCenterX - extentX > cameraCullMaxX
						|| worldCenterY + extentY < cameraCullMinY
						|| worldCenterY - extentY > cameraCullMaxY) {
					continue;
				}
			}
			if (!colorSet) {
				batch.setColor(getColor().r, getColor().g, getColor().b, getColor().a * alpha);
				packedColor = batch.getPackedColor();
				colorSet = true;
			}
			int leftX = flipX ? x1 : x0;
			int rightX = flipX ? x0 : x1;
			int bottomY = flipY ? y0 : y1;
			int topY = flipY ? y1 : y0;
			setSpanVertex(0, leftX, bottomY, region, mask, imageWidth, imageHeight,
					flipX, flipY, cos, sin, packedColor, invTexWidth, invTexHeight);
			setSpanVertex(5, leftX, topY, region, mask, imageWidth, imageHeight,
					flipX, flipY, cos, sin, packedColor, invTexWidth, invTexHeight);
			setSpanVertex(10, rightX, topY, region, mask, imageWidth, imageHeight,
					flipX, flipY, cos, sin, packedColor, invTexWidth, invTexHeight);
			setSpanVertex(15, rightX, bottomY, region, mask, imageWidth, imageHeight,
					flipX, flipY, cos, sin, packedColor, invTexWidth, invTexHeight);
			batch.draw(texture, spanVertices, 0, 20);
		}
		return true;
	}

	private void setSpanVertex(int index, int pixelX, int pixelY, TextureRegion region,
			LookData.AlphaMask mask, float imageWidth, float imageHeight,
			boolean flipX, boolean flipY, float cos, float sin, float packedColor,
			float invTexWidth, float invTexHeight) {
		float offsetX = (flipX ? mask.getImageWidth() - pixelX : pixelX)
				* imageWidth / mask.getImageWidth();
		float offsetY = (flipY ? pixelY : mask.getImageHeight() - pixelY)
				* imageHeight / mask.getImageHeight();
		float localX = (getImageX() + offsetX - getOriginX()) * getScaleX();
		float localY = (getImageY() + offsetY - getOriginY()) * getScaleY();
		spanVertices[index] = getX() + getOriginX() + cos * localX - sin * localY;
		spanVertices[index + 1] = getY() + getOriginY() + sin * localX + cos * localY;
		spanVertices[index + 2] = packedColor;
		spanVertices[index + 3] = (region.getRegionX() + pixelX) * invTexWidth;
		spanVertices[index + 4] = (region.getRegionY() + pixelY) * invTexHeight;
	}

	private boolean checkAndRememberDuplicateDraw(Batch batch, TextureRegion region) {
		if (globalFrameTicker != lastDrawFrame) {
			lastDrawFrame = globalFrameTicker;
			lastDrawValid = false;
		}
		if (lastDrawBatch != batch) {
			lastDrawBatch = batch;
			lastDrawValid = false;
		}
		if (lastDrawValid && lastDrawTexture != null
				&& lastDrawX == getX()
				&& lastDrawY == getY()
				&& lastDrawTexture == region.getTexture()
				&& lastDrawU == region.getU()
				&& lastDrawV == region.getV()
				&& lastDrawU2 == region.getU2()
				&& lastDrawV2 == region.getV2()
				&& lastDrawWidth == getWidth()
				&& lastDrawHeight == getHeight()
				&& lastDrawImageX == getImageX()
				&& lastDrawImageY == getImageY()
				&& lastDrawImageWidth == getImageWidth()
				&& lastDrawImageHeight == getImageHeight()
				&& lastDrawOriginX == getOriginX()
				&& lastDrawOriginY == getOriginY()
				&& lastDrawScaleX == getScaleX()
				&& lastDrawScaleY == getScaleY()
				&& lastDrawRotation == getRotation()
				&& lastDrawColorR == getColor().r
				&& lastDrawColorG == getColor().g
				&& lastDrawColorB == getColor().b
				&& lastDrawColorA == getColor().a
				&& lastDrawAlpha == alpha
				&& lastDrawBlendSrc == batch.getBlendSrcFunc()
				&& lastDrawBlendDst == batch.getBlendDstFunc()
				&& lastDrawShader == batch.getShader()
				&& isDedupStateSupported(batch, region)
				&& matchesMatrix(batch.getProjectionMatrix(), lastDrawProjection)
				&& matchesMatrix(batch.getTransformMatrix(), lastDrawTransform)) {
			return true;
		}
		rememberDraw(batch, region);
		return false;
	}

	private static boolean isDedupStateSupported(Batch batch, TextureRegion region) {
		if (batch == null || region == null) {
			return false;
		}
		Texture texture = region.getTexture();
		if (texture == null) {
			return false;
		}
		if (texture.getMinFilter() != Texture.TextureFilter.Nearest
				|| texture.getMagFilter() != Texture.TextureFilter.Nearest) {
			return false;
		}
		return batch.isBlendingEnabled()
				&& batch.getBlendSrcFunc() == GL20.GL_SRC_ALPHA
				&& batch.getBlendDstFunc() == GL20.GL_ONE_MINUS_SRC_ALPHA
				&& batch.getBlendSrcFuncAlpha() == GL20.GL_SRC_ALPHA
				&& batch.getBlendDstFuncAlpha() == GL20.GL_ONE_MINUS_SRC_ALPHA;
	}

	private static boolean matchesMatrix(Matrix4 matrix, float[] snapshot) {
		return matrix != null && matrix.val != null && matrix.val.length == 16
				&& Arrays.equals(matrix.val, snapshot);
	}

	private static void rememberMatrix(Matrix4 matrix, float[] snapshot) {
		if (matrix != null && matrix.val != null && matrix.val.length == 16
				&& !Arrays.equals(matrix.val, snapshot)) {
			System.arraycopy(matrix.val, 0, snapshot, 0, 16);
		}
	}

	private void rememberDraw(Batch batch, TextureRegion region) {
		lastDrawFrame = globalFrameTicker;
		lastDrawBatch = batch;
		lastDrawTexture = region.getTexture();
		lastDrawU = region.getU();
		lastDrawV = region.getV();
		lastDrawU2 = region.getU2();
		lastDrawV2 = region.getV2();
		lastDrawX = getX();
		lastDrawY = getY();
		lastDrawWidth = getWidth();
		lastDrawHeight = getHeight();
		lastDrawImageX = getImageX();
		lastDrawImageY = getImageY();
		lastDrawImageWidth = getImageWidth();
		lastDrawImageHeight = getImageHeight();
		lastDrawOriginX = getOriginX();
		lastDrawOriginY = getOriginY();
		lastDrawScaleX = getScaleX();
		lastDrawScaleY = getScaleY();
		lastDrawRotation = getRotation();
		lastDrawColorR = getColor().r;
		lastDrawColorG = getColor().g;
		lastDrawColorB = getColor().b;
		lastDrawColorA = getColor().a;
		lastDrawAlpha = alpha;
		lastDrawBlendSrc = batch.getBlendSrcFunc();
		lastDrawBlendDst = batch.getBlendDstFunc();
		lastDrawShader = batch.getShader();
		rememberMatrix(batch.getProjectionMatrix(), lastDrawProjection);
		rememberMatrix(batch.getTransformMatrix(), lastDrawTransform);
		lastDrawValid = true;
	}

	private boolean ensureCameraCullCache(Batch batch) {
		float[] projection = batch.getProjectionMatrix().val;
		float[] transform = batch.getTransformMatrix().val;
		int screenWidth = gameViewport != null ? gameViewport.getScreenWidth() : 0;
		int screenHeight = gameViewport != null ? gameViewport.getScreenHeight() : 0;
		if (screenWidth <= 0 && Gdx.graphics != null) {
			screenWidth = Gdx.graphics.getWidth();
		}
		if (screenHeight <= 0 && Gdx.graphics != null) {
			screenHeight = Gdx.graphics.getHeight();
		}
		if (cullCacheValid && cullCacheFrame == globalFrameTicker
				&& cullCacheBatch == batch && cullCacheCamera == gameCamera
				&& cullCacheViewport == gameViewport
				&& cullCacheScreenWidth == screenWidth
				&& cullCacheScreenHeight == screenHeight
				&& projection[0] == cullCacheKey0 && projection[1] == cullCacheKey1
				&& projection[4] == cullCacheKey2 && projection[5] == cullCacheKey3
				&& projection[12] == cullCacheKey4 && projection[13] == cullCacheKey5
				&& transform[0] == cullCacheKey6 && transform[1] == cullCacheKey7
				&& transform[4] == cullCacheKey8 && transform[5] == cullCacheKey9
				&& transform[12] == cullCacheKey10 && transform[13] == cullCacheKey11
				&& gameCamera.zoom == cullCacheKey12
				&& gameCamera.viewportWidth == cullCacheKey13
				&& gameCamera.viewportHeight == cullCacheKey14
				&& gameCamera.position.x == cullCacheKey15
				&& gameCamera.position.y == cullCacheKey16
				&& gameCamera.up.x == cullCacheKey17
				&& gameCamera.up.y == cullCacheKey18) {
			return cullCacheOk;
		}
		cullCacheBatch = batch;
		cullCacheCamera = gameCamera;
		cullCacheViewport = gameViewport;
		cullCacheFrame = globalFrameTicker;
		cullCacheScreenWidth = screenWidth;
		cullCacheScreenHeight = screenHeight;
		cullCacheKey0 = projection[0];
		cullCacheKey1 = projection[1];
		cullCacheKey2 = projection[4];
		cullCacheKey3 = projection[5];
		cullCacheKey4 = projection[12];
		cullCacheKey5 = projection[13];
		cullCacheKey6 = transform[0];
		cullCacheKey7 = transform[1];
		cullCacheKey8 = transform[4];
		cullCacheKey9 = transform[5];
		cullCacheKey10 = transform[12];
		cullCacheKey11 = transform[13];
		cullCacheKey12 = gameCamera.zoom;
		cullCacheKey13 = gameCamera.viewportWidth;
		cullCacheKey14 = gameCamera.viewportHeight;
		cullCacheKey15 = gameCamera.position.x;
		cullCacheKey16 = gameCamera.position.y;
		cullCacheKey17 = gameCamera.up.x;
		cullCacheKey18 = gameCamera.up.y;
		cullCacheValid = true;
		cullCacheOk = false;
		float[] cameraProjection = gameCamera.combined.val;
		for (int i = 0; i < 16; i++) {
			if (!Float.isFinite(projection[i]) || !Float.isFinite(cameraProjection[i])
					|| Math.abs(projection[i] - cameraProjection[i]) > 0.0001f) {
				return false;
			}
			float identity = (i == 0 || i == 5 || i == 10 || i == 15) ? 1f : 0f;
			if (!Float.isFinite(transform[i]) || Math.abs(transform[i] - identity) > 0.0001f) {
				return false;
			}
		}
		float zoom = gameCamera.zoom;
		float viewportWidth = gameCamera.viewportWidth;
		float viewportHeight = gameCamera.viewportHeight;
		float cameraX = gameCamera.position.x;
		float cameraY = gameCamera.position.y;
		float upX = gameCamera.up.x;
		float upY = gameCamera.up.y;
		if (!(zoom > 0f) || !Float.isFinite(zoom)
				|| !(viewportWidth > 0f) || !Float.isFinite(viewportWidth)
				|| !(viewportHeight > 0f) || !Float.isFinite(viewportHeight)
				|| !Float.isFinite(cameraX) || !Float.isFinite(cameraY)
				|| !Float.isFinite(upX) || !Float.isFinite(upY)) {
			return false;
		}
		float upLength = (float) Math.hypot(upX, upY);
		if (!(upLength > 0.5f) || upLength > 2f) {
			return false;
		}
		upX /= upLength;
		upY /= upLength;
		if (screenWidth <= 0 || screenHeight <= 0) {
			return false;
		}
		float halfWidth = viewportWidth * zoom * 0.5f;
		float halfHeight = viewportHeight * zoom * 0.5f;
		float extentX = halfWidth * Math.abs(upY) + halfHeight * Math.abs(upX);
		float extentY = halfWidth * Math.abs(upX) + halfHeight * Math.abs(upY);
		float marginX = 2f * viewportWidth * zoom / screenWidth;
		float marginY = 2f * viewportHeight * zoom / screenHeight;
		cullCacheMinX = cameraX - extentX - marginX;
		cullCacheMinY = cameraY - extentY - marginY;
		cullCacheMaxX = cameraX + extentX + marginX;
		cullCacheMaxY = cameraY + extentY + marginY;
		cullCacheOk = true;
		return true;
	}

	private boolean isOutsideGameCamera(Batch batch) {
		cameraCullRectValid = false;
		cameraCullBatch = null;
		if (batch == null || sprite == null || gameCamera == null || !isVisible() || !isLookVisible()) {
			return false;
		}
		if (isPinnedToCamera() || getStage() == null
				|| org.catrobat.catroid.content.RenderTextureManager.INSTANCE.isRenderingToBuffer()) {
			return false;
		}
		Actor parent = getParent();
		if (parent != null && (parent.getX() != 0f || parent.getY() != 0f
				|| parent.getOriginX() != 0f || parent.getOriginY() != 0f
				|| parent.getScaleX() != 1f || parent.getScaleY() != 1f
				|| parent.getRotation() != 0f)) {
			return false;
		}
		if (!ensureCameraCullCache(batch)) {
			return false;
		}
		float x = getX();
		float y = getY();
		float width = getWidth();
		float height = getHeight();
		float scaleX = getScaleX();
		float scaleY = getScaleY();
		float rotation = getRotation();
		if (!Float.isFinite(x) || !Float.isFinite(y)
				|| !Float.isFinite(width) || !Float.isFinite(height)
				|| !Float.isFinite(scaleX) || !Float.isFinite(scaleY)
				|| !Float.isFinite(rotation)) {
			return false;
		}
		float originX = getOriginX();
		float originY = getOriginY();
		float point0X;
		float point0Y;
		float point1X;
		float point1Y;
		float point2X;
		float point2Y;
		float point3X;
		float point3Y;
		if (lookData instanceof TilemapLookData) {
			TilemapLookData tilemap = (TilemapLookData) lookData;
			float rectWidth = Math.max(width, Math.max(tilemap.getMapPixelWidth(),
					tilemap.getMapColumns() * tilemap.getTileWidth()));
			float rectHeight = Math.max(height, Math.max(tilemap.getMapPixelHeight(),
					tilemap.getMapRows() * tilemap.getTileHeight()));
			if (!(rectWidth > 0f) || !Float.isFinite(rectWidth)
					|| !(rectHeight > 0f) || !Float.isFinite(rectHeight)) {
				return false;
			}
			originX = width / 2f;
			originY = height / 2f;
			point0X = 0f;
			point0Y = 0f;
			point1X = rectWidth;
			point1Y = 0f;
			point2X = rectWidth;
			point2Y = rectHeight;
			point3X = 0f;
			point3Y = rectHeight;
		} else if (hasCornerOffsets) {
			if (!Float.isFinite(cornerTLX) || !Float.isFinite(cornerTLY)
					|| !Float.isFinite(cornerTRX) || !Float.isFinite(cornerTRY)
					|| !Float.isFinite(cornerBRX) || !Float.isFinite(cornerBRY)
					|| !Float.isFinite(cornerBLX) || !Float.isFinite(cornerBLY)) {
				return false;
			}
			point0X = cornerTLX;
			point0Y = cornerTLY;
			point1X = width + cornerTRX;
			point1Y = cornerTRY;
			point2X = width + cornerBRX;
			point2Y = cornerBRY;
			point3X = cornerBLX;
			point3Y = cornerBLY;
		} else {
			Drawable drawable = getDrawable();
			if (drawable == null) {
				return false;
			}
			validate();
			float imageX = getImageX();
			float imageY = getImageY();
			float imageWidth = getImageWidth();
			float imageHeight = getImageHeight();
			if (!Float.isFinite(imageX) || !Float.isFinite(imageY)
					|| !(imageWidth > 0f) || !Float.isFinite(imageWidth)
					|| !(imageHeight > 0f) || !Float.isFinite(imageHeight)) {
				return false;
			}
			point0X = imageX;
			point0Y = imageY;
			point1X = imageX + imageWidth;
			point1Y = imageY;
			point2X = imageX + imageWidth;
			point2Y = imageY + imageHeight;
			point3X = imageX;
			point3Y = imageY + imageHeight;
			if (!gifPlaying && !spritesheetPlaying && maskBufferName == null && maskMode == 0
					&& lookData != null && drawable instanceof TextureRegionDrawable) {
				LookData.AlphaMask mask = lookData.peekAlphaMask();
				TextureRegion region = ((TextureRegionDrawable) drawable).getRegion();
				if (mask != null && !mask.isEmpty() && region != null
						&& region == lookData.peekTextureRegion()
						&& region.getRegionWidth() == mask.getImageWidth()
						&& region.getRegionHeight() == mask.getImageHeight()) {
					int srcMinX = mask.getCropMinX();
					int srcMinY = mask.getCropMinY();
					int srcMaxX = mask.getCropMaxX();
					int srcMaxY = mask.getCropMaxY();
					if (srcMaxX > srcMinX && srcMaxY > srcMinY
							&& (srcMinX > 0 || srcMinY > 0
									|| srcMaxX < mask.getImageWidth()
									|| srcMaxY < mask.getImageHeight())) {
						updateCropCache(mask, region.isFlipX(), region.isFlipY(),
								imageWidth, imageHeight);
						float offsetX = cachedCropOffsetX;
						float offsetY = cachedCropOffsetY;
						float opaqueWidth = cachedCropWidth;
						float opaqueHeight = cachedCropHeight;
						point0X = imageX + offsetX;
						point0Y = imageY + offsetY;
						point1X = point0X + opaqueWidth;
						point1Y = point0Y;
						point2X = point0X + opaqueWidth;
						point2Y = point0Y + opaqueHeight;
						point3X = point0X;
						point3Y = point0Y + opaqueHeight;
					}
				}
			}
		}
		if (!Float.isFinite(originX) || !Float.isFinite(originY)) {
			return false;
		}
		float centerX = x + originX;
		float centerY = y + originY;
		float minX = Float.POSITIVE_INFINITY;
		float minY = Float.POSITIVE_INFINITY;
		float maxX = Float.NEGATIVE_INFINITY;
		float maxY = Float.NEGATIVE_INFINITY;
		if (rotation == 0f) {
			float world0X = centerX + (point0X - originX) * scaleX;
			float world0Y = centerY + (point0Y - originY) * scaleY;
			float world1X = centerX + (point1X - originX) * scaleX;
			float world1Y = centerY + (point1Y - originY) * scaleY;
			float world2X = centerX + (point2X - originX) * scaleX;
			float world2Y = centerY + (point2Y - originY) * scaleY;
			float world3X = centerX + (point3X - originX) * scaleX;
			float world3Y = centerY + (point3Y - originY) * scaleY;
			if (!Float.isFinite(world0X) || !Float.isFinite(world0Y)
					|| !Float.isFinite(world1X) || !Float.isFinite(world1Y)
					|| !Float.isFinite(world2X) || !Float.isFinite(world2Y)
					|| !Float.isFinite(world3X) || !Float.isFinite(world3Y)) {
				return false;
			}
			minX = Math.min(Math.min(world0X, world1X), Math.min(world2X, world3X));
			minY = Math.min(Math.min(world0Y, world1Y), Math.min(world2Y, world3Y));
			maxX = Math.max(Math.max(world0X, world1X), Math.max(world2X, world3X));
			maxY = Math.max(Math.max(world0Y, world1Y), Math.max(world2Y, world3Y));
		} else {
		float cos = MathUtils.cosDeg(rotation);
		float sin = MathUtils.sinDeg(rotation);
		for (int corner = 0; corner < 4; corner++) {
			float localX = corner == 0 ? point0X : corner == 1 ? point1X
					: corner == 2 ? point2X : point3X;
			float localY = corner == 0 ? point0Y : corner == 1 ? point1Y
					: corner == 2 ? point2Y : point3Y;
			float scaledX = (localX - originX) * scaleX;
			float scaledY = (localY - originY) * scaleY;
			float worldX = centerX + cos * scaledX - sin * scaledY;
			float worldY = centerY + sin * scaledX + cos * scaledY;
			if (!Float.isFinite(worldX) || !Float.isFinite(worldY)) {
				return false;
			}
			minX = Math.min(minX, worldX);
			minY = Math.min(minY, worldY);
			maxX = Math.max(maxX, worldX);
			maxY = Math.max(maxY, worldY);
		}
		}
		cameraCullMinX = cullCacheMinX;
		cameraCullMinY = cullCacheMinY;
		cameraCullMaxX = cullCacheMaxX;
		cameraCullMaxY = cullCacheMaxY;
		cameraCullBatch = batch;
		cameraCullRectValid = true;
		if (maxX - minX <= 0.5f && maxY - minY <= 0.5f) {
			return false;
		}
		return maxX < cameraCullMinX
				|| minX > cameraCullMaxX
				|| maxY < cameraCullMinY
				|| minY > cameraCullMaxY;
	}

	private void drawTilemap(Batch batch, TilemapLookData tilemap) {
		TilemapRuntime runtime = TilemapRuntimeManager.getOrCreate(tilemap);
		TextureRegion[] regions = runtime.getRegions();
		if (regions == null || regions.length == 0) {
			return;
		}
		int columns = tilemap.getMapColumns();
		int rows = tilemap.getMapRows();
		if (columns <= 0 || rows <= 0) {
			return;
		}
		float tileW = tilemap.getTileWidth();
		float tileH = tilemap.getTileHeight();
		float baseX = getX();
		float baseY = getY();
		float pivotX = baseX + getWidth() / 2f;
		float pivotY = baseY + getHeight() / 2f;
		float scaleX = getScaleX();
		float scaleY = getScaleY();
		float rotationDegrees = getRotation();

		float oldR = batch.getColor().r;
		float oldG = batch.getColor().g;
		float oldB = batch.getColor().b;
		float oldA = batch.getColor().a;
		boolean tileUseShader = useCustomShader && effectShaderReady && ensureSharedShader().isCompiled();
		boolean foreignShader = tileUseShader && applyEffectShader(batch);
		if (!tileUseShader) {
			clearEffectShader(batch);
		}
		if (isOutsideGameCamera(batch)) {
			float mapW = tilemap.getMapPixelWidth() * Math.abs(scaleX);
			float mapH = tilemap.getMapPixelHeight() * Math.abs(scaleY);
			float centerX = pivotX;
			float centerY = pivotY;
			float halfW = mapW * 0.5f;
			float halfH = mapH * 0.5f;
			if (gameCamera != null && !isPinnedToCamera()) {
				float camHalfW = gameCamera.viewportWidth * gameCamera.zoom * 0.5f;
				float camHalfH = gameCamera.viewportHeight * gameCamera.zoom * 0.5f;
				float diag = (float) Math.hypot(halfW, halfH);
				if (centerX + diag < gameCamera.position.x - camHalfW || centerX - diag > gameCamera.position.x + camHalfW
						|| centerY + diag < gameCamera.position.y - camHalfH || centerY - diag > gameCamera.position.y + camHalfH) {
					if (foreignShader) batch.setShader(null);
					batch.setColor(oldR, oldG, oldB, oldA);
					return;
				}
			}
		}
		batch.setColor(oldR, oldG, oldB, alpha);

		int colStart = 0;
		int colEnd = columns - 1;
		int rowStart = 0;
		int rowEnd = rows - 1;
		boolean cullByCircle = false;
		float camMinX = 0f;
		float camMaxX = 0f;
		float camMinY = 0f;
		float camMaxY = 0f;
		double circleCos = 0d;
		double circleSin = 0d;
		double circleRadius = 0d;
		if (gameCamera != null && !isPinnedToCamera()
				&& !org.catrobat.catroid.content.RenderTextureManager.INSTANCE.isRenderingToBuffer()) {
			float camHalfW = gameCamera.viewportWidth * gameCamera.zoom * 0.5f;
			float camHalfH = gameCamera.viewportHeight * gameCamera.zoom * 0.5f;
			float camLeft = gameCamera.position.x - camHalfW;
			float camRight = gameCamera.position.x + camHalfW;
			float camBottom = gameCamera.position.y - camHalfH;
			float camTop = gameCamera.position.y + camHalfH;
			camMinX = Math.min(camLeft, camRight);
			camMaxX = Math.max(camLeft, camRight);
			camMinY = Math.min(camBottom, camTop);
			camMaxY = Math.max(camBottom, camTop);
			if (rotationDegrees == 0f) {
				if (tileW > 0f && tileH > 0f && scaleX != 0f && scaleY != 0f
						&& !Float.isNaN(baseX) && !Float.isInfinite(baseX)
						&& !Float.isNaN(baseY) && !Float.isInfinite(baseY)
						&& !Float.isNaN(pivotX) && !Float.isInfinite(pivotX)
						&& !Float.isNaN(pivotY) && !Float.isInfinite(pivotY)
						&& !Float.isNaN(scaleX) && !Float.isInfinite(scaleX)
						&& !Float.isNaN(scaleY) && !Float.isInfinite(scaleY)
						&& !Float.isNaN(tileW) && !Float.isInfinite(tileW)
						&& !Float.isNaN(tileH) && !Float.isInfinite(tileH)
						&& !Float.isNaN(camMinX) && !Float.isInfinite(camMinX)
						&& !Float.isNaN(camMaxX) && !Float.isInfinite(camMaxX)
						&& !Float.isNaN(camMinY) && !Float.isInfinite(camMinY)
						&& !Float.isNaN(camMaxY) && !Float.isInfinite(camMaxY)) {
					double localX1 = pivotX + (camMinX - pivotX) / (double) scaleX;
					double localX2 = pivotX + (camMaxX - pivotX) / (double) scaleX;
					double localY1 = pivotY + (camMinY - pivotY) / (double) scaleY;
					double localY2 = pivotY + (camMaxY - pivotY) / (double) scaleY;
					double localMinX = Math.min(localX1, localX2);
					double localMaxX = Math.max(localX1, localX2);
					double localMinY = Math.min(localY1, localY2);
					double localMaxY = Math.max(localY1, localY2);
					double firstCol = Math.floor((localMinX - baseX) / tileW) - 1d;
					double lastCol = Math.ceil((localMaxX - baseX) / tileW) + 1d;
					double firstRow = Math.floor((localMinY - baseY) / tileH) - 1d;
					double lastRow = Math.ceil((localMaxY - baseY) / tileH) + 1d;
					if (lastCol < 0d || firstCol > columns - 1 || lastRow < 0d || firstRow > rows - 1) {
						colStart = 0;
						colEnd = -1;
						rowStart = 0;
						rowEnd = -1;
					} else {
						colStart = (int) Math.max(0d, Math.min(columns - 1, firstCol));
						colEnd = (int) Math.max(0d, Math.min(columns - 1, lastCol));
						rowStart = (int) Math.max(0d, Math.min(rows - 1, firstRow));
						rowEnd = (int) Math.max(0d, Math.min(rows - 1, lastRow));
					}
				}
			} else {
				cullByCircle = true;
				double radians = Math.toRadians(rotationDegrees);
				circleCos = Math.cos(radians);
				circleSin = Math.sin(radians);
				circleRadius = Math.hypot((double) tileW * scaleX, (double) tileH * scaleY) * 0.5d + 1d;
			}
		}

		for (short[] layer : tilemap.getLayers()) {
			if (layer == null) {
				continue;
			}
			for (int row = rowStart; row <= rowEnd; row++) {
				for (int col = colStart; col <= colEnd; col++) {
					int cell = row * columns + col;
					if (cell >= layer.length) {
						continue;
					}
					short tile = layer[cell];
					if (tile == TilemapLookData.EMPTY || tile < 0 || tile >= regions.length) {
						continue;
					}
					TextureRegion region = regions[tile];
					if (region == null) {
						continue;
					}
					float tileX = baseX + col * tileW;
					float tileY = baseY + row * tileH;
					if (cullByCircle) {
						double localCenterX = tileX + tileW * 0.5d - pivotX;
						double localCenterY = tileY + tileH * 0.5d - pivotY;
						double scaledX = localCenterX * scaleX;
						double scaledY = localCenterY * scaleY;
						double centerX = pivotX + scaledX * circleCos - scaledY * circleSin;
						double centerY = pivotY + scaledX * circleSin + scaledY * circleCos;
						if (centerX + circleRadius < camMinX || centerX - circleRadius > camMaxX
								|| centerY + circleRadius < camMinY || centerY - circleRadius > camMaxY) {
							continue;
						}
					}
					batch.draw(region, tileX, tileY, pivotX - tileX, pivotY - tileY,
							tileW, tileH, scaleX, scaleY, rotationDegrees);
				}
			}
		}

		batch.setColor(oldR, oldG, oldB, oldA);
		if (foreignShader) {
			batch.setShader(null);
		}
	}

	public static void tickGlobalFrame() {
		globalFrameTicker++;
		currentUpdateBucket = Math.floorMod(globalFrameTicker, UPDATE_BUCKETS);
	}

	public static int getGlobalFrameTicker() {
		return globalFrameTicker;
	}

	@Override
	public void act(float delta) {
		scheduler.tick(delta);
		if (swipeController != null) {
			swipeController.update(delta);
		}
		if (sprite != null) {
			if (myUpdateBucket == currentUpdateBucket
					&& lastTriggerFrame != globalFrameTicker) {
				lastTriggerFrame = globalFrameTicker;
				sprite.runningStitch.update();
				if (sprite.hasConditionScriptTriggers()) {
					sprite.evaluateConditionScriptTriggers();
				}
				if (sprite.hasTouchingSpriteTriggers()) {
					sprite.evaluateTouchingSpriteTriggers();
				}
				if (sprite.hasIntervalScriptTriggers()) {
					sprite.evaluateIntervalScriptTriggers();
				}
				if (sprite.hasFirebaseChangedTriggers()) {
					sprite.evaluateFirebaseChangedTriggers();
				}
				if (sprite.hasFirebaseChildChangedTriggers()) {
					sprite.evaluateFirebaseChildChangedTriggers();
				}
				if (sprite.hasFirestoreChangedTriggers()) {
					sprite.evaluateFirestoreChangedTriggers();
				}
			}
		}
		if (gifPlaying) {
			updateGifAnimation(delta);
		}
		if (spritesheetPlaying) {
			updateSpritesheetAnimation(delta);
		}
	}

	@Override
	protected void positionChanged() {
		collisionDirty.set(true);
		markCollisionDirty();
		super.positionChanged();

		if (sprite != null && sprite.penConfiguration != null && sprite.penConfiguration.isPenDown()
				&& !simultaneousMovementXY) {
			float[] center = centerScratch.get();
			getCenterInUserInterfaceDimensionUnit(center);
			sprite.penConfiguration.addPosition(new PointF(center[0], center[1]));
		}
		if (sprite != null && sprite.plot != null && sprite.plot.isPlotting()
				&& !simultaneousMovementXY) {
			float[] center = centerScratch.get();
			getCenterInUserInterfaceDimensionUnit(center);
			sprite.plot.addPoint(new PointF(center[0], center[1]));
		}
	}

	public void startThread(ScriptSequenceAction sequenceAction) {
		if (scheduler != null) {
			scheduler.startThread(sequenceAction);
		}
	}

	public void stopThreads(Array<Action> threads) {
		if (scheduler != null) {
			scheduler.stopThreads(threads);
		}
	}

	public void stopThreadWithScript(Script script) {
		if (scheduler != null) {
			scheduler.stopThreadsWithScript(script);
		}
	}

	public void setSchedulerState(@ThreadScheduler.SchedulerState int state) {
		scheduler.setState(state);
	}

	@Override
	protected void rotationChanged() {
		collisionDirty.set(true);
		markCollisionDirty();
		super.rotationChanged();
	}

	@Override
	protected void sizeChanged() {
		collisionDirty.set(true);
		markCollisionDirty();
		super.sizeChanged();
	}

	public synchronized void refreshTextures(boolean refreshShader) {
		if (lookData == null) {
			setBounds(getX() + getWidth() / 2f, getY() + getHeight() / 2f, 0f, 0f);
			setDrawable(null);
			return;
		}
		if (lookData instanceof TilemapLookData) {
			TilemapLookData tilemap = (TilemapLookData) lookData;
			float mapWidth = tilemap.getMapPixelWidth();
			float mapHeight = tilemap.getMapPixelHeight();
			float newX = getX() - (mapWidth - getWidth()) / 2f;
			float newY = getY() - (mapHeight - getHeight()) / 2f;
			setSize(mapWidth, mapHeight);
			setPosition(newX, newY);
			setOrigin(getWidth() / 2f, getHeight() / 2f);
			setDrawable(null);
			pixmap = null;
			TilemapRuntimeManager.getOrCreate(tilemap).invalidateRegions();
			return;
		}
		pixmap = lookData.getPixmap();
		if (pixmap != null) {
			float newX = getX() - (pixmap.getWidth() - getWidth()) / 2f;
			float newY = getY() - (pixmap.getHeight() - getHeight()) / 2f;
			setSize(pixmap.getWidth(), pixmap.getHeight());
			setPosition(newX, newY);
			setOrigin(getWidth() / 2f, getHeight() / 2f);
			TextureRegion region = lookData.getTextureRegion();
			Drawable currentDrawable = getDrawable();
			if (currentDrawable instanceof TextureRegionDrawable) {
				((TextureRegionDrawable) currentDrawable).setRegion(region);
			} else {
				TextureRegionDrawable drawable = new TextureRegionDrawable(region);
				setDrawable(drawable);
			}
			flipLookDataIfNeeded(getRotationMode());
			if (refreshShader) {
				refreshShader();
			}
		}
	}

	private void refreshShader() {
		if (!useCustomShader && !effectShaderReady) {
			return;
		}
		effectShaderReady = true;
		sharedUniformsValid = false;
	}

	public synchronized LookData getLookData() {
		return lookData;
	}

	public synchronized LookData getLookData2() {
		return lookData2;
	}

	public synchronized void setLookData(LookData lookData) {
		if (this.lookData != lookData) {
			this.lookData = lookData;
			this.lookData2 = lookData;
			collisionDirty.set(true);
			markCollisionDirty();
			refreshTextures(false);
		}
	}

	public synchronized void setLookData2(LookData lookData) {
		if (this.lookData2 != lookData) {
			this.lookData2 = lookData;
			collisionDirty.set(true);
			markCollisionDirty();
			refreshTextures(false);
		}
	}

	public boolean haveAllThreadsFinished() {
		return scheduler.haveAllThreadsFinished();
	}

	public synchronized String getImagePath() {
		String path;
		if (this.lookData == null) {
			path = "";
		} else {
			path = this.lookData.getFile().getAbsolutePath();
		}
		return path;
	}

	private final transient Vector3 tempVec3 = new Vector3();
	private static final ThreadLocal<float[]> centerScratch = new ThreadLocal<float[]>() {
		@Override
		protected float[] initialValue() {
			return new float[2];
		}
	};

	public float getXInUserInterfaceDimensionUnit() {
		if (isPinnedToCamera()) {
			tempVec3.set(getX() + getWidth() / 2f, getY() + getHeight() / 2f, 0);
			if (gameCamera != null) {
				gameCamera.unproject(tempVec3);
			}
			return tempVec3.x;
		}
		return getX() + getWidth() / 2f;
	}

	public float getYInUserInterfaceDimensionUnit() {
		if (isPinnedToCamera()) {
			tempVec3.set(getX() + getWidth() / 2f, getY() + getHeight() / 2f, 0);
			if (gameCamera != null) {
				gameCamera.unproject(tempVec3);
			}
			return tempVec3.y;
		}
		return getY() + getHeight() / 2f;
	}

	public void getCenterInUserInterfaceDimensionUnit(float[] out) {
		if (isPinnedToCamera()) {
			tempVec3.set(getX() + getWidth() / 2f, getY() + getHeight() / 2f, 0);
			if (gameCamera != null) {
				gameCamera.unproject(tempVec3);
			}
			out[0] = tempVec3.x;
			out[1] = tempVec3.y;
		} else {
			out[0] = getX() + getWidth() / 2f;
			out[1] = getY() + getHeight() / 2f;
		}
	}

	public void setXInUserInterfaceDimensionUnit(float worldX) {
		if (isPinnedToCamera()) {
			float currentWorldY = getYInUserInterfaceDimensionUnit();
			tempVec3.set(worldX, currentWorldY, 0);
			if (gameCamera != null) {
				gameCamera.project(tempVec3);
			}
			setX(tempVec3.x - getWidth() / 2f);
		} else {
			setX(worldX - getWidth() / 2f);
		}
	}

	public void setYInUserInterfaceDimensionUnit(float worldY) {
		if (isPinnedToCamera()) {
			float currentWorldX = getXInUserInterfaceDimensionUnit();
			tempVec3.set(currentWorldX, worldY, 0);
			if (gameCamera != null) {
				gameCamera.project(tempVec3);
			}
			setY(tempVec3.y - getHeight() / 2f);
		} else {
			setY(worldY - getHeight() / 2f);
		}
	}

	public void setPositionInUserInterfaceDimensionUnit(float worldX, float worldY) {
		if (isPinnedToCamera()) {
			tempVec3.set(worldX, worldY, 0);
			if (gameCamera != null) {
				gameCamera.project(tempVec3);
			}
			setPosition(tempVec3.x - getWidth() / 2f, tempVec3.y - getHeight() / 2f);
		} else {
			setPosition(worldX - getWidth() / 2f, worldY - getHeight() / 2f);
		}
	}

	public float getDistanceToTouchPositionInUserInterfaceDimensions() {
		int touchIndex = TouchUtil.getLastTouchIndex();

		float[] center = centerScratch.get();
		getCenterInUserInterfaceDimensionUnit(center);
		float dx = TouchUtil.getX(touchIndex) - center[0];
		float dy = TouchUtil.getY(touchIndex) - center[1];

		return (float) Math.hypot(dx, dy);
	}

	public float getAngularVelocityInUserInterfaceDimensionUnit() {
		return 0;
	}

	public float getXVelocityInUserInterfaceDimensionUnit() {
		if (sprite.isGliding()) {
			return sprite.getGlidingVelocityX();
		}
		return 0;
	}

	public float getYVelocityInUserInterfaceDimensionUnit() {
		if (sprite.isGliding()) {
			return sprite.getGlidingVelocityY();
		}
		return 0;
	}

	@Override
	public void setPosition(float x, float y) {
		if (getX() != x || getY() != y) {
			super.setPosition(x, y);
		}
	}

	@Override
	public void setX(float x) {
		super.setX(x);
	}

	@Override
	public void setY(float y) {
		super.setY(y);
	}

	@Override
	public void setRotation(float degrees) {
		super.setRotation(degrees);
	}

	@Override
	public void setScale(float scaleXY) {
		if (getScaleX() != scaleXY || getScaleY() != scaleXY) {
			super.setScale(scaleXY);
			markCollisionDirty();
		}
	}

	@Override
	public void setScale(float scaleX, float scaleY) {
		if (getScaleX() != scaleX || getScaleY() != scaleY) {
			super.setScale(scaleX, scaleY);
			markCollisionDirty();
		}
	}

	@Override
	public void setScaleX(float scaleX) {
		if (getScaleX() != scaleX) {
			super.setScaleX(scaleX);
			markCollisionDirty();
		}
	}

	@Override
	public void setScaleY(float scaleY) {
		if (getScaleY() != scaleY) {
			super.setScaleY(scaleY);
			markCollisionDirty();
		}
	}

	@Override
	public void scaleBy(float scale) {
		if (scale != 0f) {
			super.scaleBy(scale);
			markCollisionDirty();
		}
	}

	@Override
	public void scaleBy(float scaleX, float scaleY) {
		if (scaleX != 0f || scaleY != 0f) {
			super.scaleBy(scaleX, scaleY);
			markCollisionDirty();
		}
	}

	@Override
	public void setOrigin(float originX, float originY) {
		if (getOriginX() != originX || getOriginY() != originY) {
			super.setOrigin(originX, originY);
			markCollisionDirty();
		}
	}

	@Override
	public void setOriginX(float originX) {
		if (getOriginX() != originX) {
			super.setOriginX(originX);
			markCollisionDirty();
		}
	}

	@Override
	public void setOriginY(float originY) {
		if (getOriginY() != originY) {
			super.setOriginY(originY);
			markCollisionDirty();
		}
	}

	private void adjustSimultaneousMovementXY(float x, float y) {
		simultaneousMovementXY = x != getXInUserInterfaceDimensionUnit() && y != getYInUserInterfaceDimensionUnit();
	}

	public void changeXInUserInterfaceDimensionUnit(float changeX) {
		setX(getX() + changeX);
	}

	public void changeYInUserInterfaceDimensionUnit(float changeY) {

		setY(getY() + changeY);
	}

	public void changePositionInInterfaceDimensionUnit(float changeX, float changeY){
		setPosition(getX() + changeX, getY() + changeY);
	}

	public float getWidthInUserInterfaceDimensionUnit() {
		return getWidth() * width;
	}

	public float getHeightInUserInterfaceDimensionUnit() {
		return getHeight() * height;
	}

	public float getMotionDirectionInUserInterfaceDimensionUnit() {
		return realRotation;
	}

	public float getLookDirectionInUserInterfaceDimensionUnit() {
		float direction = 0f;
		switch (rotationMode) {
			case ROTATION_STYLE_NONE : direction = DEGREE_UI_OFFSET;
			break;
			case ROTATION_STYLE_ALL_AROUND : direction = realRotation;
			break;
			case ROTATION_STYLE_LEFT_RIGHT_ONLY : direction =
					isFlipped() ? -DEGREE_UI_OFFSET : DEGREE_UI_OFFSET;
		}
		return direction;
	}

	public void setRotationMode(int mode) {
		rotationMode = mode;
		flipLookDataIfNeeded(mode);
	}

	private void flipLookDataIfNeeded(int mode) {
		boolean orientedLeft = getMotionDirectionInUserInterfaceDimensionUnit() < 0;
		boolean differentModeButFlipped = mode != ROTATION_STYLE_LEFT_RIGHT_ONLY && isFlipped();
		boolean facingWrongDirection = mode == ROTATION_STYLE_LEFT_RIGHT_ONLY && (orientedLeft ^ isFlipped());
		if (differentModeButFlipped || facingWrongDirection) {
			markCollisionDirty();
			if (getLookData() != null && getLookData().getTextureRegion() != null) {
				getLookData().getTextureRegion().flip(true, false);
			}
			if (lookData2 != null && lookData2 != getLookData() && lookData2.getTextureRegion() != null) {
				lookData2.getTextureRegion().flip(true, false);
			}
		}
	}

	public int getRotationMode() {
		return rotationMode;
	}

	private PointF rotatePointAroundPoint(PointF center, PointF point, float rotation) {
		float sin = (float) Math.sin(rotation);
		float cos = (float) Math.cos(rotation);
		point.x -= center.x;
		point.y -= center.y;
		float xNew = point.x * cos - point.y * sin;
		float yNew = point.x * sin + point.y * cos;
		point.x = xNew + center.x;
		point.y = yNew + center.y;
		return point;
	}

    public Rectangle getHitbox() {
        float w = getWidthInUserInterfaceDimensionUnit();
        float h = getHeightInUserInterfaceDimensionUnit();
        float[] center = centerScratch.get();
        getCenterInUserInterfaceDimensionUnit(center);
        float x = center[0] - w / 2;
        float y = center[1] - h / 2;
        float rotation = getRotation();
        if (cachedHitbox != null && cachedHitboxX == x && cachedHitboxY == y
                && cachedHitboxWidth == w && cachedHitboxHeight == h
                && cachedHitboxRotation == rotation) {
            return cachedHitbox;
        }

        hitboxVertices[0] = x; hitboxVertices[1] = y;
        hitboxVertices[2] = x; hitboxVertices[3] = y + h;
        hitboxVertices[4] = x + w; hitboxVertices[5] = y + h;
        hitboxVertices[6] = x + w; hitboxVertices[7] = y;
        hitboxPolygon.setVertices(hitboxVertices);
        hitboxPolygon.setPosition(0, 0);
        hitboxPolygon.setOrigin(x + w / 2f, y + h / 2f);
        hitboxPolygon.setRotation(rotation);

        cachedHitbox = hitboxPolygon.getBoundingRectangle();
        cachedHitboxX = x;
        cachedHitboxY = y;
        cachedHitboxWidth = w;
        cachedHitboxHeight = h;
        cachedHitboxRotation = rotation;
        return cachedHitbox;
    }

	public LookData.AlphaMask getCollisionAlphaMask() {
		return getAlphaMaskInternal(false);
	}

	public LookData.AlphaMask getUiAlphaMask() {
		return getAlphaMaskInternal(true);
	}

	private LookData.AlphaMask getAlphaMaskInternal(boolean allowPinnedToCamera) {
		LookData currentLookData = getLookData2();
		if (currentLookData == null || currentLookData instanceof TilemapLookData
				|| currentLookData.hasCustomHitboxes() || currentLookData.isFullHitboxMode()) {
			return null;
		}
		if (gifPlaying || spritesheetPlaying || hasCornerOffsets
				|| (!allowPinnedToCamera && isPinnedToCamera())) {
			return null;
		}
		if (!(getWidth() > 0f) || !(getHeight() > 0f) || getScaleX() == 0f || getScaleY() == 0f
				|| !Float.isFinite(getX()) || !Float.isFinite(getY())
				|| !Float.isFinite(getScaleX()) || !Float.isFinite(getScaleY())
				|| !Float.isFinite(getRotation())) {
			return null;
		}
		return currentLookData.getAlphaMask();
	}

	public boolean isCollisionFlippedX() {
		Drawable drawable = getDrawable();
		if (drawable instanceof TextureRegionDrawable) {
			TextureRegion region = ((TextureRegionDrawable) drawable).getRegion();
			if (region != null) {
				return region.isFlipX();
			}
		}
		return false;
	}

	public Rectangle getOpaqueHitbox() {
		LookData.AlphaMask mask = getCollisionAlphaMask();
		if (mask == null) {
			return getHitbox();
		}
		float x = getX();
		float y = getY();
		float width = getWidth();
		float height = getHeight();
		float originX = getOriginX();
		float originY = getOriginY();
		float scaleX = getScaleX();
		float scaleY = getScaleY();
		float rotation = getRotation();
		boolean flipped = isCollisionFlippedX();
		if (cachedOpaqueHitbox != null && cachedOpaqueMask == mask
				&& cachedOpaqueX == x && cachedOpaqueY == y
				&& cachedOpaqueWidth == width && cachedOpaqueHeight == height
				&& cachedOpaqueOriginX == originX && cachedOpaqueOriginY == originY
				&& cachedOpaqueScaleX == scaleX && cachedOpaqueScaleY == scaleY
				&& cachedOpaqueRotation == rotation && cachedOpaqueFlipped == flipped) {
			return cachedOpaqueHitbox;
		}
		float localMinX;
		float localMaxX;
		float localMinY;
		float localMaxY;
		if (mask.isEmpty()) {
			localMinX = width / 2f;
			localMaxX = width / 2f;
			localMinY = height / 2f;
			localMaxY = height / 2f;
		} else if (flipped) {
			localMinX = width - (float) mask.getMaxX() / mask.getImageWidth() * width;
			localMaxX = width - (float) mask.getMinX() / mask.getImageWidth() * width;
			localMinY = height - (float) mask.getMaxY() / mask.getImageHeight() * height;
			localMaxY = height - (float) mask.getMinY() / mask.getImageHeight() * height;
		} else {
			localMinX = (float) mask.getMinX() / mask.getImageWidth() * width;
			localMaxX = (float) mask.getMaxX() / mask.getImageWidth() * width;
			localMinY = height - (float) mask.getMaxY() / mask.getImageHeight() * height;
			localMaxY = height - (float) mask.getMinY() / mask.getImageHeight() * height;
		}
		double radians = Math.toRadians(rotation);
		float cos = (float) Math.cos(radians);
		float sin = (float) Math.sin(radians);
		float centerX = x + originX;
		float centerY = y + originY;
		float minWorldX = Float.POSITIVE_INFINITY;
		float minWorldY = Float.POSITIVE_INFINITY;
		float maxWorldX = Float.NEGATIVE_INFINITY;
		float maxWorldY = Float.NEGATIVE_INFINITY;
		for (int corner = 0; corner < 4; corner++) {
			float localX = (corner == 0 || corner == 3) ? localMinX : localMaxX;
			float localY = corner < 2 ? localMinY : localMaxY;
			float scaledX = (localX - originX) * scaleX;
			float scaledY = (localY - originY) * scaleY;
			float worldX = centerX + scaledX * cos - scaledY * sin;
			float worldY = centerY + scaledX * sin + scaledY * cos;
			if (worldX < minWorldX) {
				minWorldX = worldX;
			}
			if (worldX > maxWorldX) {
				maxWorldX = worldX;
			}
			if (worldY < minWorldY) {
				minWorldY = worldY;
			}
			if (worldY > maxWorldY) {
				maxWorldY = worldY;
			}
		}
		if (cachedOpaqueHitbox == null) {
			cachedOpaqueHitbox = new Rectangle();
		}
		cachedOpaqueHitbox.set(minWorldX, minWorldY, maxWorldX - minWorldX, maxWorldY - minWorldY);
		cachedOpaqueMask = mask;
		cachedOpaqueX = x;
		cachedOpaqueY = y;
		cachedOpaqueWidth = width;
		cachedOpaqueHeight = height;
		cachedOpaqueOriginX = originX;
		cachedOpaqueOriginY = originY;
		cachedOpaqueScaleX = scaleX;
		cachedOpaqueScaleY = scaleY;
		cachedOpaqueRotation = rotation;
		cachedOpaqueFlipped = flipped;
		return cachedOpaqueHitbox;
	}

	public void setMotionDirectionInUserInterfaceDimensionUnit(float degrees) {
		rotation = (-degrees + DEGREE_UI_OFFSET) % 360;
		realRotation = convertStageAngleToCatroidAngle(rotation);

		switch (rotationMode) {
			case ROTATION_STYLE_LEFT_RIGHT_ONLY:
				setRotation(0f);
				boolean orientedRight = realRotation >= 0;
				boolean orientedLeft = realRotation < 0;
				boolean needsFlipping = (isFlipped() && orientedRight) || (!isFlipped() && orientedLeft);
				if (needsFlipping && lookData != null) {
					markCollisionDirty();
					lookData.getTextureRegion().flip(true, false);
					if (lookData2 != null && lookData2 != lookData) {
						lookData2.getTextureRegion().flip(true, false);
					}
				}
				break;
			case ROTATION_STYLE_ALL_AROUND:
				setRotation(rotation);
				break;
			case ROTATION_STYLE_NONE:
				setRotation(0f);
				break;
		}
	}

	public boolean isFlipped() {
		return (lookData != null && lookData.getTextureRegion().isFlipX());
	}

	public void changeDirectionInUserInterfaceDimensionUnit(float changeDegrees) {
		setMotionDirectionInUserInterfaceDimensionUnit(
				(getMotionDirectionInUserInterfaceDimensionUnit() + changeDegrees) % 360);
	}

	public float getSizeInUserInterfaceDimensionUnit() {
		return getScaleX() * 100f;
	}

	public void setSizeInUserInterfaceDimensionUnit(float percent) {
		if (percent < 0f) {
			percent = 0f;
		}
		height = percent / 100f;
		width = percent / 100f;
		markCollisionDirty();
		setScale(percent / 100f, percent / 100f);
	}

	public void SetSizeX(float percent) {
		setScale(percent / 100f, getScaleY());
	}

	public void SetSizeY(float percent) {
		setScale(getScaleX(), percent / 100f);
	}

	public void changeSizeInUserInterfaceDimensionUnit(float changePercent) {
		setSizeInUserInterfaceDimensionUnit(getSizeInUserInterfaceDimensionUnit() + changePercent);
	}

	public float getTransparencyInUserInterfaceDimensionUnit() {
		return (1f - alpha) * 100f;
	}

	public void setTransparencyInUserInterfaceDimensionUnit(float percent) {
		if (percent < 100.0f) {
			if (percent < 0f) {
				percent = 0f;
			}
			setVisible(true);
		} else {
			percent = 100f;
			setVisible(false);
		}

		alpha = (100f - percent) / 100f;
	}

	public void changeTransparencyInUserInterfaceDimensionUnit(float changePercent) {
		setTransparencyInUserInterfaceDimensionUnit(getTransparencyInUserInterfaceDimensionUnit() + changePercent);
	}

	public float getBrightnessInUserInterfaceDimensionUnit() {
		return brightness * 100f;
	}

	public synchronized void setBrightnessInUserInterfaceDimensionUnit(float percent) {
		if (percent < 0f) {
			percent = 0f;
		} else if (percent > 200f) {
			percent = 200f;
		}

		brightness = percent / 100f;
		useCustomShader = (brightness != 1.0f || hue != 0.0f);
		refreshTextures(true);
	}

	public void changeBrightnessInUserInterfaceDimensionUnit(float changePercent) {
		setBrightnessInUserInterfaceDimensionUnit(getBrightnessInUserInterfaceDimensionUnit() + changePercent);
	}

	public float getColorInUserInterfaceDimensionUnit() {
		return hue * COLOR_SCALE;
	}

	public synchronized void setColorInUserInterfaceDimensionUnit(float val) {
		val = val % COLOR_SCALE;
		if (val < 0) {
			val = COLOR_SCALE + val;
		}
		hue = val / COLOR_SCALE;
		useCustomShader = (brightness != 1.0f || hue != 0.0f);
		refreshTextures(true);
	}

	public void changeColorInUserInterfaceDimensionUnit(float val) {
		setColorInUserInterfaceDimensionUnit(getColorInUserInterfaceDimensionUnit() + val);
	}

	private boolean isAngleInCatroidInterval(float catroidAngle) {
		return (catroidAngle > -180 && catroidAngle <= 180);
	}

	public boolean needsCustomShader() {
		return useCustomShader;
	}

	public boolean isGifPlaying() {
		return gifPlaying;
	}

	public boolean isSpritesheetPlaying() {
		return spritesheetPlaying;
	}

	public boolean hasCornerMesh() {
		return hasCornerOffsets;
	}

	public float getBrightnessValue() {
		return brightness;
	}

	public float getHueValue() {
		return hue;
	}

	public void applyShaderParameters(ShaderProgram customShader) {
		if (customShader instanceof BrightnessContrastHueShader) {
			((BrightnessContrastHueShader)customShader).setBrightnessAndHue(brightness, hue);
			if (customShader == sharedShader) {
				sharedUniformsValid = false;
			}
		}
	}

	public float breakDownCatroidAngle(float catroidAngle) {
		catroidAngle = catroidAngle % 360;
		if (catroidAngle >= 0 && !isAngleInCatroidInterval(catroidAngle)) {
			return catroidAngle - 360;
		} else if (catroidAngle < 0 && !isAngleInCatroidInterval(catroidAngle)) {
			return catroidAngle + 360;
		}
		return catroidAngle;
	}

	public float convertCatroidAngleToStageAngle(float catroidAngle) {
		catroidAngle = breakDownCatroidAngle(catroidAngle);
		return -catroidAngle + DEGREE_UI_OFFSET;
	}

	public float convertStageAngleToCatroidAngle(float stageAngle) {
		float catroidAngle = -stageAngle + DEGREE_UI_OFFSET;
		return breakDownCatroidAngle(catroidAngle);
	}

	public static class BrightnessContrastHueShader extends ShaderProgram {

		private static final String VERTEX_SHADER = "attribute vec4 " + ShaderProgram.POSITION_ATTRIBUTE + ";\n"
				+ "attribute vec4 " + ShaderProgram.COLOR_ATTRIBUTE + ";\n" + "attribute vec2 "
				+ ShaderProgram.TEXCOORD_ATTRIBUTE + "0;\n" + "uniform mat4 u_projTrans;\n" + "varying vec4 v_color;\n"
				+ "varying vec2 v_texCoords;\n" + "\n" + "void main()\n" + "{\n" + " v_color = "
				+ ShaderProgram.COLOR_ATTRIBUTE + ";\n" + " v_texCoords = " + ShaderProgram.TEXCOORD_ATTRIBUTE + "0;\n"
				+ " gl_Position = u_projTrans * " + ShaderProgram.POSITION_ATTRIBUTE + ";\n" + "}\n";
		private static final String FRAGMENT_SHADER = "#ifdef GL_ES\n"
				+ "    #define LOWP lowp\n"
				+ "    precision mediump float;\n"
				+ "#else\n"
				+ "    #define LOWP\n"
				+ "#endif\n"
				+ "varying LOWP vec4 v_color;\n"
				+ "varying vec2 v_texCoords;\n"
				+ "uniform sampler2D u_texture;\n"
				+ "uniform float brightness;\n"
				+ "uniform float contrast;\n"
				+ "uniform float hue;\n"
				+ "vec3 rgb2hsv(vec3 c)\n"
				+ "{\n"
				+ "    vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);\n"
				+ "    vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));\n"
				+ "    vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));\n"
				+ "    float d = q.x - min(q.w, q.y);\n"
				+ "    float e = 1.0e-10;\n"
				+ "    return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);\n"
				+ "}\n"
				+ "vec3 hsv2rgb(vec3 c)\n"
				+ "{\n"
				+ "    vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);\n"
				+ "    vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);\n"
				+ "    return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);\n"
				+ "}\n"
				+ "void main()\n"
				+ "{\n"
				+ "    vec4 color = v_color * texture2D(u_texture, v_texCoords);\n"
				+ "    color.rgb /= color.a;\n"
				+ "    color.rgb = ((color.rgb - 0.5) * max(contrast, 0.0)) + 0.5;\n"
				+ "    color.rgb += brightness;\n"
				+ "    color.rgb *= color.a;\n"
				+ "    vec3 hsv = rgb2hsv(color.rgb);\n"
				+ "    hsv.x += hue;\n"
				+ "    vec3 rgb = hsv2rgb(hsv);\n"
				+ "    gl_FragColor = vec4(rgb.r, rgb.g, rgb.b, color.a);\n"
				+ " }";

		private static final String BRIGHTNESS_STRING_IN_SHADER = "brightness";
		private static final String CONTRAST_STRING_IN_SHADER = "contrast";
		private static final String HUE_STRING_IN_SHADER = "hue";

		public BrightnessContrastHueShader() {
			super(VERTEX_SHADER, FRAGMENT_SHADER);
			ShaderProgram.pedantic = false;
			if (isCompiled()) {
				begin();
				setUniformf(BRIGHTNESS_STRING_IN_SHADER, 0.0f);
				setUniformf(CONTRAST_STRING_IN_SHADER, 1.0f);
				setUniformf(HUE_STRING_IN_SHADER, 0.0f);
				end();
			}
		}

		public void setBrightness(float brightness) {
			begin();
			setUniformf(BRIGHTNESS_STRING_IN_SHADER, brightness - 1f);
			end();
		}

		public void setHue(float hue) {
			begin();
			setUniformf(HUE_STRING_IN_SHADER, hue);
			end();
		}

		public void setBrightnessAndHue(float brightness, float hue) {
			begin();
			setUniformf(BRIGHTNESS_STRING_IN_SHADER, brightness - 1f);
			setUniformf(HUE_STRING_IN_SHADER, hue);
			end();
		}

		private void uploadBrightnessAndHue(float brightness, float hue) {
			bind();
			setUniformf(BRIGHTNESS_STRING_IN_SHADER, brightness - 1f);
			setUniformf(CONTRAST_STRING_IN_SHADER, 1.0f);
			setUniformf(HUE_STRING_IN_SHADER, hue);
		}
	}
	private Polygon[] cachedCollisionPolygons = null;
    private static final class CachedOriginalPolygons {
        private final int[] key;
        private final Polygon[] polygons;

        private CachedOriginalPolygons(int[] key, Polygon[] polygons) {
            this.key = key;
            this.polygons = polygons;
        }
    }

    private transient CachedOriginalPolygons cachedHitboxPolygons;
    private transient CachedOriginalPolygons cachedTilemapPolygons;

    public Polygon[] getCurrentCollisionPolygon() {
        if (cachedCollisionPolygons != null && !collisionDirty.get()) {
            return cachedCollisionPolygons;
        }

        Polygon[] originalPolygons;
        if (getLookData2() == null) {
            originalPolygons = new Polygon[0];
        } else if (getLookData2() instanceof TilemapLookData) {
            originalPolygons = getTilemapPolygonsCached(getWidth(), getHeight());
        } else {
            LookData ld = getLookData2();
            Polygon[] fromBoxes = null;
            if (ld.isFullHitboxMode() && ld.hasCustomHitboxes()) {
                fromBoxes = getHitboxPolygonsCached(ld.getHitboxes(), getWidth(), getHeight());
            }
            if (fromBoxes != null) {
                originalPolygons = fromBoxes;
            } else {
                CollisionInformation collisionInformation = ld.getCollisionInformation();
                if (collisionInformation.collisionPolygons == null) {
                    collisionInformation.loadCollisionPolygon();
                }
                originalPolygons = collisionInformation.collisionPolygons;
            }
        }

        if (cachedCollisionPolygons == null || cachedCollisionPolygons.length != originalPolygons.length) {
            cachedCollisionPolygons = new Polygon[originalPolygons.length];
            for (int i = 0; i < originalPolygons.length; i++) {
                cachedCollisionPolygons[i] = new Polygon(originalPolygons[i].getVertices());
            }
        }

        for (int p = 0; p < cachedCollisionPolygons.length; p++) {
            Polygon poly = cachedCollisionPolygons[p];
            poly.setVertices(originalPolygons[p].getVertices());
            poly.setPosition(getX(), getY());
            poly.setRotation(getRotation());
            poly.setScale(getScaleX(), getScaleY());
            poly.setOrigin(getOriginX(), getOriginY());
        }

        collisionDirty.set(false);
        return cachedCollisionPolygons;
    }

    private Polygon[] getTilemapPolygonsCached(float w, float h) {
        CachedOriginalPolygons cached = cachedTilemapPolygons;
        if (cached != null
                && cached.key[0] == Float.floatToRawIntBits(w)
                && cached.key[1] == Float.floatToRawIntBits(h)) {
            return cached.polygons;
        }
        Polygon[] built = new Polygon[] {
                new Polygon(new float[] {0f, 0f, w, 0f, w, h, 0f, h})
        };
        cachedTilemapPolygons = new CachedOriginalPolygons(
                new int[] {Float.floatToRawIntBits(w), Float.floatToRawIntBits(h)}, built);
        return built;
    }

    private Polygon[] getHitboxPolygonsCached(List<HitboxData> boxes, float imgW, float imgH) {
        CachedOriginalPolygons cached = cachedHitboxPolygons;
        if (cached != null && hitboxPolygonsKeyMatches(cached.key, boxes, imgW, imgH)) {
            return cached.polygons;
        }
        Polygon[] built = CollisionInformation.buildPolygonsFromHitboxes(boxes, imgW, imgH);
        cachedHitboxPolygons = new CachedOriginalPolygons(
                buildHitboxPolygonsKey(boxes, imgW, imgH), built);
        return built;
    }

    private boolean hitboxPolygonsKeyMatches(int[] key, List<HitboxData> boxes,
            float imgW, float imgH) {
        int count = boxes == null ? 0 : boxes.size();
        if (key == null || key.length != 2 + count * 6
                || key[0] != Float.floatToRawIntBits(imgW)
                || key[1] != Float.floatToRawIntBits(imgH)) {
            return false;
        }
        int index = 2;
        if (boxes != null) {
            for (HitboxData hb : boxes) {
                if (hb == null) {
                    if (key[index] != 0) {
                        return false;
                    }
                } else if (key[index] != 1
                        || key[index + 1] != Float.floatToRawIntBits(hb.x)
                        || key[index + 2] != Float.floatToRawIntBits(hb.y)
                        || key[index + 3] != Float.floatToRawIntBits(hb.width)
                        || key[index + 4] != Float.floatToRawIntBits(hb.height)
                        || key[index + 5] != Float.floatToRawIntBits(hb.rotation)) {
                    return false;
                }
                index += 6;
            }
        }
        return true;
    }

    private int[] buildHitboxPolygonsKey(List<HitboxData> boxes, float imgW, float imgH) {
        int count = boxes == null ? 0 : boxes.size();
        int[] key = new int[2 + count * 6];
        key[0] = Float.floatToRawIntBits(imgW);
        key[1] = Float.floatToRawIntBits(imgH);
        int index = 2;
        if (boxes != null) {
            for (HitboxData hb : boxes) {
                if (hb != null) {
                    key[index] = 1;
                    key[index + 1] = Float.floatToRawIntBits(hb.x);
                    key[index + 2] = Float.floatToRawIntBits(hb.y);
                    key[index + 3] = Float.floatToRawIntBits(hb.width);
                    key[index + 4] = Float.floatToRawIntBits(hb.height);
                    key[index + 5] = Float.floatToRawIntBits(hb.rotation);
                }
                index += 6;
            }
        }
        return key;
    }

	void notifyAllWaiters() {
		for (Action action : getActions()) {
			if (action instanceof ScriptSequenceActionWithWaiter) {
				((ScriptSequenceActionWithWaiter) action).notifyWaiter();
			}
		}
	}

	public float getAlpha() {
		return alpha;
	}

	@VisibleForTesting
	public float getBrightness() {
		return brightness;
	}

	public void playGif(String fileName) {
		try {
			stopGif();
			byte[] data = Gdx.files.internal(fileName).readBytes();
			if (data == null || data.length == 0) {
				Log.w("Look", "GIF file is empty: " + fileName);
				return;
			}
			Movie movie = Movie.decodeByteArray(data, 0, data.length);
			if (movie == null || movie.width() <= 0 || movie.height() <= 0) {
				Log.w("Look", "Failed to decode GIF: " + fileName);
				return;
			}
			int gifWidth = movie.width();
			int gifHeight = movie.height();
			int movieDuration = movie.duration();
			if (movieDuration <= 0) movieDuration = 1000;

			int frameCount = Math.max(1, movieDuration / 100);
			gifFrames = new ArrayList<>(frameCount);
			Bitmap bitmap = Bitmap.createBitmap(gifWidth, gifHeight, Bitmap.Config.ARGB_8888);
			Canvas canvas = new Canvas(bitmap);
			Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

			for (int i = 0; i < frameCount; i++) {
				int timeMs = (i * movieDuration) / frameCount;
				movie.setTime(timeMs);
				canvas.drawColor(0, android.graphics.PorterDuff.Mode.CLEAR);
				movie.draw(canvas, 0, 0, paint);

				int[] pixels = new int[gifWidth * gifHeight];
				bitmap.getPixels(pixels, 0, gifWidth, 0, 0, gifWidth, gifHeight);

				Pixmap pixmap = new Pixmap(gifWidth, gifHeight, Pixmap.Format.RGBA8888);
				ByteBuffer buf = pixmap.getPixels();
				buf.clear();
				for (int pixel : pixels) {
					int a = (pixel >> 24) & 0xFF;
					int r = (pixel >> 16) & 0xFF;
					int g = (pixel >> 8) & 0xFF;
					int b = pixel & 0xFF;
					buf.put((byte) r);
					buf.put((byte) g);
					buf.put((byte) b);
					buf.put((byte) a);
				}
				buf.position(0);

				Texture texture = new Texture(pixmap);
				pixmap.dispose();
				float frameDuration = movieDuration / (float) frameCount / 1000f;
				gifFrames.add(new GifFrameData(new TextureRegion(texture), frameDuration));
			}
			bitmap.recycle();

			gifCurrentFrame = 0;
			gifFrameTimer = 0f;
			gifPlaying = true;
			applyGifFrame(0);
		} catch (Exception e) {
			Log.e("Look", "Failed to play GIF: " + fileName, e);
		}
	}

	public void stopGif() {
		gifPlaying = false;
		if (gifFrames != null) {
			for (GifFrameData frame : gifFrames) {
				if (frame.textureRegion != null && frame.textureRegion.getTexture() != null) {
					frame.textureRegion.getTexture().dispose();
				}
			}
			gifFrames.clear();
			gifFrames = null;
		}
		gifCurrentFrame = 0;
		gifFrameTimer = 0f;
	}

	public void playSpritesheet(int rows, int cols, int selectedRow, int framesCount, float speed) {
		stopSpritesheet();
		if (lookData == null) return;
		TextureRegion region = lookData.getTextureRegion();
		if (region == null) return;

		savedSpritesheetRegion = new TextureRegion(region);
		int frameW = region.getRegionWidth() / cols;
		int frameH = region.getRegionHeight() / rows;
		if (frameW <= 0 || frameH <= 0) return;
		int startX = region.getRegionX();
		int startY = region.getRegionY() + selectedRow * frameH;

		spritesheetFrames = new ArrayList<>(framesCount);
		for (int i = 0; i < framesCount; i++) {
			TextureRegion frame = new TextureRegion(region.getTexture(),
					startX + i * frameW, startY, frameW, frameH);
			spritesheetFrames.add(frame);
		}

		spritesheetCurrentFrame = 0;
		spritesheetFrameTimer = 0f;
		spritesheetSpeed = speed;
		spritesheetPlaying = true;
		applySpritesheetFrame(0);
	}

	public void stopSpritesheet() {
		spritesheetPlaying = false;
		spritesheetFrames = null;
		spritesheetCurrentFrame = 0;
		spritesheetFrameTimer = 0f;
		if (savedSpritesheetRegion != null && getDrawable() instanceof TextureRegionDrawable) {
			((TextureRegionDrawable) getDrawable()).setRegion(savedSpritesheetRegion);
		}
		savedSpritesheetRegion = null;
	}

	public void setCornerOffsets(float tlx, float tly, float trx, float tryVal, float brx, float bry, float blx, float bly) {
		cornerTLX = tlx;
		cornerTLY = tly;
		cornerTRX = trx;
		cornerTRY = tryVal;
		cornerBRX = brx;
		cornerBRY = bry;
		cornerBLX = blx;
		cornerBLY = bly;

		hasCornerOffsets = (tlx != 0f || tly != 0f || trx != 0f || tryVal != 0f
				|| brx != 0f || bry != 0f || blx != 0f || bly != 0f);
	}

	private void updateGifAnimation(float delta) {
		if (!gifPlaying || gifFrames == null || gifFrames.isEmpty()) return;
		gifFrameTimer += delta;
		GifFrameData frame = gifFrames.get(gifCurrentFrame);
		if (gifFrameTimer >= frame.duration) {
			gifFrameTimer -= frame.duration;
			gifCurrentFrame = (gifCurrentFrame + 1) % gifFrames.size();
			applyGifFrame(gifCurrentFrame);
		}
	}

	private void applyGifFrame(int index) {
		if (gifFrames == null || index < 0 || index >= gifFrames.size()) return;
		GifFrameData frame = gifFrames.get(index);
		if (getDrawable() instanceof TextureRegionDrawable) {
			((TextureRegionDrawable) getDrawable()).setRegion(frame.textureRegion);
		}
	}

	private void updateSpritesheetAnimation(float delta) {
		if (!spritesheetPlaying || spritesheetFrames == null || spritesheetFrames.isEmpty()) return;
		spritesheetFrameTimer += delta;
		if (spritesheetFrameTimer >= spritesheetSpeed) {
			spritesheetFrameTimer -= spritesheetSpeed;
			spritesheetCurrentFrame = (spritesheetCurrentFrame + 1) % spritesheetFrames.size();
			applySpritesheetFrame(spritesheetCurrentFrame);
		}
	}

	private void applySpritesheetFrame(int index) {
		if (spritesheetFrames == null || index < 0 || index >= spritesheetFrames.size()) return;
		if (getDrawable() instanceof TextureRegionDrawable) {
			((TextureRegionDrawable) getDrawable()).setRegion(spritesheetFrames.get(index));
		}
	}

	private static ShaderProgram cachedCornerShader;
	private static Mesh cachedCornerMesh;

	private static ShaderProgram getCornerShader() {
		if (cachedCornerShader == null) {
			cachedCornerShader = new ShaderProgram(CORNER_VERTEX_SHADER, CORNER_FRAGMENT_SHADER);
		}
		return cachedCornerShader;
	}

	private static Mesh getCornerMesh() {
		if (cachedCornerMesh == null) {
			short[] indices = {0, 1, 2, 2, 3, 0};
			cachedCornerMesh = new Mesh(true, 4, indices.length,
					new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"),
					new VertexAttribute(VertexAttributes.Usage.TextureCoordinates, 2, "a_texCoord0"));
			cachedCornerMesh.setIndices(indices);
		}
		return cachedCornerMesh;
	}

	private final transient Vector2 cornerTmp1 = new Vector2();
	private final transient Vector2 cornerTmp2 = new Vector2();
	private final transient Vector2 cornerTmp3 = new Vector2();
	private final transient Vector2 cornerTmp4 = new Vector2();
	private final transient Matrix4 cornerProjection = new Matrix4();
	private final transient float[] cornerVertices = new float[16];

	private boolean isIdentityTransform(Batch batch) {
		float[] val = batch.getTransformMatrix().val;
		return val[0] == 1f && val[5] == 1f && val[10] == 1f && val[15] == 1f
				&& val[1] == 0f && val[2] == 0f && val[3] == 0f
				&& val[4] == 0f && val[6] == 0f && val[7] == 0f
				&& val[8] == 0f && val[9] == 0f && val[11] == 0f
				&& val[12] == 0f && val[13] == 0f && val[14] == 0f;
	}

	private void drawCornerMesh(Batch batch) {
		Drawable drawable = getDrawable();
		if (drawable == null || !(drawable instanceof TextureRegionDrawable)) return;
		TextureRegion region = ((TextureRegionDrawable) drawable).getRegion();
		if (region == null || region.getTexture() == null) return;

		float w = getWidth();
		float h = getHeight();

		cornerTmp1.set(cornerTLX, cornerTLY);
		Vector2 tl = localToStageCoordinates(cornerTmp1);
		cornerTmp2.set(w + cornerTRX, cornerTRY);
		Vector2 tr = localToStageCoordinates(cornerTmp2);
		cornerTmp3.set(w + cornerBRX, cornerBRY);
		Vector2 br = localToStageCoordinates(cornerTmp3);
		cornerTmp4.set(cornerBLX, cornerBLY);
		Vector2 bl = localToStageCoordinates(cornerTmp4);

		float u = region.getU();
		float v = region.getV();
		float u2 = region.getU2();
		float v2 = region.getV2();

		boolean wasDrawing = batch.isDrawing();
		if (wasDrawing && alpha <= 1.0f
				&& batch.getBlendSrcFunc() == GL20.GL_SRC_ALPHA
				&& batch.getBlendDstFunc() == GL20.GL_ONE_MINUS_SRC_ALPHA
				&& isIdentityTransform(batch)) {
			clearEffectShader(batch);
			float colorBits = com.badlogic.gdx.graphics.Color.toFloatBits(1f, 1f, 1f, alpha);
			float[] vertices = new float[] {
					bl.x, bl.y, colorBits, u, v2,
					tl.x, tl.y, colorBits, u, v,
					tr.x, tr.y, colorBits, u2, v,
					br.x, br.y, colorBits, u2, v2
			};
			batch.draw(region.getTexture(), vertices, 0, vertices.length);
			return;
		}
		if (wasDrawing) batch.end();

		Matrix4 proj = cornerProjection.set(batch.getProjectionMatrix());
		ShaderProgram shader = getCornerShader();
		if (!shader.isCompiled()) {
			if (wasDrawing) batch.begin();
			return;
		}

		Mesh mesh = getCornerMesh();
		cornerVertices[0] = tl.x;
		cornerVertices[1] = tl.y;
		cornerVertices[2] = u;
		cornerVertices[3] = v;
		cornerVertices[4] = tr.x;
		cornerVertices[5] = tr.y;
		cornerVertices[6] = u2;
		cornerVertices[7] = v;
		cornerVertices[8] = br.x;
		cornerVertices[9] = br.y;
		cornerVertices[10] = u2;
		cornerVertices[11] = v2;
		cornerVertices[12] = bl.x;
		cornerVertices[13] = bl.y;
		cornerVertices[14] = u;
		cornerVertices[15] = v2;
		mesh.setVertices(cornerVertices);

		region.getTexture().bind();
		shader.bind();
		shader.setUniformMatrix("u_projTrans", proj);
		shader.setUniformf("u_alpha", alpha);
		shader.setUniformi("u_texture", 0);
		mesh.render(shader, GL20.GL_TRIANGLES);

		if (wasDrawing) batch.begin();
	}
}
