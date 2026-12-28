/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2023 The Catrobat Team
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
package org.catrobat.catroid.stage;

import android.util.Log;
import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.assets.loaders.ModelLoader;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelBatch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.glutils.HdpiMode;
import com.badlogic.gdx.graphics.glutils.HdpiUtils;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Scaling;
import com.badlogic.gdx.utils.ScreenUtils;
import com.badlogic.gdx.utils.viewport.ExtendViewport;
import com.badlogic.gdx.utils.viewport.ScalingViewport;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.crashinvaders.vfx.VfxManager;
import com.crashinvaders.vfx.effects.BloomEffect;
import com.crashinvaders.vfx.effects.ChainVfxEffect;
import com.crashinvaders.vfx.effects.FxaaEffect;
import com.danvexteam.lunoscript_annotations.LunoClass;
import com.gaurav.avnc.vnc.VncClient;
import com.google.common.collect.Multimap;

import org.catrobat.catroid.BuildConfig;
import org.catrobat.catroid.CatroidApplication;
import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.camera.CameraManager;
import org.catrobat.catroid.common.LookData;
import org.catrobat.catroid.common.ScreenModes;
import org.catrobat.catroid.common.ScreenValues;
import org.catrobat.catroid.admob.AdMobManager;
import org.catrobat.catroid.common.ThreadScheduler;
import org.catrobat.catroid.common.TilemapLookData;
import org.catrobat.catroid.common.atlas.LookAtlas;
import org.catrobat.catroid.neo3d.Neo3DFacade;
import org.catrobat.catroid.content.EventWrapper;
import org.catrobat.catroid.content.ExitProjectScript;
import org.catrobat.catroid.content.GlobalManager;
import org.catrobat.catroid.content.Look;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.RenderTexture;
import org.catrobat.catroid.content.RenderTextureManager;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.content.Script;
import org.catrobat.catroid.content.SoundBackup;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.TouchingSpriteTrigger;
import org.catrobat.catroid.content.VmMonitorActor;
import org.catrobat.catroid.content.NetworkEventDelivery;
import org.catrobat.catroid.content.actions.SceneFileAction;
import org.catrobat.catroid.particles.ParticleManager;
import org.catrobat.catroid.io.ProjectPreload;
import org.catrobat.catroid.content.XmlHeader;
import org.catrobat.catroid.content.actions.ScriptSequenceAction;
import org.catrobat.catroid.content.eventids.EventId;
import org.catrobat.catroid.content.tilemap.TilemapRuntimeManager;
import org.catrobat.catroid.content.eventids.GamepadEventId;
import org.catrobat.catroid.content.eventids.MouseButtonEventId;
import org.catrobat.catroid.embroidery.DSTPatternManager;
import org.catrobat.catroid.embroidery.EmbroideryPatternManager;
import org.catrobat.catroid.fast2d.FastTwoDManager;
import org.catrobat.catroid.twodlight.LightManager2D;
import org.catrobat.catroid.twodlight.LightmapRenderer;
import org.catrobat.catroid.audio.AudioServiceHolder;
import org.catrobat.catroid.audio.MidiServiceHolder;
import org.catrobat.catroid.content.PathfindingManager;
import org.catrobat.catroid.content.TransitionManager;
import org.catrobat.catroid.content.TransitionType;
import org.catrobat.catroid.formulaeditor.SensorHandler;
import org.catrobat.catroid.formulaeditor.UserDataWrapper;
import org.catrobat.catroid.io.SoundCacheManager;
import org.catrobat.catroid.io.SoundManager;
import org.catrobat.catroid.physics.PhysicsDebugSettings;
import org.catrobat.catroid.physics.PhysicsLook;
import org.catrobat.catroid.physics.IPhysicsObject;
import org.catrobat.catroid.physics.IPhysicsWorld;
import org.catrobat.catroid.physics.PhysicsObject;
import org.catrobat.catroid.physics.PhysicsWorld;
import org.catrobat.catroid.physics.shapebuilder.PhysicsShapeBuilder;
import org.catrobat.catroid.pocketmusic.mididriver.MidiSoundManager;
import org.catrobat.catroid.raptor.SceneManager;
import org.catrobat.catroid.raptor.ThreeDManager;
import org.catrobat.catroid.sensing.CollisionDetection;
import org.catrobat.catroid.sensing.ColorAtXYDetection;
import org.catrobat.catroid.ui.MainMenuActivity;
import org.catrobat.catroid.ui.dialogs.DebugMenuManager;
import org.catrobat.catroid.ui.dialogs.StageDialog;
import org.catrobat.catroid.ui.recyclerview.controller.SpriteController;
import org.catrobat.catroid.utils.GlobalShaderManager;
import org.catrobat.catroid.utils.ModelPathProcessor;
import org.catrobat.catroid.utils.PerformanceTracker;
import org.catrobat.catroid.utils.Resolution;
import org.catrobat.catroid.utils.TouchUtil;
import org.catrobat.catroid.utils.VibrationManager;
import org.catrobat.catroid.utils.lunoscript.RenderManager;
import org.catrobat.catroid.virtualmachine.VirtualMachineManager;
import org.catrobat.catroid.web.WebConnectionHolder;

import java.io.File;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.function.Supplier;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import kotlinx.coroutines.GlobalScope;

import static org.catrobat.catroid.common.Constants.SCREENSHOT_AUTOMATIC_FILE_NAME;
import static org.catrobat.catroid.common.Constants.SCREENSHOT_MANUAL_FILE_NAME;
import static org.koin.java.KoinJavaComponent.get;

@LunoClass
public class StageListener implements ApplicationListener {

	private static final String TAG = StageListener.class.getSimpleName();
	private int actExceptionLogCounter = 0;

	private final double MAX_ACCUMULATOR = 0.25;

	private static final int AXIS_WIDTH = 4;
	private static final float DELTA_ACTIONS_DIVIDER_MAXIMUM = 10f;
	private static final int ACTIONS_COMPUTATION_TIME_MAXIMUM = 8;
	private static final float AXIS_FONT_SIZE_SCALE_FACTOR = 0.025f;

	private float deltaActionTimeDivisor = 10f;

	private Stage stage = null;
	private Stage uiStage = null;
	private volatile boolean paused = true;
	private volatile boolean menuPaused;
	private android.os.Handler redrawHandler;
	private com.badlogic.gdx.Graphics limitedGraphics;
	private final Runnable redrawPausedFrame = this::requestPausedFrame;
	private boolean globalScriptsStarted = false;
	private boolean finished = false;
	private volatile boolean reloadProject = false;
	private boolean preloading = false;
	private boolean preloaded;
	public boolean firstFrameDrawn = false;
	private SystemLoadingActor systemLoadingActor = null;
	private List<Sprite> globalSceneSprites = new java.util.ArrayList<>();

	private static final int INIT_BATCH_SIZE = 50;
	private int progressiveInitIndex = 0;
	private boolean progressiveInitActive = false;
	private List<Sprite> progressiveInitSprites = null;
	private List<Sprite> progressiveGlobalSprites = null;
	private ProjectPreload pixmapPreloader;

	private boolean makeScreenshot = false;
	private int screenshotWidth;
	private int screenshotHeight;
	private int screenshotX;
	private int screenshotY;

	private Project project;
	private Scene scene;

	private IPhysicsWorld physicsWorld;
	private final java.util.Set<IPhysicsWorld> retiredWorlds = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

	private OrthographicCamera camera;
	private OrthographicCamera uiCamera;
	private Batch batch = null;
	private BitmapFont font;
	private Passepartout passepartout;
	private Viewport viewPort;
	public ShapeRenderer shapeRenderer;
	private PenActor penActor;
	private PlotActor plotActor;
	public EmbroideryPatternManager embroideryPatternManager;
	public WebConnectionHolder webConnectionHolder;

	private StageSprites sprites;
	final DrawingParticipants drawing = new DrawingParticipants();
	private int spritesVersion;
	public CameraPositioner cameraPositioner;

	private float virtualWidthHalf;
	private float virtualHeightHalf;
	private float virtualWidth;
	private float virtualHeight;

	private float time = 0f;

	private Texture axes;

	private boolean makeTestPixels = false;
	private CountDownLatch testPixelsLatch;
	private byte[] testPixels;
	private int testX = 0;
	private int testY = 0;
	private int testWidth = 0;
	private int testHeight = 0;

	private StageDialog stageDialog;

	private Resolution maxViewPort = null;
	private Viewport uiViewPort;

	private float cameraRotation = 0f;

	private final ScreenShakeController screenShake = new ScreenShakeController();

    public FastTwoDManager fastTwoDManager;
    public PathfindingManager pathfindingManager;
    public TransitionManager transitionManager;
    public LightManager2D lightManager2D;
    private LightmapRenderer lightmapRenderer;

    public java.util.List<Sprite> getSpritesForLightProxies() {
        return sprites;
    }
    private final float[] lightSpritePosition = new float[2];
    private final LightManager2D.SpritePositionProvider lightSpritePositions =
            new LightManager2D.SpritePositionProvider() {
                @Override
                public float[] getSpritePosition(String spriteName) {
                    if (spriteName == null || sprites == null) {
                        return null;
                    }
                    for (Sprite sprite : sprites) {
                        if (sprite != null && spriteName.equals(sprite.getName())
                                && sprite.look != null) {
                            lightSpritePosition[0] =
                                    sprite.look.getXInUserInterfaceDimensionUnit();
                            lightSpritePosition[1] =
                                    sprite.look.getYInUserInterfaceDimensionUnit();
                            return lightSpritePosition;
                        }
                    }
                    return null;
                }
            };
    public boolean isBackgroundModeEnabled = false;

    private final List<ScriptSequenceAction> beforeUpdateActions = new ArrayList<>();
    private boolean hasBeforeUpdateScripts = false;
    private volatile boolean beforeUpdateCacheDirty = false;
    private int beforeUpdateSpriteActionCount = 0;
    private final List<Sprite> pendingBeforeAdded = new ArrayList<>();
    private final List<Sprite> pendingBeforeRemoved = new ArrayList<>();

    private final List<ScriptSequenceAction> afterUpdateActions = new ArrayList<>();
    private boolean hasAfterUpdateScripts = false;
    private volatile boolean afterUpdateCacheDirty = false;
    private int afterUpdateSpriteActionCount = 0;
    private final List<Sprite> pendingAfterAdded = new ArrayList<>();
    private final List<Sprite> pendingAfterRemoved = new ArrayList<>();

    private void markBeforeUpdateCacheDirty() {
        beforeUpdateCacheDirty = true;
    }

    private void markAfterUpdateCacheDirty() {
        afterUpdateCacheDirty = true;
    }

    private void rebuildDirtyCachesIfNeeded() {
        if (beforeUpdateCacheDirty) {
            cacheBeforeUpdateScripts();
            beforeUpdateCacheDirty = false;
        } else if (!pendingBeforeAdded.isEmpty() || !pendingBeforeRemoved.isEmpty()) {
            applyPendingBeforeUpdateChanges();
        }
        if (afterUpdateCacheDirty) {
            cacheAfterUpdateScripts();
            afterUpdateCacheDirty = false;
        } else if (!pendingAfterAdded.isEmpty() || !pendingAfterRemoved.isEmpty()) {
            applyPendingAfterUpdateChanges();
        }
    }

    private void applyPendingBeforeUpdateChanges() {
        for (int i = 0; i < pendingBeforeAdded.size(); i++) {
            Sprite sprite = pendingBeforeAdded.get(i);
            for (Script script : sprite.getScriptList()) {
                if (script instanceof org.catrobat.catroid.content.BeforeUpdateScript && !script.isCommentedOut()) {
                    ScriptSequenceAction action = sprite.createSequenceAction(script);
                    action.setActor(sprite.look);
                    beforeUpdateActions.add(beforeUpdateSpriteActionCount, action);
                    beforeUpdateSpriteActionCount++;
                }
            }
        }
        pendingBeforeAdded.clear();
        if (!pendingBeforeRemoved.isEmpty()) {
            java.util.IdentityHashMap<Actor, Boolean> removedLooks = new java.util.IdentityHashMap<>();
            for (int i = 0; i < pendingBeforeRemoved.size(); i++) {
                removedLooks.put(pendingBeforeRemoved.get(i).look, Boolean.TRUE);
            }
            int globalCount = beforeUpdateActions.size() - beforeUpdateSpriteActionCount;
            int write = 0;
            for (int read = 0; read < beforeUpdateSpriteActionCount; read++) {
                ScriptSequenceAction action = beforeUpdateActions.get(read);
                if (!removedLooks.containsKey(action.getActor())) {
                    beforeUpdateActions.set(write, action);
                    write++;
                }
            }
            for (int read = beforeUpdateSpriteActionCount; read < beforeUpdateActions.size(); read++) {
                beforeUpdateActions.set(write, beforeUpdateActions.get(read));
                write++;
            }
            beforeUpdateActions.subList(write, beforeUpdateActions.size()).clear();
            beforeUpdateSpriteActionCount = write - globalCount;
            pendingBeforeRemoved.clear();
        }
        hasBeforeUpdateScripts = !beforeUpdateActions.isEmpty();
    }

    private void applyPendingAfterUpdateChanges() {
        for (int i = 0; i < pendingAfterAdded.size(); i++) {
            Sprite sprite = pendingAfterAdded.get(i);
            for (Script script : sprite.getScriptList()) {
                if (script instanceof org.catrobat.catroid.content.AfterUpdateScript && !script.isCommentedOut()) {
                    ScriptSequenceAction action = sprite.createSequenceAction(script);
                    action.setActor(sprite.look);
                    afterUpdateActions.add(afterUpdateSpriteActionCount, action);
                    afterUpdateSpriteActionCount++;
                }
            }
        }
        pendingAfterAdded.clear();
        if (!pendingAfterRemoved.isEmpty()) {
            java.util.IdentityHashMap<Actor, Boolean> removedLooks = new java.util.IdentityHashMap<>();
            for (int i = 0; i < pendingAfterRemoved.size(); i++) {
                removedLooks.put(pendingAfterRemoved.get(i).look, Boolean.TRUE);
            }
            int globalCount = afterUpdateActions.size() - afterUpdateSpriteActionCount;
            int write = 0;
            for (int read = 0; read < afterUpdateSpriteActionCount; read++) {
                ScriptSequenceAction action = afterUpdateActions.get(read);
                if (!removedLooks.containsKey(action.getActor())) {
                    afterUpdateActions.set(write, action);
                    write++;
                }
            }
            for (int read = afterUpdateSpriteActionCount; read < afterUpdateActions.size(); read++) {
                afterUpdateActions.set(write, afterUpdateActions.get(read));
                write++;
            }
            afterUpdateActions.subList(write, afterUpdateActions.size()).clear();
            afterUpdateSpriteActionCount = write - globalCount;
            pendingAfterRemoved.clear();
        }
        hasAfterUpdateScripts = !afterUpdateActions.isEmpty();
    }

    private void queueBeforeUpdateAdded(Sprite sprite) {
        if (sprite.containsBeforeUpdateScript()) {
            pendingBeforeAdded.add(sprite);
        }
    }

    private void queueAfterUpdateAdded(Sprite sprite) {
        if (sprite.containsAfterUpdateScript()) {
            pendingAfterAdded.add(sprite);
        }
    }

    private void queueBeforeUpdateRemoved(Sprite sprite) {
        if (!pendingBeforeAdded.remove(sprite) && sprite.containsBeforeUpdateScript()) {
            pendingBeforeRemoved.add(sprite);
        }
    }

    private void queueAfterUpdateRemoved(Sprite sprite) {
        if (!pendingAfterAdded.remove(sprite) && sprite.containsAfterUpdateScript()) {
            pendingAfterRemoved.add(sprite);
        }
    }

    private void cacheBeforeUpdateScripts() {
        beforeUpdateActions.clear();
        pendingBeforeAdded.clear();
        pendingBeforeRemoved.clear();
        beforeUpdateSpriteActionCount = 0;
        hasBeforeUpdateScripts = false;
        if (sprites == null) return;

        for (Sprite sprite : sprites) {
            if (globalSceneSprites.contains(sprite)) continue;
            for (Script script : sprite.getScriptList()) {
                if (script instanceof org.catrobat.catroid.content.BeforeUpdateScript && !script.isCommentedOut()) {
                    ScriptSequenceAction action = sprite.createSequenceAction(script);
                    action.setActor(sprite.look);
                    beforeUpdateActions.add(action);
                }
            }
        }
        beforeUpdateSpriteActionCount = beforeUpdateActions.size();
        for (Sprite sprite : globalSceneSprites) {
            for (Script script : sprite.getScriptList()) {
                if (script instanceof org.catrobat.catroid.content.BeforeUpdateScript && !script.isCommentedOut()) {
                    ScriptSequenceAction action = sprite.createSequenceAction(script);
                    action.setActor(sprite.look);
                    beforeUpdateActions.add(action);
                }
            }
        }
        hasBeforeUpdateScripts = !beforeUpdateActions.isEmpty();
    }

    private void cacheAfterUpdateScripts() {
        afterUpdateActions.clear();
        pendingAfterAdded.clear();
        pendingAfterRemoved.clear();
        afterUpdateSpriteActionCount = 0;
        hasAfterUpdateScripts = false;
        if (sprites == null) return;

        for (Sprite sprite : sprites) {
            if (globalSceneSprites.contains(sprite)) continue;
            for (Script script : sprite.getScriptList()) {
                if (script instanceof org.catrobat.catroid.content.AfterUpdateScript && !script.isCommentedOut()) {
                    ScriptSequenceAction action = sprite.createSequenceAction(script);
                    action.setActor(sprite.look);
                    afterUpdateActions.add(action);
                }
            }
        }
        afterUpdateSpriteActionCount = afterUpdateActions.size();
        for (Sprite sprite : globalSceneSprites) {
            for (Script script : sprite.getScriptList()) {
                if (script instanceof org.catrobat.catroid.content.AfterUpdateScript && !script.isCommentedOut()) {
                    ScriptSequenceAction action = sprite.createSequenceAction(script);
                    action.setActor(sprite.look);
                    afterUpdateActions.add(action);
                }
            }
        }
        hasAfterUpdateScripts = !afterUpdateActions.isEmpty();
    }

    private void executeBeforeUpdateScripts(float delta) {
        for (int i = 0; i < beforeUpdateActions.size(); i++) {
            ScriptSequenceAction action = beforeUpdateActions.get(i);
            action.restart();

            int iterations = 0;
            while (iterations < 10000) {
                if (action.act(delta)) {
                    break;
                }
                iterations++;
            }
        }
    }

    private void executeAfterUpdateScripts(float delta) {
        for (int i = 0; i < afterUpdateActions.size(); i++) {
            ScriptSequenceAction action = afterUpdateActions.get(i);
            action.restart();

            int iterations = 0;
            while (iterations < 10000) {
                if (action.act(delta)) {
                    break;
                }
                iterations++;
            }
        }
    }

	public void setMaxViewPort(Resolution maxViewPort) {
		this.maxViewPort = maxViewPort;
	}

	public boolean axesOn = false;
	private static final Color AXIS_COLOR = new Color(0xff000cff);

	private static final int Z_LAYER_PEN_ACTOR = 1;
	private static final int Z_LAYER_EMBROIDERY_ACTOR = 2;

	private final java.util.concurrent.atomic.AtomicInteger cloneCounter = new java.util.concurrent.atomic.AtomicInteger(1);
	private final Map<Integer, Sprite> clonesByIndex = new HashMap<>();
	private final Map<String, List<Sprite>> clonesByBaseName = new HashMap<>();
	private final Map<Sprite, List<Sprite>> spriteAndClonesCache = new java.util.IdentityHashMap<>();
	private volatile boolean clonesCacheDirty = true;
	private volatile int clonesCacheSpritesSize = -1;
	private final SpriteController spriteController = new SpriteController();

	private String lastFragmentShaderCode = null;

	private final String POST_PROCESS_VERTEX_SHADER = ""
			+ "attribute vec4 a_position;\n"
			+ "attribute vec2 a_texCoord0;\n"
			+ "varying vec2 v_texCoords;\n"
			+ "\n"
			+ "void main()\n"
			+ "{\n"
			+ "    v_texCoords = a_texCoord0;\n"
			+ "    gl_Position = a_position;\n"
			+ "}\n";

	private Map<String, StageBackup> stageBackupMap = new HashMap<>();

	private InputListener inputListener = null;

	private Map<Sprite, ShowBubbleActor> bubbleActorMap = new HashMap<>();
	private String screenshotName;
	private ScreenshotSaverCallback screenshotSaverCallback = null;
	private ScreenshotSaver screenshotSaver;


	private final Supplier<ThreeDManager> threeDFactory;
	private Thread renderThread;
	private volatile ThreeDManager threeDManager;
	private SceneManager sceneManager;
	private volatile boolean threeDInitFailed;

	private String neo3DSceneId;
	private float neo3DLastDragX;
	private float neo3DLastDragY;
	private boolean neo3DHasDragPosition;
	private final java.util.Map<org.catrobat.catroid.content.Script, Boolean> neo3DTouchFired =
			new java.util.HashMap<>();
	private final java.util.Map<org.catrobat.catroid.content.Script, Boolean> neo3DRayHitFired =
			new java.util.HashMap<>();
	private final java.util.Map<org.catrobat.catroid.content.Script, Boolean> neo3DCollisionFired =
			new java.util.HashMap<>();

	public ThreeDManager getThreeDManager() {
		ThreeDManager current = threeDManager;
		if (current != null) {
			return current.isInitialized() && !current.isDisposed() ? current : null;
		}
		if (Thread.currentThread() != renderThread || threeDInitFailed || !ThreeDManager.isGraphicsContextUsable()) {
			return null;
		}
		try {
			current = threeDFactory.get();
			current.init();
			if (!current.isInitialized() || current.isDisposed()) {
				threeDInitFailed = current.isDisposed() || ThreeDManager.isGraphicsContextUsable();
				return null;
			}
			sceneManager = new SceneManager(current);
			threeDManager = current;
			return current;
		} catch (Throwable t) {
			threeDInitFailed = true;
			Log.e(TAG, "3D engine initialization failed", t);
			return null;
		} finally {
			if (current != null && current != threeDManager) {
				disposeThreeDManager(current);
			}
		}
	}

	public boolean isThreeDInitializationFailed() {
		return threeDInitFailed;
	}

	public SceneManager getSceneManager() {
		return getThreeDManager() == null ? null : sceneManager;
	}

	private static void disposeThreeDManager(ThreeDManager manager) {
		try {
			if (!manager.isDisposed()) manager.dispose();
		} catch (Throwable t) {
			Log.e(TAG, "3D engine disposal failed", t);
		}
	}

	private void releaseThreeD() {
		if (threeDManager != null) {
			try {
				for (RenderTexture target : RenderTextureManager.INSTANCE.getRenderTextures().values()) {
					if (target.getPipelineOwner() == threeDManager) target.releasePipeline();
				}
			} catch (RuntimeException e) {
				Log.e(TAG, "3D buffer pipeline release failed", e);
			} finally {
				disposeThreeDManager(threeDManager);
			}
		}
		sceneManager = null;
		threeDManager = null;
		threeDInitFailed = false;
	}

	private void releaseProjectRendering() {
		try {
			RenderTextureManager.INSTANCE.clearAll();
		} catch (RuntimeException e) {
			Log.e(TAG, "Render target disposal failed", e);
		} finally {
			releaseThreeD();
		}
	}

	private com.badlogic.gdx.graphics.g3d.Environment environment;

	private InputMultiplexer inputMultiplexer;

	private Mesh vmScreenMesh;
	private float vmX, vmY, vmWidth, vmHeight;
	private boolean vmDefaultsInitialized = false;
	private int lastBatchTotalRenderCalls = 0;
	private long lastRenderEndNs = 0L;
	private final long[] profileSections = new long[PerformanceTracker.SECTION_COUNT];

    private final com.badlogic.gdx.utils.StringBuilder debugTextBuilder = new com.badlogic.gdx.utils.StringBuilder();
	private final GlyphLayout axisLayout = new GlyphLayout();

	public StageListener() {
		this(ThreeDManager::new);
	}

	@VisibleForTesting
	StageListener(Supplier<ThreeDManager> threeDFactory) {
		this.threeDFactory = threeDFactory;
		webConnectionHolder = new WebConnectionHolder();
		StageListenerHolder.INSTANCE.setListener(this);
	}

	private ShaderProgram vncSwizzleShader;

	@Override
	public void create() {
		renderThread = Thread.currentThread();
		releaseThreeD();
		deltaActionTimeDivisor = 10f;
		resetPreload();

        stage = null;
        uiStage = null;

		Look.invalidateEffectShaderUniforms();
		shapeRenderer = new ShapeRenderer();

		project = ProjectManager.getInstance().getCurrentProject();
		scene = ProjectManager.getInstance().getCurrentlyPlayingScene();

		setupNeo3DEngine();

		if (stage == null) {
			createNewStage();
			Gdx.input.setInputProcessor(inputMultiplexer);
		} else {
			stage.getRoot().clear();
			uiStage.getRoot().clear();
		}
		pinnedSpriteWorldPositions.clear();
		org.catrobat.catroid.content.UserVarsManager.INSTANCE.clearVars();
		initScreenMode();
		initStageInputListener();
		screenshotSaver = new ScreenshotSaver(Gdx.files, getScreenshotPath(), screenshotWidth,
				screenshotHeight);

		font = getLabelFont(project);

		resetStagePhysics();
		if (lightManager2D != null) {
			lightManager2D.clear();
		}
		if (lightmapRenderer != null) {
			lightmapRenderer.dropProxies();
		}
		sprites = new StageSprites(scene.getSpriteList());
		spritesVersion++;
		invalidateClonesCache();
		loadGlobalSprites();
		LookAtlas.onSceneStart();
		Sprite.recalculateLookListener(sprites);

		resetConditionScriptTriggers();

		for (Sprite sprite : sprites) {
			sprite.initTouchingSpriteTriggers();
			sprite.initIntervalScriptTriggers();
		}

		embroideryPatternManager = new DSTPatternManager();
		initActors(sprites);
		NetworkEventDelivery.enterScene(this, project, scene);
		cacheBeforeUpdateScripts();
		cacheAfterUpdateScripts();

		SoundCacheManager.getInstance().initialize();

		RenderManager.INSTANCE.initialize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());

		Gdx.app.log("CacheWarming", "Starting asset pre-loading...");
		int totalLooks = 0;
		for (Sprite sprite : sprites) {
			if (sprite.getLookList() != null) {
				totalLooks += sprite.getLookList().size();
			}
		}
		StageActivity stageActivity = StageActivity.activeStageActivity.get();
		if (stageActivity != null) {
			stageActivity.updatePrecompileProgress(0, totalLooks);
		}
		int lookCounter = 0;
		for (Sprite sprite : sprites) {
			if (stageActivity != null) {
				stageActivity.updatePrecompileStatus(sprite.getName());
			}
			if (sprite.getLookList() != null) {
				for (LookData lookData : sprite.getLookList()) {
					if (lookData != null && !(lookData instanceof TilemapLookData)) {

						lookData.getCollisionInformation().loadCollisionPolygon();
					}
					lookCounter++;
					if (stageActivity != null) {
						stageActivity.updatePrecompileProgress(lookCounter, totalLooks);
					}
				}
			}


		}
		Gdx.app.log("CacheWarming", "Pre-loading finished.");

		passepartout = new Passepartout(
				ScreenValues.currentScreenResolution.getWidth(),
				ScreenValues.currentScreenResolution.getHeight(),
				maxViewPort.getWidth(),
				maxViewPort.getHeight(),
				virtualWidth,
				virtualHeight);


		axes = new Texture(Gdx.files.internal("stage/red_pixel.bmp"));

		if (!vmDefaultsInitialized) {
			vmDefaultsInitialized = true;

			vmWidth = virtualWidth;
			vmHeight = virtualHeight;
			vmX = -virtualWidthHalf;
			vmY = -virtualHeightHalf;
		}

		try {


			String vertexShader = "attribute vec4 " + ShaderProgram.POSITION_ATTRIBUTE + ";\n"
					+ "attribute vec4 " + ShaderProgram.COLOR_ATTRIBUTE + ";\n"
					+ "attribute vec2 " + ShaderProgram.TEXCOORD_ATTRIBUTE + "0;\n"
					+ "uniform mat4 u_projTrans;\n"
					+ "varying vec4 v_color;\n"
					+ "varying vec2 v_texCoords;\n"
					+ "\n"
					+ "void main()\n"
					+ "{\n"
					+ "   v_color = " + ShaderProgram.COLOR_ATTRIBUTE + ";\n"
					+ "   v_texCoords = " + ShaderProgram.TEXCOORD_ATTRIBUTE + "0;\n"
					+ "   gl_Position =  u_projTrans * " + ShaderProgram.POSITION_ATTRIBUTE + ";\n"
					+ "}\n";


			String fragmentShader = "#ifdef GL_ES\n"
					+ "precision mediump float;\n"
					+ "#endif\n"
					+ "varying vec4 v_color;\n"
					+ "varying vec2 v_texCoords;\n"
					+ "uniform sampler2D u_texture;\n"
					+ "void main()\n"
					+ "{\n"
					+ "  vec4 tex = texture2D(u_texture, v_texCoords);\n"
					+ "  gl_FragColor = v_color * vec4(tex.b, tex.g, tex.r, tex.a);\n"
					+ "}";

			vncSwizzleShader = new ShaderProgram(vertexShader, fragmentShader);

			if (!vncSwizzleShader.isCompiled()) {
								Log.e("SHADER_ERROR", "Error compiling shader: " + vncSwizzleShader.getLog());
			}

			if (!vncSwizzleShader.isCompiled()) {
								Log.e("SHADER_ERROR", "VNC Swizzle Shader failed to compile: " + vncSwizzleShader.getLog());
			} else {
								Log.i("SHADER_INFO", "VNC Swizzle Shader compiled successfully.");
			}
		} catch (Exception e) {
						Log.e("SHADER_ERROR", "Could not load VNC Swizzle Shader files", e);
		}

		StageActivity.runOnMainThread(new Runnable() {
			@Override
			public void run() {
				StageActivity activity = StageActivity.activeStageActivity.get();
				if (activity != null) {
					activity.hidePrecompileOverlay();
				}
			}
		});
	}

	public void setCameraPosition(float x, float y) {
		if (camera != null) {
			camera.position.set(x, y, 0);
		}
	}

	public void setCameraZoom(float zoom) {
		if (camera != null && zoom > 0) {
			camera.zoom = zoom;
		}
	}

	public void setCameraRotation(float degrees) {
		if (camera != null) {

			camera.rotate(cameraRotation - degrees);
			cameraRotation = degrees;
		}
	}

	public float getCameraPositionX() {
		return camera != null ? camera.position.x : 0f;
	}

	public float getCameraPositionY() {
		return camera != null ? camera.position.y : 0f;
	}

	public float getCameraZoom() {
		return camera != null ? camera.zoom : 1.0f;
	}

	public float getCameraRotation() {
		return cameraRotation;
	}

	public void startScreenShake(float intensity, float duration) {
		screenShake.start(intensity, duration);
	}

	private String cameraFollowSpriteName = null;
	private float cameraFollowSmooth = 0f;
	private float cameraFollowUserOffsetX = 0f;
	private float cameraFollowUserOffsetY = 0f;
	private float cameraFollowLockX = 0f;
	private float cameraFollowLockY = 0f;

	public void setCameraFollow(String spriteName, float smooth, float offsetX, float offsetY) {
		this.cameraFollowSpriteName = spriteName;
		this.cameraFollowSmooth = Math.max(0f, Math.min(100f, smooth));
		this.cameraFollowUserOffsetX = offsetX;
		this.cameraFollowUserOffsetY = offsetY;
		this.cameraFollowSkipped = false;
		if (camera != null && spriteName != null) {
			Sprite target = findStageSpriteByName(spriteName);
			if (target != null) {
				cameraFollowLockX = camera.position.x - target.look.getX();
				cameraFollowLockY = camera.position.y - target.look.getY();
			}
		}
	}

	public void clearCameraFollow() {
		cameraFollowSpriteName = null;
		cameraFollowSkipped = false;
	}

	private boolean cameraBoundsEnabled = false;
	private float cameraBoundsMinX = 0f;
	private float cameraBoundsMinY = 0f;
	private float cameraBoundsMaxX = 0f;
	private float cameraBoundsMaxY = 0f;

	public void setCameraBounds(float minX, float minY, float maxX, float maxY) {
		this.cameraBoundsEnabled = true;
		this.cameraBoundsMinX = Math.min(minX, maxX);
		this.cameraBoundsMaxX = Math.max(minX, maxX);
		this.cameraBoundsMinY = Math.min(minY, maxY);
		this.cameraBoundsMaxY = Math.max(minY, maxY);
	}

	public void clearCameraBounds() {
		cameraBoundsEnabled = false;
	}

	private Sprite findStageSpriteByName(String name) {
		if (name == null || sprites == null) {
			return null;
		}
		for (Sprite candidate : sprites) {
			if (name.equals(candidate.getName())) {
				return candidate;
			}
		}
		return null;
	}

	private float[] computeCameraFollowDelta(float deltaTime) {
		if (camera == null || cameraFollowSpriteName == null) {
			return null;
		}
		Sprite target = findStageSpriteByName(cameraFollowSpriteName);
		if (target == null) {
			return null;
		}
		if (target.look != null && target.look.getStage() == uiStage && uiStage != null) {
			cameraFollowSkipped = true;
			return null;
		}
		if (target.look == null || !target.look.isVisible() || !isTargetWithinCameraView(target)) {
			cameraFollowSkipped = true;
			return null;
		}
		if (cameraFollowSkipped) {
			cameraFollowLockX = camera.position.x - target.look.getX();
			cameraFollowLockY = camera.position.y - target.look.getY();
			cameraFollowSkipped = false;
		}
		float desiredX = target.look.getX() + cameraFollowLockX + cameraFollowUserOffsetX;
		float desiredY = target.look.getY() + cameraFollowLockY + cameraFollowUserOffsetY;
		float blend;
		if (cameraFollowSmooth <= 0f) {
			blend = 1f;
		} else {
			double smoothTime = Math.max(cameraFollowSmooth / 100.0, 0.0001);
			blend = (float) (1.0 - Math.exp(-deltaTime / smoothTime));
		}
		float newX = camera.position.x + (desiredX - camera.position.x) * blend;
		float newY = camera.position.y + (desiredY - camera.position.y) * blend;
		if (cameraBoundsEnabled) {
			newX = Math.max(cameraBoundsMinX, Math.min(cameraBoundsMaxX, newX));
			newY = Math.max(cameraBoundsMinY, Math.min(cameraBoundsMaxY, newY));
		}
		cameraFollowDelta[0] = newX - camera.position.x;
		cameraFollowDelta[1] = newY - camera.position.y;
		return cameraFollowDelta;
	}

	private final float[] cameraFollowDelta = new float[2];

	private boolean cameraFollowSkipped = false;

	private boolean isTargetWithinCameraView(Sprite target) {
		float halfW = camera.viewportWidth * 0.5f;
		float halfH = camera.viewportHeight * 0.5f;
		float marginX = Math.max(100f, halfW * 0.25f);
		float marginY = Math.max(100f, halfH * 0.25f);
		float dx = target.look.getX() - camera.position.x;
		float dy = target.look.getY() - camera.position.y;
		return Math.abs(dx) <= halfW + marginX && Math.abs(dy) <= halfH + marginY;
	}

	private final Map<Sprite, float[]> pinnedSpriteWorldPositions = new HashMap<>();

	public void pinSpriteToCamera(Sprite sprite) {
		if (sprite == null || uiStage == null || stage == null) return;

		Look look = sprite.look;
		if (look == null) return;

		if (look.getParent() == uiStage.getRoot()) {
			float[] world = pinnedSpriteWorldPositions.get(sprite);
			if (world == null || camera == null) {
				return;
			}
			Vector3 reprojected = new Vector3(world[0], world[1], 0);
			camera.project(reprojected);
			look.setPosition(reprojected.x, reprojected.y);
			return;
		}

		float[] worldPos = new float[] {look.getX(), look.getY()};
		pinnedSpriteWorldPositions.put(sprite, worldPos);

		Vector3 screenCoords = new Vector3(look.getX(), look.getY(), 0);
		if (camera != null) {
			camera.project(screenCoords);
		}

		look.remove();
		uiStage.addActor(look);
		look.setPosition(screenCoords.x, screenCoords.y);
		look.markCollisionDirty();
	}

	public void unpinSpriteFromCamera(Sprite sprite) {
		if (sprite == null || uiStage == null || stage == null) return;

		pinnedSpriteWorldPositions.remove(sprite);

		Look look = sprite.look;
		if (look == null || look.getParent() == stage.getRoot()) {
			return;
		}


		Vector3 worldCoords = new Vector3(look.getX(), look.getY(), 0);
		if (camera != null) {
			camera.unproject(worldCoords);
		}


		look.remove();
		stage.addActor(look);
		look.setPosition(worldCoords.x, worldCoords.y);
		look.markCollisionDirty();
	}

	private boolean vmGeometryDirty = false;

	public void setVmScreenGeometry(float x, float y, float width, float height) {

		this.vmX = x;
		this.vmY = y;
		this.vmWidth = width;
		this.vmHeight = height;


		this.vmGeometryDirty = true;
	}

	private boolean isVmDisplayVisible = false;


	public void setVmDisplayVisible(boolean visible) {
		this.isVmDisplayVisible = visible;
				Log.d("Display", "Display is: " + isVmDisplayVisible);
	}

	private void updateVmScreenMesh() {
		float x2 = vmX + vmWidth;
		float y2 = vmY + vmHeight;

		float[] vertices = {
				vmX, vmY,  0,  0, 1,
				x2,  vmY,  0,  1, 1,
				x2,  y2,  0,  1, 0,
				vmX, y2,  0,  0, 0
		};
		short[] indices = { 0, 1, 2, 2, 3, 0 };

		if (vmScreenMesh == null) {
			vmScreenMesh = new Mesh(true, 4, indices.length,
					new VertexAttribute(VertexAttributes.Usage.Position, 3, "a_position"),
					new VertexAttribute(VertexAttributes.Usage.TextureCoordinates, 2, "a_texCoord0"));
		}

		vmScreenMesh.setVertices(vertices);
		vmScreenMesh.setIndices(indices);


		vmGeometryDirty = false;
	}

	private void resetConditionScriptTriggers() {
		for (Sprite sprite : sprites) {
			sprite.resetConditionScriptTriggers();
		}
	}

	public void setPaused(boolean paused) {
		this.paused = paused;
		if (!paused) {
			menuPaused = false;
			restoreFrameRate();
		}
	}

	private synchronized void requestPausedFrame() {
		if (limitedGraphics != null) limitedGraphics.requestRendering();
	}

	private synchronized void restoreFrameRate() {
		if (limitedGraphics == null) return;
		redrawHandler.removeCallbacks(redrawPausedFrame);
		limitedGraphics.setContinuousRendering(true);
		limitedGraphics.requestRendering();
		limitedGraphics = null;
	}

	private synchronized void limitPausedFrameRate() {
		CameraManager cameraManager = StageActivity.getActiveCameraManager();
		if (!menuPaused || !paused || !firstFrameDrawn || preloading || reloadProject || scene == null || scene.firstStart
				|| isVmDisplayVisible || isBackgroundModeEnabled || screenShake.isActive() || cameraFollowSpriteName != null
				|| (cameraManager != null && cameraManager.isCameraActive())
				|| (transitionManager != null && transitionManager.getState() != org.catrobat.catroid.content.TransitionState.IDLE)) {
			restoreFrameRate();
			return;
		}
		if (limitedGraphics == null) {
			if (!Gdx.graphics.isContinuousRendering()) return;
			if (redrawHandler == null) redrawHandler = new android.os.Handler(android.os.Looper.getMainLooper());
			limitedGraphics = Gdx.graphics;
			limitedGraphics.setContinuousRendering(false);
		}
		redrawHandler.removeCallbacks(redrawPausedFrame);
		redrawHandler.postDelayed(redrawPausedFrame, 100L);
	}

	private BitmapFont labelFont;

	private BitmapFont getLabelFont(Project project) {
		if (labelFont == null) {
			labelFont = new BitmapFont();
			labelFont.setColor(AXIS_COLOR);
			labelFont.getData().setScale(
					getFontScaleFactor(project, labelFont, new GlyphLayout()));
		}
		return labelFont;
	}

	@VisibleForTesting
	public float getFontScaleFactor(Project project, BitmapFont font, GlyphLayout tempAxisLabelLayout) {
		tempAxisLabelLayout.setText(font, String.valueOf(project.getXmlHeader().virtualScreenWidth / 2));

		float shortDisplaySide;
		if (project.getXmlHeader().islandscapeMode()) {
			shortDisplaySide = project.getXmlHeader().getVirtualScreenHeight();
		} else {
			shortDisplaySide = project.getXmlHeader().getVirtualScreenWidth();
		}

		return AXIS_FONT_SIZE_SCALE_FACTOR * shortDisplaySide / tempAxisLabelLayout.height;
	}

	private void createNewStage() {
		time = 0f;
		GlobalShaderManager.INSTANCE.clear();

		if (!project.getXmlHeader().customResolution) {
			virtualWidth = project.getXmlHeader().getVirtualScreenWidth();
			virtualHeight = project.getXmlHeader().getVirtualScreenHeight();
		} else {
			virtualWidth = Gdx.graphics.getWidth();
			virtualHeight = Gdx.graphics.getHeight();
		}

		virtualWidthHalf = virtualWidth / 2;
		virtualHeightHalf = virtualHeight / 2;

		camera = new OrthographicCamera();
		cameraPositioner = new CameraPositioner(camera, virtualHeightHalf, virtualWidthHalf);
		viewPort = new ExtendViewport(virtualWidth, virtualHeight, camera);
		if (batch == null) {
			batch = new SpriteBatch(8000);
		}
        if (fastTwoDManager == null) {
            fastTwoDManager = new FastTwoDManager();
        }
        org.catrobat.catroid.fast2d.mirror.MirrorScene.get().clear(fastTwoDManager);
        fastTwoDManager.init((SpriteBatch) batch);
        if (pathfindingManager == null) {
            pathfindingManager = new PathfindingManager();
        }
        if (transitionManager == null) {
            transitionManager = new TransitionManager();
        }

		stage = new Stage(viewPort, batch);
		stage.setRoot(new org.catrobat.catroid.content.ActiveLookGroup());

		uiCamera = new OrthographicCamera();
		uiViewPort = new ScreenViewport(uiCamera);
		uiStage = new Stage(uiViewPort, batch);

        InputProcessor cameraInputProcessor = new InputAdapter() {
            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                if (threeDManager == null || !threeDManager.isInitialized()) {
                    return false;
                }
                return threeDManager.handleTouchDown(screenX, screenY, pointer, uiStage, stage);
            }

            @Override
            public boolean touchDragged(int screenX, int screenY, int pointer) {
                if (threeDManager != null && threeDManager.isInitialized()) {
                    threeDManager.handleTouchDragged(screenX, screenY, pointer);
                }
                return false;
            }

            @Override
            public boolean touchUp(int screenX, int screenY, int pointer, int button) {
                if (threeDManager != null && threeDManager.isInitialized()) {
                    threeDManager.handleTouchUp(pointer);
                }
                return false;
            }
        };

		inputMultiplexer = new InputMultiplexer();

        com.badlogic.gdx.InputProcessor neo3DPickProcessor = new com.badlogic.gdx.InputAdapter() {
            @Override
            public boolean touchDown(int screenX, int screenY, int pointer, int button) {
                if (!BuildConfig.FEATURE_NEO3D_ENABLED
                        || pointer != 0 || !org.catrobat.catroid.neo3d.Neo3DFacade.isReady()
                        || neo3DSceneId == null) {
                    neo3DHasDragPosition = false;
                    return false;
                }
                neo3DLastDragX = screenX;
                neo3DLastDragY = screenY;
                neo3DHasDragPosition = true;
                try {
                    float viewportHeight = com.badlogic.gdx.Gdx.graphics.getHeight();
                    String pickedId = org.catrobat.catroid.neo3d.Neo3DFacade
                            .facadePickObject(neo3DSceneId, screenX, viewportHeight - screenY);
                    if (pickedId != null) {
                        String pickedName = org.catrobat.catroid.neo3d.Neo3DFacade
                                .facadeGetObjectName(neo3DSceneId, pickedId);
                        com.badlogic.gdx.Gdx.app.log("Neo3DPick",
                                "picked id=" + pickedId + " name=" + pickedName);
                    }
                } catch (Throwable t) {
                    android.util.Log.e("StageListener", "neo3D pick failed", t);
                }
                return false;
            }

            @Override
            public boolean touchDragged(int screenX, int screenY, int pointer) {
                if (!BuildConfig.FEATURE_NEO3D_ENABLED
                        || pointer != 0 || !org.catrobat.catroid.neo3d.Neo3DFacade.isReady()
                        || neo3DSceneId == null || !neo3DHasDragPosition) {
                    return false;
                }
                boolean handled = false;
                try {
                    handled = org.catrobat.catroid.neo3d.Neo3DFacade.facadeDragCameraLook(
                            neo3DSceneId, screenX - neo3DLastDragX, screenY - neo3DLastDragY);
                    neo3DLastDragX = screenX;
                    neo3DLastDragY = screenY;
                } catch (Throwable t) {
                    android.util.Log.e("StageListener", "neo3D camera drag failed", t);
                }
                return handled;
            }

            @Override
            public boolean touchUp(int screenX, int screenY, int pointer, int button) {
                if (pointer == 0) {
                    neo3DHasDragPosition = false;
                }
                return false;
            }

            @Override
            public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
                if (pointer == 0) {
                    neo3DHasDragPosition = false;
                }
                return false;
            }
        };
        inputMultiplexer.addProcessor(neo3DPickProcessor);
        inputMultiplexer.addProcessor(cameraInputProcessor);
		inputMultiplexer.addProcessor(uiStage);
		inputMultiplexer.addProcessor(stage);
		inputMultiplexer.addProcessor(new com.badlogic.gdx.InputAdapter() {
			private float startX, startY;
			private boolean edgeTouchDown = false;
			private int swipeDirection = -1;

			@Override
			public boolean touchDown(int screenX, int screenY, int pointer, int button) {
				if (pointer == 0) {
					startX = screenX;
					startY = screenY;
					edgeTouchDown = false;
					swipeDirection = -1;

					float width = com.badlogic.gdx.Gdx.graphics.getWidth();
					float height = com.badlogic.gdx.Gdx.graphics.getHeight();

					if (screenX < width * 0.08f) {
						edgeTouchDown = true;
						swipeDirection = 0;
					} else if (screenX > width * 0.92f) {
						edgeTouchDown = true;
						swipeDirection = 1;
					} else if (screenY < height * 0.08f) {
						edgeTouchDown = true;
						swipeDirection = 2;
					} else if (screenY > height * 0.92f) {
						edgeTouchDown = true;
						swipeDirection = 3;
					}
				}
				return false;
			}

			@Override
			public boolean touchDragged(int screenX, int screenY, int pointer) {
				if (pointer == 0 && edgeTouchDown && swipeDirection != -1) {
					float dx = screenX - startX;
					float dy = screenY - startY;
					float distanceThreshold = com.badlogic.gdx.Gdx.graphics.getWidth() * 0.15f;

					boolean triggered = false;
					if (swipeDirection == 0 && dx > distanceThreshold) {
						triggered = true;
					} else if (swipeDirection == 1 && -dx > distanceThreshold) {
						triggered = true;
					} else if (swipeDirection == 2 && dy > distanceThreshold) {
						triggered = true;
					} else if (swipeDirection == 3 && -dy > distanceThreshold) {
						triggered = true;
					}

					if (triggered) {
						edgeTouchDown = false;
						int dir = swipeDirection;
						swipeDirection = -1;
						org.catrobat.catroid.stage.StageActivity activeActivity = org.catrobat.catroid.stage.StageActivity.activeStageActivity.get();
						if (activeActivity != null) {
							com.badlogic.gdx.Gdx.app.postRunnable(() -> {
								activeActivity.broadcastEventToAllSprites(new org.catrobat.catroid.content.eventids.EventId(org.catrobat.catroid.content.eventids.EventId.EDGE_SWIPED));
								activeActivity.broadcastEventToAllSprites(new org.catrobat.catroid.content.eventids.EdgeSwipedEventId(dir));
							});
						}
					}
				}
				return false;
			}

			@Override
			public boolean keyDown(int keycode) {
				org.catrobat.catroid.stage.StageActivity activeActivity = org.catrobat.catroid.stage.StageActivity.activeStageActivity.get();
				if (activeActivity != null) {
					com.badlogic.gdx.Gdx.app.postRunnable(() -> {
						activeActivity.broadcastEventToAllSprites(new org.catrobat.catroid.content.eventids.EventId(org.catrobat.catroid.content.eventids.EventId.KEY_PRESSED));
						activeActivity.broadcastEventToAllSprites(new org.catrobat.catroid.content.eventids.KeyPressedEventId(keycode));
					});
				}
				return false;
			}
		});

		initMouseInputAdapter();


		SensorHandler.timerReferenceValue = com.badlogic.gdx.utils.TimeUtils.millis();
	}

	private final Vector3 tempVec3ForTouch = new Vector3();

	private void initStageInputListener() {
		if (stage != null) {
			stage.getRoot().clearListeners();
		}
		if (uiStage != null) {
			uiStage.getRoot().clearListeners();
		}

		InputListener gameListener = new InputListener() {
			@Override
			public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
				TouchUtil.touchDown(event.getStageX(), event.getStageY(), pointer);
				return true;
			}

			@Override
			public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
				TouchUtil.touchUp(pointer);
			}

			@Override
			public void touchDragged(InputEvent event, float x, float y, int pointer) {
				TouchUtil.updatePosition(event.getStageX(), event.getStageY(), pointer);
			}
		};

		InputListener uiPassThroughListener = new InputListener() {
			private void updateTouchInWorldCoords(float screenX, float screenY, int pointer, boolean isDown) {
                tempVec3ForTouch.set(Gdx.input.getX(pointer), Gdx.input.getY(pointer), 0);
                viewPort.unproject(tempVec3ForTouch);

                if (isDown) {
                    TouchUtil.touchDown(tempVec3ForTouch.x, tempVec3ForTouch.y, pointer);
                } else {
                    TouchUtil.updatePosition(tempVec3ForTouch.x, tempVec3ForTouch.y, pointer);
                }
			}

			@Override
			public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
				if (event.getTarget() != uiStage.getRoot()) {
					updateTouchInWorldCoords(event.getStageX(), event.getStageY(), pointer, true);
					return true;
				}
				return false;
			}

			@Override
			public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
				TouchUtil.touchUp(pointer);
			}

			@Override
			public void touchDragged(InputEvent event, float x, float y, int pointer) {
				if (event.getTarget() != uiStage.getRoot()) {
					updateTouchInWorldCoords(event.getStageX(), event.getStageY(), pointer, false);
				}
			}
		};

		stage.addListener(gameListener);
		uiStage.addListener(uiPassThroughListener);
	}

	private VmMonitorActor vmMonitorActor;

	private boolean isActorKeptInBackup(Object actor) {
		if (actor == null) {
			return false;
		}
		for (StageBackup backup : stageBackupMap.values()) {
			if (backup != null && (backup.penActor == actor || backup.plotActor == actor)) {
				return true;
			}
		}
		return false;
	}

	private void initActors(List<Sprite> sprites) {
		drawing.clear();
		vmMonitorActor = new VmMonitorActor(vncSwizzleShader);

		vmMonitorActor.setSize(virtualWidth, virtualHeight);
		vmMonitorActor.setPosition(-virtualWidthHalf, -virtualHeightHalf);

		stage.addActor(vmMonitorActor);
		vmMonitorActor.setZIndex(0);

		for (Sprite sprite : sprites) {
			StageActivity stageActivity = StageActivity.activeStageActivity.get();
			if (stageActivity != null) {
				stageActivity.updatePrecompileStatus(sprite.getName());
			}
			boolean isGlobal = globalSceneSprites.contains(sprite);
			if (!isGlobal || sprite.look == null || sprite.look.getLookData() == null) {
				sprite.resetSprite();
			}
			if (sprite.look != null) {
				sprite.look.setRenderingContext(this.camera, this.viewPort, this.uiStage);
				stage.addActor(sprite.look);
				drawing.add(sprite);
			}
		}

		for (Sprite globalSprite : globalSceneSprites) {
			if (globalSprite.look != null) {
				globalSprite.look.toFront();
			}
		}

		if (penActor != null && !isActorKeptInBackup(penActor)) {
			penActor.dispose();
		}
		penActor = new PenActor();
		stage.addActor(penActor);
		penActor.setZIndex(Z_LAYER_PEN_ACTOR);

		if (plotActor != null && !isActorKeptInBackup(plotActor)) {
			plotActor.dispose();
		}
		plotActor = new PlotActor();
		stage.addActor(plotActor);
		plotActor.setZIndex(Z_LAYER_PEN_ACTOR);

		float screenRatio = calculateScreenRatio();
		EmbroideryActor embroideryActor = new EmbroideryActor(screenRatio, embroideryPatternManager, shapeRenderer);
		stage.addActor(embroideryActor);
		embroideryActor.setZIndex(Z_LAYER_EMBROIDERY_ACTOR);
	}

	private void loadGlobalSprites() {
		globalSceneSprites.clear();
		if (project.hasGlobalScene()) {
			for (Sprite sprite : project.getGlobalScene().getSpriteList()) {
				globalSceneSprites.add(sprite);
				if (!sprites.contains(sprite)) {
					sprites.add(sprite);
					spritesVersion++;
				}
			}
		}
		List<Sprite> legacyGlobal = new java.util.ArrayList<>();
		for (Scene scene : project.getSceneList()) {
			for (Sprite sprite : scene.getSpriteList()) {
				if (sprite.isGlobal() && !globalSceneSprites.contains(sprite)) {
					legacyGlobal.add(sprite);
				}
			}
		}
		if (!legacyGlobal.isEmpty()) {
			for (Sprite sprite : legacyGlobal) {
				if (!globalSceneSprites.contains(sprite)) {
					globalSceneSprites.add(sprite);
				}
				if (!sprites.contains(sprite)) {
					sprites.add(sprite);
					spritesVersion++;
				}
			}
		}
	}

	public void cloneSpriteAndAddToStage(Sprite cloneMe) {
		addClone(cloneMe, spriteController.copyForCloneBrick(cloneMe));
	}

	public void cloneSpriteAndAddToStage(Sprite cloneMe, String newName) {
		addClone(cloneMe, spriteController.copyForCloneBrick(cloneMe, newName));
	}

	private void addClone(Sprite cloneMe, Sprite copy) {
		copy.myOriginal = cloneMe.isClone ? cloneMe.myOriginal : cloneMe;

		copy.look.setRenderingContext(this.camera, this.viewPort, this.uiStage);
		addCloneActorToStage(stage, stage.getRoot(), cloneMe.look, copy.look);
		int next = cloneCounter.getAndIncrement();
		if (next < 0) {
			cloneCounter.set(1);
			next = 1;
		}
		copy.cloneIndex = next;
		sprites.add(copy);
		drawing.add(copy);
		spritesVersion++;
		clonesByIndex.put(next, copy);
		addCloneToCache(copy);
		ensurePhysicsBodyClean(copy);
		copy.initializeEventThreads(EventId.START_AS_CLONE);
		copy.initializeCloneTriggers();
		queueBeforeUpdateAdded(copy);
		queueAfterUpdateAdded(copy);
	}

	public void addCloneActorToStage(Stage stage, Group rootGroup, Look cloneMeLook, Look copyLook) {
		if (cloneMeLook.getParent() != rootGroup) {
			rootGroup.addActor(cloneMeLook);
		}
		rootGroup.addActorBefore(cloneMeLook, copyLook);
	}

	private void ensurePhysicsBodyClean(Sprite sprite) {
		if (!(sprite.look instanceof PhysicsLook)) {
			return;
		}
		IPhysicsWorld physicsWorld = ProjectManager.getInstance().getCurrentlyPlayingScene().getPhysicsWorld();
		IPhysicsObject physicsObject = physicsWorld.getPhysicsObject(sprite);
		PhysicsObject.Type currentType = physicsObject.getType();
		physicsObject.setType(PhysicsObject.Type.NONE);
		physicsObject.setType(currentType);
	}

	public boolean removeClonedSpriteFromStage(Sprite sprite) {
		if (!sprite.isClone) {
			return false;
		}
		boolean removedSprite = sprites.remove(sprite);
		if (removedSprite) {
			spritesVersion++;
			clonesByIndex.remove(sprite.cloneIndex);
			removeCloneFromCache(sprite);
			queueBeforeUpdateRemoved(sprite);
			queueAfterUpdateRemoved(sprite);
			releaseClone(sprite);
		}
		return removedSprite;
	}

	private void releaseClone(Sprite sprite) {
		drawing.remove(sprite);
		pinnedSpriteWorldPositions.remove(sprite);
		removeBubbleActorForSprite(sprite);
		sprite.look.destroy();
		if (physicsWorld != null) physicsWorld.removePhysicsObject(sprite);
		sprite.invalidate();
	}

	private void removeAllClonedSpritesFromStage() {
		List<Sprite> spritesCopy = new ArrayList<>(sprites);
		sprites.removeClones();
		boolean removedAny = sprites.size() != spritesCopy.size();
		boolean hadBefore = hasBeforeUpdateScripts;
		boolean hadAfter = hasAfterUpdateScripts;
		for (Sprite sprite : spritesCopy) {
			if (sprite.isClone) {
				releaseClone(sprite);
				hadBefore |= sprite.containsBeforeUpdateScript();
				hadAfter |= sprite.containsAfterUpdateScript();
			}
		}
		if (removedAny) {
			spritesVersion++;
		}
		if (hadBefore) {
			markBeforeUpdateCacheDirty();
		}
		if (hadAfter) {
			markAfterUpdateCacheDirty();
		}
		StageActivity.resetNumberOfClonedSprites();
		cloneCounter.set(1);
		clonesByIndex.clear();
		invalidateClonesCache();
	}

	private void invalidateClonesCache() {
		clonesCacheDirty = true;
	}

	private void addCloneToCache(Sprite copy) {
		if (clonesCacheDirty || clonesCacheSpritesSize != sprites.size() - 1) {
			invalidateClonesCache();
			return;
		}
		synchronized (clonesByBaseName) {
			if (clonesCacheDirty || clonesCacheSpritesSize != sprites.size() - 1) {
				invalidateClonesCache();
				return;
			}
			String baseName = cloneBaseName(copy.getName());
			List<Sprite> clones = clonesByBaseName.get(baseName);
			if (clones == null) {
				clones = new ArrayList<>();
				clonesByBaseName.put(baseName, clones);
			}
			clones.add(copy);
			spriteAndClonesCache.clear();
			clonesCacheSpritesSize = sprites.size();
		}
	}

	private void removeCloneFromCache(Sprite sprite) {
		if (clonesCacheDirty || clonesCacheSpritesSize != sprites.size() + 1) {
			invalidateClonesCache();
			return;
		}
		synchronized (clonesByBaseName) {
			if (clonesCacheDirty || clonesCacheSpritesSize != sprites.size() + 1) {
				invalidateClonesCache();
				return;
			}
			String baseName = cloneBaseName(sprite.getName());
			List<Sprite> clones = clonesByBaseName.get(baseName);
			if (clones == null || !clones.remove(sprite)) {
				invalidateClonesCache();
				return;
			}
			if (clones.isEmpty()) {
				clonesByBaseName.remove(baseName);
			}
			spriteAndClonesCache.clear();
			clonesCacheSpritesSize = sprites.size();
		}
	}

	private void rebuildClonesCacheIfNeeded() {
		if (!clonesCacheDirty && clonesCacheSpritesSize == sprites.size()) {
			return;
		}
		synchronized (clonesByBaseName) {
			if (!clonesCacheDirty && clonesCacheSpritesSize == sprites.size()) {
				return;
			}
			clonesByBaseName.clear();
			spriteAndClonesCache.clear();
			for (Sprite spriteOfStage : sprites) {
				if (spriteOfStage.isClone) {
					String baseName = cloneBaseName(spriteOfStage.getName());
					List<Sprite> clones = clonesByBaseName.get(baseName);
					if (clones == null) {
						clones = new ArrayList<>();
						clonesByBaseName.put(baseName, clones);
					}
					clones.add(spriteOfStage);
				}
			}
			clonesCacheSpritesSize = sprites.size();
			clonesCacheDirty = false;
		}
	}

	private static String cloneBaseName(String name) {
		int end = name.length();
		int digitStart = end;
		while (digitStart > 0) {
			char c = name.charAt(digitStart - 1);
			if (c < '0' || c > '9') {
				break;
			}
			digitStart--;
		}
		if (digitStart == end || digitStart < 2
				|| name.charAt(digitStart - 1) != 'c'
				|| name.charAt(digitStart - 2) != '-') {
			return name;
		}
		return name.substring(0, digitStart - 2);
	}

	public List<Sprite> getAllClonesOfSprite(Sprite sprite) {
		rebuildClonesCacheIfNeeded();
		synchronized (clonesByBaseName) {
			List<Sprite> clones = clonesByBaseName.get(sprite.getName());
			if (clones == null) {
				return new ArrayList<>();
			}
			return new ArrayList<>(clones);
		}
	}

	public List<Sprite> getSpriteAndClones(Sprite sprite) {
		rebuildClonesCacheIfNeeded();
		synchronized (clonesByBaseName) {
			List<Sprite> combined = spriteAndClonesCache.get(sprite);
			if (combined == null) {
				combined = new ArrayList<>();
				combined.add(sprite);
				List<Sprite> clones = clonesByBaseName.get(sprite.getName());
				if (clones != null) {
					combined.addAll(clones);
				}
				spriteAndClonesCache.put(sprite, combined);
			}
			return combined;
		}
	}

	private void disposeClonedSprites() {
		Project currentProject = ProjectManager.getInstance().getCurrentProject();
		for (Scene scene : currentProject.getSceneList()) {
			scene.removeClonedSprites();
		}
		if (currentProject.hasGlobalScene()) {
			currentProject.getGlobalScene().removeClonedSprites();
		}
	}

	private InputProcessor mouseInputAdapter;
	private final Vector3 tempVec3 = new Vector3();

	private void initMouseInputAdapter() {
		if (mouseInputAdapter == null) {
			mouseInputAdapter = new InputAdapter() {
				@Override
				public boolean touchDown(int screenX, int screenY, int pointer, int button) {
					EventWrapper e = new EventWrapper(new MouseButtonEventId(button), false);
					if (project != null) project.fireToAllSprites(e);
					return false;
				}

				@Override
				public boolean mouseMoved(int screenX, int screenY) {
                    tempVec3.set(screenX, screenY, 0);
                    viewPort.unproject(tempVec3);
                    SensorHandler.getInstance(null).updateMousePosition(tempVec3.x, tempVec3.y);
                    return false;
				}

				@Override
				public boolean touchDragged(int screenX, int screenY, int pointer) {
					if (pointer == 0) {
						EventWrapper e = new EventWrapper(new EventId(EventId.FINGER_MOVED_ON_SCREEN), false);
						if (project != null) project.fireToAllSprites(e);
						return mouseMoved(screenX, screenY);
					}
					return false;
				}

				@Override
				public boolean scrolled(float amountX, float amountY) {
					SensorHandler.getInstance(null).setLastScrollAmount(-amountY);

					EventWrapper e = new EventWrapper(new EventId(EventId.MOUSE_WHEEL_SCROLLED), false);
					if (project != null) project.fireToAllSprites(e);

					return true;
				}
			};
		}
	}

	void menuResume() {
		if (reloadProject) {
			return;
		}
		setPaused(false);
		setSchedulerStateForAllLooks(ThreadScheduler.RUNNING);
		SoundManager.getInstance().resume();
		MidiSoundManager.getInstance().resume();
	}

	void menuPause() {
		if (finished || reloadProject) {
			return;
		}

		paused = true;
		menuPaused = true;
		setSchedulerStateForAllLooks(ThreadScheduler.SUSPENDED);
		SoundManager.getInstance().pause();
		MidiSoundManager.getInstance().pause();
		webConnectionHolder.onPause();
	}

	public void transitionToScene(String sceneName) {
		Scene newScene = ProjectManager.getInstance().getCurrentProject().getSceneByName(sceneName);
		if (newScene == null) {
			return;
		}
		startSceneTransition(sceneName, newScene, () -> doSceneSwitch(newScene));
	}

	private void startSceneTransition(String sceneName, Scene newScene, Runnable switchAction) {
		Scene oldScene = this.scene;
		int exitType = (oldScene != null && oldScene != newScene)
				? oldScene.getExitTransitionType() : Scene.TRANSITION_TYPE_NONE;
		float exitDur = (oldScene != null) ? oldScene.getExitTransitionDuration() : 0.5f;
		int enterType = newScene.getStartTransitionType();
		float enterDur = newScene.getStartTransitionDuration();
		if (transitionManager != null
				&& (exitType != Scene.TRANSITION_TYPE_NONE || enterType != Scene.TRANSITION_TYPE_NONE)) {
			org.catrobat.catroid.content.TransitionType exitT = exitType == Scene.TRANSITION_TYPE_FADE
					? org.catrobat.catroid.content.TransitionType.FADE_OUT
					: org.catrobat.catroid.content.TransitionType.NONE;
			org.catrobat.catroid.content.TransitionType enterT = enterType == Scene.TRANSITION_TYPE_FADE
					? org.catrobat.catroid.content.TransitionType.FADE_IN
					: org.catrobat.catroid.content.TransitionType.NONE;
			transitionManager.startSceneTransition(exitT, exitDur, enterT, enterDur, sceneName, switchAction);
		} else {
			switchAction.run();
		}
	}

	public void doSceneSwitch(Scene newScene) {
		if (newScene == null || scene == null) return;

		stageBackupMap.put(scene.getName(), saveToBackup());
		leaveScene();
		pause();

		scene = newScene;
		ProjectManager.getInstance().setCurrentlyPlayingScene(scene);

		if (stageBackupMap.containsKey(scene.getName())) {
			restoreFromBackup(stageBackupMap.get(scene.getName()));
		}

		if (scene.firstStart) {
			create();
			resume();
		} else {
			resume();
			fireSceneStartedEvent(scene.getName());
		}
		Gdx.input.setInputProcessor(inputMultiplexer != null ? inputMultiplexer : stage);
	}

	private void fireSceneStartedEvent(String sceneName) {
		if (project == null || sceneName == null) {
			return;
		}
		String previous = GlobalManager.getCurrentSceneName();
		if (previous != null && !previous.isEmpty() && !previous.equals(sceneName)) {
			if (GlobalManager.getSuppressNextBackStackPush()) {
				GlobalManager.setSuppressNextBackStackPush(false);
			} else {
				GlobalManager.getSceneBackStack().push(previous);
			}
			EventWrapper exitEvent = new EventWrapper(
					new org.catrobat.catroid.content.eventids.SceneExitedEventId(previous), false);
			project.fireToAllSprites(exitEvent);
		}
		GlobalManager.onSceneStarted(sceneName);

		EventWrapper event = new EventWrapper(
				new org.catrobat.catroid.content.eventids.SceneStartedEventId(sceneName), false);
		project.fireToAllSprites(event);
	}

	public void transitionToScene(String sceneName, Boolean stopSounds) {

		Scene newScene = ProjectManager.getInstance().getCurrentProject().getSceneByName(sceneName);

		if (newScene == null) {
			return;
		}

		stageBackupMap.put(scene.getName(), saveToBackup());
		if(stopSounds) {
			stopAllSounds();
		}

		leaveScene();

		scene = newScene;
		ProjectManager.getInstance().setCurrentlyPlayingScene(scene);

		if (stageBackupMap.containsKey(scene.getName())) {
			restoreFromBackup(stageBackupMap.get(scene.getName()));
		}

		if (scene.firstStart) {
			create();
			resume();
		} else {
			resume();
			fireSceneStartedEvent(scene.getName());
		}
		Gdx.input.setInputProcessor(inputMultiplexer != null ? inputMultiplexer : stage);
	}

	public void transitionToScene(String sceneName, Boolean stopSounds, Boolean save) {
		Scene newScene = ProjectManager.getInstance().getCurrentProject().getSceneByName(sceneName);
		if (newScene == null) {
			return;
		}
		startSceneTransition(sceneName, newScene, () -> applySceneSwitch(newScene, stopSounds, save));
	}

	private void applySceneSwitch(Scene newScene, boolean stopSounds, boolean save) {
		if (save) {
			stageBackupMap.put(scene.getName(), saveToBackup());
		} else if (newScene.firstStart || stageBackupMap.containsKey(newScene.getName())) {
			retireUnsavedScene();
		}
		leaveScene();
		if (stopSounds) {
			stopAllSounds();
		}
		scene = newScene;
		ProjectManager.getInstance().setCurrentlyPlayingScene(scene);
		if (stageBackupMap.containsKey(scene.getName())) {
			restoreFromBackup(stageBackupMap.get(scene.getName()));
		}
		if (scene.firstStart) {
			create();
			resume();
		} else {
			resume();
			fireSceneStartedEvent(scene.getName());
		}
		Gdx.input.setInputProcessor(inputMultiplexer != null ? inputMultiplexer : stage);
	}

	public void clearScene(String name) {
		StageBackup backup = stageBackupMap.remove(name);
		if (backup == null || backup.physicsWorld == physicsWorld) return;
		for (Sprite sprite : backup.sprites) sprite.stopDatabaseTriggers();
		if (backup.penActor != null) backup.penActor.dispose();
		if (backup.plotActor != null) backup.plotActor.dispose();
		retireWorld(backup.scene.detachPhysicsWorld());
		retireWorld(backup.physicsWorld);
	}

	private void retireUnsavedScene() {
		StageBackup kept = stageBackupMap.get(scene.getName());
		if (kept != null && kept.physicsWorld == physicsWorld) return;
		for (Sprite sprite : sprites) {
			if (!globalSceneSprites.contains(sprite)) sprite.stopDatabaseTriggers();
		}
		retireWorld(scene.detachPhysicsWorld());
		retireWorld(physicsWorld);
	}

	private void resetStagePhysics() {
		retireWorld(scene.detachPhysicsWorld());
		physicsWorld = scene.resetPhysicsWorld();
	}

	private void retireWorld(IPhysicsWorld world) {
		if (world != null) retiredWorlds.add(world);
	}

	private void releaseRetiredWorlds() {
		if (retiredWorlds.isEmpty()) return;
		java.util.Iterator<IPhysicsWorld> it = retiredWorlds.iterator();
		while (it.hasNext()) {
			IPhysicsWorld world = it.next();
			if (world == physicsWorld) continue;
			boolean retained = false;
			for (StageBackup backup : stageBackupMap.values()) {
				if (backup.physicsWorld == world) { retained = true; break; }
			}
			if (!retained) {
				for (Sprite sprite : globalSceneSprites) {
					if (sprite.look instanceof PhysicsLook && ((PhysicsLook) sprite.look).usesWorld(world)) {
						retained = true;
						break;
					}
				}
			}
			if (retained) continue;
			TilemapRuntimeManager.releaseWorld(world);
			world.dispose();
			it.remove();
		}
	}

	private void clearBackups() {
		for (String name : new ArrayList<>(stageBackupMap.keySet())) clearScene(name);
	}

	private void stopProjectListeners() {
		if (sprites != null) {
			for (Sprite sprite : sprites) sprite.stopDatabaseTriggers();
		}
		if (project == null) return;
		for (Scene item : project.getSceneList()) {
			for (Sprite sprite : item.getSpriteList()) sprite.stopDatabaseTriggers();
		}
	}

	public void startScene(String sceneName, Boolean stopSound) {
		startScene(sceneName, stopSound, false);
	}

	public void startScene(String sceneName, Boolean stopSound, Boolean save) {
		Scene newScene = ProjectManager.getInstance().getCurrentProject().getSceneByName(sceneName);
		if (newScene == null) {
			return;
		}
		startSceneTransition(sceneName, newScene, () -> applyStartScene(newScene, stopSound, save));
	}

	private void applyStartScene(Scene newScene, boolean stopSound, boolean save) {
		if (save) {
			stageBackupMap.put(scene.getName(), saveToBackup());
		} else {
			retireUnsavedScene();
		}
		leaveScene();
		if (stopSound) {
			stopAllSounds();
		}
		scene = newScene;
		ProjectManager.getInstance().setCurrentlyPlayingScene(scene);
		AdMobManager.INSTANCE.hideBanner();

		CameraManager cameraManager = StageActivity.getActiveCameraManager();
		if (cameraManager != null) {
			StageActivity.runOnMainThread(new Runnable() {
				@Override
				public void run() {
					cameraManager.resume();
				}
			});
		}

		if (stopSound) {
			SoundManager.getInstance().clear();
		}
		get(SpeechRecognitionHolderFactory.class).getInstance().destroy();

		clearScene(newScene.getName());

		Gdx.input.setInputProcessor(inputMultiplexer != null ? inputMultiplexer : stage);

		for (Sprite sprite : scene.getSpriteList()) {
			sprite.resetDrawingState();
		}

		scene.firstStart = true;
		create();
		resume();
	}

	private void evaluateNeo3DTouchTriggers() {
		org.catrobat.catroid.neo3d.Neo3DEngine engine;
		org.catrobat.catroid.neo3d.Neo3DScene neoScene;
		try {
			engine = org.catrobat.catroid.neo3d.Neo3DFacade.getEngineForTest();
			if (engine == null) {
				return;
			}
			neoScene = engine.getScene(neo3DSceneId);
			if (neoScene == null) {
				return;
			}
		} catch (Throwable t) {
			android.util.Log.e("StageListener", "neo3D touch lookup failed", t);
			return;
		}
		org.catrobat.catroid.content.Scene scene =
				org.catrobat.catroid.ProjectManager.getInstance().getCurrentlyPlayingScene();
		if (scene == null) {
			return;
		}
		org.catrobat.catroid.content.Project project =
				org.catrobat.catroid.ProjectManager.getInstance().getCurrentProject();
		for (org.catrobat.catroid.content.Sprite sprite : scene.getSpriteList()) {
			if (sprite == null) {
				continue;
			}
			for (org.catrobat.catroid.content.Script script : sprite.getScriptList()) {
				if (!(script instanceof org.catrobat.catroid.content.WhenNeo3DTouchScript)) {
					continue;
				}
				org.catrobat.catroid.content.WhenNeo3DTouchScript touchScript =
						(org.catrobat.catroid.content.WhenNeo3DTouchScript) script;
				String name;
				float distance;
				try {
					org.catrobat.catroid.content.Scope scope =
							new org.catrobat.catroid.content.Scope(project, sprite, null);
					org.catrobat.catroid.formulaeditor.Formula nameFormula =
							touchScript.getFormulaMap().get(
									org.catrobat.catroid.content.bricks.Brick.BrickField.NAME);
					org.catrobat.catroid.formulaeditor.Formula distanceFormula =
							touchScript.getFormulaMap().get(
									org.catrobat.catroid.content.bricks.Brick.BrickField.DISTANCE);
					if (nameFormula == null) {
						continue;
					}
					name = nameFormula.interpretString(scope);
					distance = distanceFormula != null ? distanceFormula.interpretFloat(scope)
							: 1f;
				} catch (Throwable t) {
					continue;
				}
				if (name == null || name.isEmpty()) {
					neo3DTouchFired.put(script, false);
					continue;
				}
				String touchedName = findNeo3DObjectWithin(neoScene, name, distance);
				boolean nowTouching = touchedName != null;
				boolean wasFired = Boolean.TRUE.equals(neo3DTouchFired.get(script));
				if (nowTouching && !wasFired) {
					try {
						org.catrobat.catroid.formulaeditor.UserVariable variable =
								touchScript.getTouchedVariable();
						if (variable != null) {
							variable.setValue(touchedName);
						}
						if (sprite.look != null) {
							sprite.look.fire(new org.catrobat.catroid.content.EventWrapper(
									touchScript.createEventId(sprite), false));
						}
					} catch (Throwable t) {
						android.util.Log.e("StageListener", "neo3D touch fire failed", t);
					}
					neo3DTouchFired.put(script, true);
				} else if (!nowTouching) {
					neo3DTouchFired.put(script, false);
				}
			}
		}
	}

	private static String findNeo3DObjectWithin(
			org.catrobat.catroid.neo3d.Neo3DScene neoScene, String name, float distance) {
		org.catrobat.catroid.neo3d.Neo3DGameObject self = neoScene.findByName(name);
		if (self == null || !(distance >= 0f)) {
			return null;
		}
		float[] selfPos = new float[3];
		self.getTransform().getPosition(selfPos);
		float[] otherPos = new float[3];
		String bestName = null;
		float bestDist = distance;
		float distanceSq = distance * distance;
		float bestDistSq = distanceSq;
		boolean squaredOverflow = distanceSq == Float.POSITIVE_INFINITY
				&& distance != Float.POSITIVE_INFINITY;
		for (org.catrobat.catroid.neo3d.Neo3DGameObject other : neoScene.getAllObjects()) {
			if (other == null || other == self || !other.isActive() || !other.isVisible()) {
				continue;
			}
			other.getTransform().getPosition(otherPos);
			float dx = otherPos[0] - selfPos[0];
			float dy = otherPos[1] - selfPos[1];
			float dz = otherPos[2] - selfPos[2];
			float distSq = dx * dx + dy * dy + dz * dz;
			if (squaredOverflow) {
				float dist = (float) Math.sqrt(distSq);
				if (dist <= distance && (bestName == null || dist < bestDist)) {
					bestName = other.getName();
					bestDist = dist;
				}
			} else if (distSq <= distanceSq && (bestName == null || distSq < bestDistSq)) {
				bestName = other.getName();
				bestDistSq = distSq;
			}
		}
		return bestName;
	}

	private void evaluateNeo3DRayHitTriggers() {
		org.catrobat.catroid.neo3d.Neo3DEngine engine;
		try {
			engine = org.catrobat.catroid.neo3d.Neo3DFacade.getEngineForTest();
			if (engine == null) {
				return;
			}
		} catch (Throwable t) {
			android.util.Log.e("StageListener", "neo3D ray lookup failed", t);
			return;
		}
		org.catrobat.catroid.content.Scene scene =
				org.catrobat.catroid.ProjectManager.getInstance().getCurrentlyPlayingScene();
		if (scene == null) {
			return;
		}
		org.catrobat.catroid.content.Project project =
				org.catrobat.catroid.ProjectManager.getInstance().getCurrentProject();
		for (org.catrobat.catroid.content.Sprite sprite : scene.getSpriteList()) {
			if (sprite == null) {
				continue;
			}
			for (org.catrobat.catroid.content.Script script : sprite.getScriptList()) {
				if (!(script instanceof org.catrobat.catroid.content.WhenNeo3DRayHitScript)) {
					continue;
				}
				org.catrobat.catroid.content.WhenNeo3DRayHitScript hitScript =
						(org.catrobat.catroid.content.WhenNeo3DRayHitScript) script;
				String rayName;
				try {
					org.catrobat.catroid.content.Scope scope =
							new org.catrobat.catroid.content.Scope(project, sprite, null);
					org.catrobat.catroid.formulaeditor.Formula nameFormula =
							hitScript.getFormulaMap().get(
									org.catrobat.catroid.content.bricks.Brick.BrickField.NAME);
					if (nameFormula == null) {
						continue;
					}
					rayName = nameFormula.interpretString(scope);
				} catch (Throwable t) {
					continue;
				}
				if (rayName == null || rayName.isEmpty()) {
					neo3DRayHitFired.put(script, false);
					continue;
				}
				java.util.List<org.catrobat.catroid.neo3d.Neo3DRaycaster.Hit> hits;
				try {
					hits = engine.castRay(neo3DSceneId, rayName);
				} catch (Throwable t) {
					continue;
				}
				if (hits == null || hits.isEmpty()) {
					neo3DRayHitFired.put(script, false);
					continue;
				}
				boolean wasFired = Boolean.TRUE.equals(neo3DRayHitFired.get(script));
				if (!wasFired) {
					try {
						java.util.List<org.catrobat.catroid.formulaeditor.UserVariable> vars =
								hitScript.getVariables();
						for (int i = 0; i < vars.size() && i < hits.size(); i++) {
							org.catrobat.catroid.formulaeditor.UserVariable variable =
									vars.get(i);
							org.catrobat.catroid.neo3d.Neo3DRaycaster.Hit hit = hits.get(i);
							if (variable != null && hit != null && hit.name != null) {
								variable.setValue(hit.name);
							}
						}
						if (sprite.look != null) {
							sprite.look.fire(new org.catrobat.catroid.content.EventWrapper(
									hitScript.createEventId(sprite), false));
						}
					} catch (Throwable t) {
						android.util.Log.e("StageListener", "neo3D ray fire failed", t);
					}
					neo3DRayHitFired.put(script, true);
				}
			}
		}
	}

	private void evaluateNeo3DCollisionTriggers() {
		org.catrobat.catroid.neo3d.Neo3DEngine engine;
		org.catrobat.catroid.neo3d.Neo3DScene neoScene;
		java.util.List<String[]> idPairs;
		try {
			engine = org.catrobat.catroid.neo3d.Neo3DFacade.getEngineForTest();
			if (engine == null) {
				return;
			}
			neoScene = engine.getScene(neo3DSceneId);
			if (neoScene == null) {
				return;
			}
			idPairs = engine.getPhysicsBackend().getActiveContacts(neo3DSceneId);
		} catch (Throwable t) {
			android.util.Log.e("StageListener", "neo3D contacts failed", t);
			return;
		}
		java.util.Set<String> touching = new java.util.HashSet<>();
		for (String[] pair : idPairs) {
			if (pair == null || pair.length < 2) {
				continue;
			}
			org.catrobat.catroid.neo3d.Neo3DGameObject first = neoScene.getObject(pair[0]);
			org.catrobat.catroid.neo3d.Neo3DGameObject second = neoScene.getObject(pair[1]);
			if (first == null || second == null) {
				continue;
			}
			String nameA = first.getName();
			String nameB = second.getName();
			if (nameA == null || nameB == null) {
				continue;
			}
			touching.add(nameA.compareTo(nameB) <= 0 ? nameA + "\0" + nameB : nameB + "\0" + nameA);
		}
		org.catrobat.catroid.content.Scene scene =
				org.catrobat.catroid.ProjectManager.getInstance().getCurrentlyPlayingScene();
		if (scene == null) {
			return;
		}
		org.catrobat.catroid.content.Project project =
				org.catrobat.catroid.ProjectManager.getInstance().getCurrentProject();
		for (org.catrobat.catroid.content.Sprite sprite : scene.getSpriteList()) {
			if (sprite == null) {
				continue;
			}
			for (org.catrobat.catroid.content.Script script : sprite.getScriptList()) {
				if (!(script instanceof org.catrobat.catroid.content.WhenNeo3DCollidesScript)) {
					continue;
				}
				org.catrobat.catroid.content.WhenNeo3DCollidesScript collidesScript =
						(org.catrobat.catroid.content.WhenNeo3DCollidesScript) script;
				String nameA;
				String nameB;
				try {
					org.catrobat.catroid.content.Scope scope =
							new org.catrobat.catroid.content.Scope(project, sprite, null);
					org.catrobat.catroid.formulaeditor.Formula formulaA =
							collidesScript.getFormulaMap().get(
									org.catrobat.catroid.content.bricks.Brick.BrickField.NAME);
					org.catrobat.catroid.formulaeditor.Formula formulaB =
							collidesScript.getFormulaMap().get(
									org.catrobat.catroid.content.bricks.Brick.BrickField.TARGET);
					if (formulaA == null) {
						continue;
					}
					nameA = formulaA.interpretString(scope);
					nameB = formulaB == null ? "" : formulaB.interpretString(scope);
				} catch (Throwable t) {
					continue;
				}
				if (nameA == null || nameA.isEmpty()) {
					neo3DCollisionFired.put(script, false);
					continue;
				}
				boolean nowTouching = isNeo3DPairTouching(touching, nameA, nameB);
				boolean wasFired = Boolean.TRUE.equals(neo3DCollisionFired.get(script));
				if (nowTouching && !wasFired) {
					try {
						if (sprite.look != null) {
							sprite.look.fire(new org.catrobat.catroid.content.EventWrapper(
									collidesScript.createEventId(sprite), false));
						}
					} catch (Throwable t) {
						android.util.Log.e("StageListener", "neo3D collision fire failed", t);
					}
					neo3DCollisionFired.put(script, true);
				} else if (!nowTouching) {
					neo3DCollisionFired.put(script, false);
				}
			}
		}
	}

	private static boolean isNeo3DPairTouching(java.util.Set<String> touching, String nameA,
			String nameB) {
		if (nameB == null || nameB.isEmpty()) {
			for (String pair : touching) {
				int split = pair.indexOf('\0');
				if (split < 0) {
					continue;
				}
				if (pair.substring(0, split).equals(nameA)
						|| pair.substring(split + 1).equals(nameA)) {
					return true;
				}
			}
			return false;
		}
		String key = nameA.compareTo(nameB) <= 0 ? nameA + "\0" + nameB : nameB + "\0" + nameA;
		return touching.contains(key);
	}

	private void setupNeo3DEngine() {
		if (!BuildConfig.FEATURE_NEO3D_ENABLED) {
			neo3DSceneId = null;
			neo3DCollisionFired.clear();
			neo3DTouchFired.clear();
			neo3DRayHitFired.clear();
			return;
		}
		try {
			if (neo3DSceneId != null && Neo3DFacade.isReady()) {
				Neo3DFacade.facadeDeleteScene(neo3DSceneId);
			}
		} catch (Throwable t) {
			Log.e("StageListener", "neo3D delete scene failed", t);
		}
		neo3DSceneId = null;
		neo3DCollisionFired.clear();
		neo3DTouchFired.clear();
		neo3DRayHitFired.clear();
		try {
			org.catrobat.catroid.neo3d.Neo3DSoundEngine.stopAll();
		} catch (Throwable t) {
			android.util.Log.e("StageListener", "neo3D sound stop failed", t);
		}
		try {
			if (!Neo3DFacade.isReady()) {
				return;
			}
			neo3DSceneId = Neo3DFacade.facadeCreateScene("Scene");
			Neo3DFacade.facadeLoadScene(project, scene, neo3DSceneId);
			StageActivity stageActivity = StageActivity.activeStageActivity.get();
			if (stageActivity != null) {
				stageActivity.updateNeo3DSurfaceVisibility();
			}
		} catch (Throwable t) {
			Log.e("StageListener", "neo3D init failed", t);
			neo3DSceneId = null;
		}
	}

	private void teardownNeo3DEngine() {
		if (!BuildConfig.FEATURE_NEO3D_ENABLED) {
			neo3DSceneId = null;
			neo3DCollisionFired.clear();
			neo3DTouchFired.clear();
			neo3DRayHitFired.clear();
			return;
		}
		try {
			if (neo3DSceneId != null && Neo3DFacade.isReady()) {
				Neo3DFacade.facadeDeleteScene(neo3DSceneId);
			}
		} catch (Throwable t) {
			Log.e("StageListener", "neo3D dispose failed", t);
		}
		neo3DSceneId = null;
		neo3DCollisionFired.clear();
		neo3DTouchFired.clear();
		neo3DRayHitFired.clear();
		try {
			org.catrobat.catroid.neo3d.Neo3DSoundEngine.stopAll();
		} catch (Throwable t) {
			android.util.Log.e("StageListener", "neo3D sound stop failed", t);
		}
	}

	private void leaveScene() {
		releaseThreeD();
		if (scene != null) {
			scene.resetSceneVariables();
		}
	}

	public void startScene(String sceneName) {
		startScene(sceneName, true, true);
	}

	public void startSceneById(Integer sceneId) {
		Scene newScene = ProjectManager.getInstance().getCurrentProject().getSceneById(sceneId);
		String sceneName = ProjectManager.getInstance().getCurrentProject().getSceneNameById(sceneId);
		if (newScene == null) {
			return;
		}
		startScene(sceneName, true, true);
	}

	public void reloadProject(StageDialog stageDialog) {
		menuPaused = false;
		restoreFrameRate();
		if (reloadProject) {
			return;
		}

		StageActivity stageActivity = StageActivity.activeStageActivity.get();
		if (stageActivity != null) {
			stageActivity.removeAllNativeViews();
		}

		CameraManager cameraManager = StageActivity.getActiveCameraManager();
		if (cameraManager != null) {
			cameraManager.reset();
		}
		VibrationManager vibrationManager = StageActivity.getActiveVibrationManager();
		if (vibrationManager != null) {
			vibrationManager.reset();
		}
		this.stageDialog = stageDialog;
		reloadProject = true;
	}

	private void prepareProjectReload() {
		try {
			executeExitScriptsSynchronously();
		} catch (RuntimeException e) {
			Log.e(TAG, "Exit script failed during restart", e);
		} finally {
			releaseProjectRendering();
		}

        if (fastTwoDManager != null) {
            org.catrobat.catroid.fast2d.mirror.MirrorScene.get().clear(fastTwoDManager);
            fastTwoDManager.clearScene();
        }
        if (pathfindingManager != null) {
            pathfindingManager.clearScene();
        }
        if (transitionManager != null) {
            transitionManager.clearScene();
        }

		isVmDisplayVisible = false;

		stopProjectListeners();
		embroideryPatternManager.clear();

		TouchUtil.reset();
		org.catrobat.catroid.content.StateMachineManager.reset();
		MidiSoundManager.getInstance().reset();
		removeAllClonedSpritesFromStage();

		ProjectManager manager = ProjectManager.getInstance();
		if (project != manager.getCurrentProject()) {
			project = manager.getCurrentProject();
			manager.setStartScene(manager.getCurrentlyPlayingScene());
		}
		Scene startScene = manager.getStartScene();
		if (scene != startScene) {
			retireWorld(scene.detachPhysicsWorld());
			retireWorld(physicsWorld);
			scene = startScene;
			manager.setCurrentlyPlayingScene(scene);
			sprites = new StageSprites(scene.getSpriteList());
			spritesVersion++;
			loadGlobalSprites();
		}
		UserDataWrapper.resetAllUserData(project);

		for (Scene scene : project.getSceneList()) {
			for (Sprite sprite : scene.getSpriteList()) {
				sprite.resetDrawingState();
			}
			scene.firstStart = true;
		}
		globalScriptsStarted = false;
		GlobalManager.Companion.setStopSounds(true);
		GlobalManager.Companion.setSaveScenes(true);
	}

	@Override
	public void resume() {
		Look.invalidateEffectShaderUniforms();
		if (!paused) {
			setSchedulerStateForAllLooks(ThreadScheduler.RUNNING);
			SoundManager.getInstance().resume();
			MidiSoundManager.getInstance().resume();
		}

		if (sprites != null) {
			Sprite.recalculateLookListener(sprites);
		}

		for (Sprite sprite : sprites) {
			sprite.look.refreshTextures(sprite.look.needsCustomShader());
		}
	}

	@Override
	public void pause() {
		if (finished) {
			return;
		}
		paused = true;
		setSchedulerStateForAllLooks(ThreadScheduler.SUSPENDED);
		SoundManager.getInstance().pause();
		MidiSoundManager.getInstance().pause();
	}

	private void stopAllSounds() {
		AudioServiceHolder.audioService.stopAllSounds();
		MidiServiceHolder.midiService.stopAllSounds();
	}

	private Texture vmTexture;

	public void setVmScreenSize(int width, int height) {
		Gdx.app.postRunnable(() -> {
			if (vmTexture != null) {
				vmTexture.dispose();
			}
			vmTexture = new Texture(width, height, Pixmap.Format.RGBA8888);
			vmTexture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);

			if (vmMonitorActor != null) {
				vmMonitorActor.setTexture(vmTexture);
			}
		});
	}

	public void setVmMonitorBounds(float x, float y, float width, float height) {
		if (vmMonitorActor != null) {
			vmMonitorActor.setPosition(x, y);
			vmMonitorActor.setSize(width, height);
		}
	}

	private static boolean light2DDiagLogged;

	private void render2DLights() {
		if (lightManager2D == null || camera == null || lightManager2D.getLightCount() == 0) {
			return;
		}
		if (!light2DDiagLogged && lightManager2D.getLightCount() > 0) {
			light2DDiagLogged = true;
			Log.i("Light2D", "pass active: lights=" + lightManager2D.getLightCount()
					+ " ambient=" + lightManager2D.getAmbient());
		}
		try {
			if (Gdx.app != null
					&& Gdx.app.getType() == com.badlogic.gdx.Application.ApplicationType.Desktop) {
				lightManager2D.setMaxActiveLights(LightManager2D.DESKTOP_MAX_ACTIVE_LIGHTS);
				lightManager2D.setMaxShadowLights(LightManager2D.DESKTOP_MAX_SHADOW_LIGHTS);
			}
		} catch (Exception ignored) {
		}
		try {
			float halfW = camera.viewportWidth / 2f;
			float halfH = camera.viewportHeight / 2f;
			lightManager2D.update(camera.position.x, camera.position.y, halfW, halfH,
					lightSpritePositions);
			if (!lightManager2D.hasLights() || lightManager2D.getActiveLights().isEmpty()) {
				return;
			}
			if (lightmapRenderer == null) {
				lightmapRenderer = new LightmapRenderer();
			}
			lightmapRenderer.render(lightManager2D, camera, physicsWorld);
		} catch (Throwable throwable) {
			Log.e("Light2D", "2D light pass failed", throwable);
		}
	}

	public void resizeVmMonitor(float width, float height) {
		if (vmMonitorActor != null) {
			float oldCenterX = vmMonitorActor.getX() + vmMonitorActor.getWidth() / 2;
			float oldCenterY = vmMonitorActor.getY() + vmMonitorActor.getHeight() / 2;

			vmMonitorActor.setSize(width, height);

			vmMonitorActor.setPosition(oldCenterX - width / 2, oldCenterY - height / 2);
		}
	}

	private volatile boolean captureNextFrame = false;


	public void captureAndSaveVmTexture() {
		this.captureNextFrame = true;
	}

	public float getVirtualWidth() { return virtualWidth; }
	public float getVirtualHeight() { return virtualHeight; }
	public int getVmWidth() { return (int) vmWidth; }
	public int getVmHeight() { return (int) vmHeight; }

	private static long profDiff(long end, long start) {
		return end != 0L && start != 0L && end > start ? end - start : 0L;
	}

	@Override
	public void render() {
		renderThread = Thread.currentThread();
        if (menuPaused || limitedGraphics != null) limitPausedFrameRate();
        long frameStart = System.nanoTime();
        long swapWaitTime = lastRenderEndNs != 0L ? frameStart - lastRenderEndNs : 0L;
        if (swapWaitTime < 0L || swapWaitTime > 1_000_000_000L) {
            swapWaitTime = 0L;
        }
        int profileSteps = 0;
        long framePhysicsTime = 0;
        long frameLogicTime = 0;
        long profileLogicStart = 0;
        long endLogic = 0;
        boolean prof = PerformanceTracker.enabled;
        long frameStageActTime = 0;
        long frameUiActTime = 0;
        long mLogicStart = 0;
        long mRebuildEnd = 0;
        long beforeUpdateNs = 0;
        long mSceneEnd = 0;
        long afterUpdateNs = 0;
        long mTilemapEnd = 0;
        long mLoopEnd = 0;
        long mLogicEnd = 0;
        long mVmStart = 0;
        long mVmEnd = 0;
        long mThreeDEnd = 0;
        long mPathEnd = 0;
        long mCameraEnd = 0;
        long mStageDrawEnd = 0;
        long mLightsEnd = 0;
        long mUiEnd = 0;
        long mTailStart = 0;
		try {
			Look.tickGlobalFrame();

			float color = 0f;

			Gdx.gl20.glClearColor(color, color, color, 0f);
			Gdx.gl20.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);

			if (reloadProject) resetPreload();
			if (preloading && systemLoadingActor != null) {
				systemLoadingActor.draw(batch, 1f);
				if (systemLoadingActor.isComplete()) {
					preloading = false;
					preloaded = true;
					systemLoadingActor.dispose();
					systemLoadingActor.remove();
					systemLoadingActor = null;
				}
				return;
			}
			if (!reloadProject && !preloading && !preloaded && GlobalManager.Companion.getPreloadProject() && scene != null && scene.firstStart
					&& systemLoadingActor == null) {
				preloading = true;
				systemLoadingActor = new SystemLoadingActor(project);
				stage.addActor(systemLoadingActor);
				systemLoadingActor.draw(batch, 1f);
				return;
			}

			StageActivity stageActivity = StageActivity.activeStageActivity.get();

            if (isVmDisplayVisible && vmTexture != null) {
                if (stageActivity != null) {
                    VncClient client = stageActivity.vncClients.get(StageActivity.DEFAULT_VM_NAME);
                    if (client != null && stageActivity.frameReadyToRender) {
                        try {
                            vmTexture.bind();
                            Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 1);
                            client.uploadFrameTexture();
                            Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 4);
                        } catch (Exception e) {
							Log.e("VNC_RENDER", "Error uploading VM frame", e);
                        } finally {
                            stageActivity.frameReadyToRender = false;
                        }
                    }
                }
            }

			if (reloadProject) {
				prepareProjectReload();
				SceneFileAction.cancelScene();
				NetworkEventDelivery.shutdown(this);
				ParticleManager.getInstance().resetForNewScene();
				clearBackups();
				Look.resetDirtyQueues();
				TouchingSpriteTrigger.invalidateGrid();

				try {
					RenderManager.INSTANCE.initialize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
				} catch (Exception e) {
					Log.e(TAG, "Render manager initialization failed", e);
				}
			setupNeo3DEngine();

				stage.clear();
				if (penActor != null) {
					penActor.dispose();
				}

				if (plotActor != null) {
					plotActor.dispose();
				}

				embroideryPatternManager.clear();

				SoundManager.getInstance().clear();

				TilemapRuntimeManager.disposeAll(physicsWorld);

				resetStagePhysics();
				if (lightManager2D != null) {
					lightManager2D.clear();
				}
				if (lightmapRenderer != null) {
					lightmapRenderer.dropProxies();
				}

				initActors(sprites);
				NetworkEventDelivery.enterScene(this, project, scene);

				initStageInputListener();

				cacheBeforeUpdateScripts();
				cacheAfterUpdateScripts();

				paused = true;
				scene.firstStart = true;
				reloadProject = false;

				cameraPositioner.reset();
				resetCamera();

				if (stageDialog != null) {
					synchronized (stageDialog) {
						stageDialog.notify();
					}
				}
			}

            Look.clearEffectShader(batch);
            RenderTextureManager.INSTANCE.renderAllTargets(batch);
			batch.setProjectionMatrix(camera.combined);
			shapeRenderer.setProjectionMatrix(camera.combined);

			if (scene.firstStart && !paused) {
				if (!progressiveInitActive) {
					progressiveInitActive = true;
					progressiveInitIndex = 0;
					progressiveInitSprites = new java.util.ArrayList<>(sprites);
					progressiveGlobalSprites = new java.util.ArrayList<>(globalSceneSprites);
					if (!preloaded) {
						pixmapPreloader = ProjectPreload.forSprites(progressiveInitSprites);
						pixmapPreloader.start();
					}
				}

				int endIndex = Math.min(progressiveInitIndex + INIT_BATCH_SIZE, progressiveInitSprites.size());
				for (int si = progressiveInitIndex; si < endIndex; si++) {
					Sprite sprite = progressiveInitSprites.get(si);
					boolean isGlobal = progressiveGlobalSprites.contains(sprite);
					if (!isGlobal && !sprite.getLookList().isEmpty()) {
						sprite.look.setLookData(sprite.getLookList().get(0));
					}
				}
				progressiveInitIndex = endIndex;

				if (progressiveInitIndex >= progressiveInitSprites.size()) {
					for (Sprite sprite : progressiveInitSprites) {
						boolean isGlobal = progressiveGlobalSprites.contains(sprite);
						if (!isGlobal || !globalScriptsStarted) {
							sprite.initializeEventThreads(EventId.START);
							sprite.initConditionScriptTriggers();
						} else {
							sprite.resetConditionScriptTriggers();
						}
						sprite.initTouchingSpriteTriggers();
						sprite.initIntervalScriptTriggers();
						sprite.initFirebaseChangedTriggers();
						sprite.initFirebaseChildChangedTriggers();
						sprite.initFirestoreChangedTriggers();
						sprite.initIfConditionBrickTriggers();
					}

					progressiveInitActive = false;
					progressiveInitSprites = null;
					progressiveGlobalSprites = null;
					scene.firstStart = false;
					if (!globalScriptsStarted && project.getAllGlobalSprites().size() > 0) {
						globalScriptsStarted = true;
					}
					fireSceneStartedEvent(scene.getName());
				}
			}

            float elapsed = Gdx.graphics.getDeltaTime();
            float timeScale = Math.max(GlobalManager.Companion.getGameTimeScale(), 0f);
            float frameDelta = elapsed * timeScale;
            float deltaTime = Math.min(elapsed, 0.05f) * timeScale;

            if (!paused) {
                profileLogicStart = System.nanoTime();
                mLogicStart = profileLogicStart;
                rebuildDirtyCachesIfNeeded();
                long logicStartTime = System.nanoTime();
                if (prof) mRebuildEnd = logicStartTime;

                if (sceneManager != null) {
                    sceneManager.update(deltaTime);
                }
                if (prof) mSceneEnd = System.nanoTime();

                int steps = Math.max(1, Math.round(deltaActionTimeDivisor));
                profileSteps = steps;
                float optimizedDeltaTime = deltaTime / steps;

                rebuildDirtyTilemapPhysics();

                if (physicsWorld != null && camera != null) {
                    physicsWorld.setActiveAreaCenter(camera.position.x, camera.position.y);
                }
                if (prof) mTilemapEnd = System.nanoTime();

                for (int i = 0; i < steps; i++) {
                    long pStart = System.nanoTime();
                    physicsWorld.step(optimizedDeltaTime);
                    framePhysicsTime += (System.nanoTime() - pStart);

                    try {
                        long aStart = prof ? System.nanoTime() : 0L;
                        stage.act(optimizedDeltaTime);
                        long aMid = prof ? System.nanoTime() : 0L;
                        if (prof) frameStageActTime += aMid - aStart;
                        uiStage.act(optimizedDeltaTime);
                        if (prof) frameUiActTime += System.nanoTime() - aMid;
                    } catch (Exception actException) {
                        if (actExceptionLogCounter < 10 || actExceptionLogCounter % 300 == 0) {
                            Log.e(TAG, "Exception during stage.act() — skipped this step", actException);
                        }
                        actExceptionLogCounter++;
                    }
                }

                endLogic = System.nanoTime();
                mLoopEnd = endLogic;
                frameLogicTime = (endLogic - profileLogicStart) - framePhysicsTime;

                long executionTimeOfActionsUpdate = (System.nanoTime() - logicStartTime) / 1_000_000;
                if (executionTimeOfActionsUpdate <= ACTIONS_COMPUTATION_TIME_MAXIMUM) {
                    deltaActionTimeDivisor += 1f;
                    deltaActionTimeDivisor = Math.min(DELTA_ACTIONS_DIVIDER_MAXIMUM, deltaActionTimeDivisor);
                } else {
                    deltaActionTimeDivisor -= 1f;
                    deltaActionTimeDivisor = Math.max(1f, deltaActionTimeDivisor);
                }
                DebugMenuManager.getInstance().updateIfVisible();
                if (prof) mLogicEnd = System.nanoTime();
            } else {
                endLogic = System.nanoTime();
                mLogicStart = endLogic;
                mLogicEnd = endLogic;
            }

            if (prof) mVmStart = System.nanoTime();
            if (isVmDisplayVisible && vmTexture != null && vncSwizzleShader != null && vncSwizzleShader.isCompiled()) {
				batch.setProjectionMatrix(camera.combined);
				batch.setShader(vncSwizzleShader);
				batch.begin();

				batch.draw(vmTexture, vmX, vmY, vmWidth, vmHeight);

				batch.end();
				batch.setShader(null);
            }
            if (prof) mVmEnd = System.nanoTime();
            if (!finished) {
                try {
                    if (!paused && threeDManager != null && threeDManager.isInitialized()) {
                        threeDManager.update(frameDelta);
                    }
                    if (!paused && hasBeforeUpdateScripts) {
                        long start = prof ? System.nanoTime() : 0L;
                        executeBeforeUpdateScripts(frameDelta);
                        if (prof) beforeUpdateNs = System.nanoTime() - start;
                    }
                    renderMain3D();
                    if (BuildConfig.FEATURE_NEO3D_ENABLED
                            && neo3DSceneId != null && !paused && Neo3DFacade.isReady()) {
                        try {
                            Neo3DFacade.facadeUpdate(neo3DSceneId, deltaTime, System.nanoTime());
                        } catch (Throwable t) {
                            Log.e("StageListener", "neo3D update failed", t);
                        }
                        evaluateNeo3DCollisionTriggers();
                        evaluateNeo3DTouchTriggers();
                        evaluateNeo3DRayHitTriggers();
                        try {
                            org.catrobat.catroid.neo3d.Neo3DSoundEngine.update(
                                    org.catrobat.catroid.neo3d.Neo3DFacade.getEngineForTest(),
                                    neo3DSceneId);
                        } catch (Throwable t) {
                            android.util.Log.e("StageListener", "neo3D sound update failed", t);
                        }
                    }
                    StageActivity activeActivity = StageActivity.activeStageActivity.get();
                    if (activeActivity != null) {
                        try {
                            activeActivity.updateNeo3DSurfaceVisibility();
                        } catch (Throwable t) {
                            Log.e("StageListener", "neo3D visibility failed", t);
                        }
                    }

                    if (org.catrobat.catroid.fast2d.mirror.MirrorScene.ENABLED && fastTwoDManager != null && !paused) {
                        org.catrobat.catroid.fast2d.mirror.MirrorScene.get().sync(sprites, fastTwoDManager, camera,
                                batch instanceof com.badlogic.gdx.graphics.g2d.SpriteBatch
                                        ? (com.badlogic.gdx.graphics.g2d.SpriteBatch) batch : null);
                    } else if (fastTwoDManager != null) {
                        org.catrobat.catroid.fast2d.mirror.MirrorScene.get().clear(fastTwoDManager);
                    }
                    if (fastTwoDManager != null && !paused && !fastTwoDManager.isEmpty()) {
                        fastTwoDManager.updateAndRender(deltaTime);
                    }
                    if (prof) mThreeDEnd = System.nanoTime();
                    if (pathfindingManager != null && !paused) {
                        pathfindingManager.update(deltaTime);
                    }
                    if (prof) mPathEnd = System.nanoTime();
                    if (transitionManager != null && !paused && transitionManager.getState() != org.catrobat.catroid.content.TransitionState.IDLE) {
                        transitionManager.update(deltaTime);
                    }

                    float shakeOffsetX = 0f;
                    float shakeOffsetY = 0f;
                    float[] followDelta = computeCameraFollowDelta(deltaTime);
                    if (followDelta != null && camera != null) {
                        camera.position.x += followDelta[0];
                        camera.position.y += followDelta[1];
                        camera.update();
                    }
                    boolean screenShaking = screenShake.update(deltaTime);
                    if (screenShaking && camera != null) {
                        shakeOffsetX = screenShake.getOffsetX();
                        shakeOffsetY = screenShake.getOffsetY();
                        camera.position.x += shakeOffsetX;
                        camera.position.y += shakeOffsetY;
                        camera.update();
                    }

                    if (prof) mCameraEnd = System.nanoTime();
                    stage.draw();
                    if (org.catrobat.catroid.fast2d.mirror.MirrorScene.ENABLED
                            && batch instanceof com.badlogic.gdx.graphics.g2d.SpriteBatch) {
                        org.catrobat.catroid.fast2d.mirror.MirrorScene.get()
                                .sampleRenderCalls((com.badlogic.gdx.graphics.g2d.SpriteBatch) batch);
                    }
                    if (prof) mStageDrawEnd = System.nanoTime();
                    render2DLights();
                    if (transitionManager != null) {
                        transitionManager.renderOverlay((SpriteBatch) batch);
                    }

                    if (prof) mLightsEnd = System.nanoTime();
                    if (screenShaking && camera != null) {
                        camera.position.x -= shakeOffsetX;
                        camera.position.y -= shakeOffsetY;
                        camera.update();
                    }

                    uiStage.draw();
                    Look.clearEffectShader(batch);
                    if (prof) mUiEnd = System.nanoTime();
                } catch (Exception e) {
					Log.e("RENDER", "FATAL ERROR: " + e);
                }
                firstFrameDrawn = true;
            }

            if (prof) mTailStart = System.nanoTime();
            if (makeScreenshot) {
				Scene scene = ProjectManager.getInstance().getCurrentlyEditedScene();
				String manualScreenshotPath = scene.getDirectory()
						+ "/" + SCREENSHOT_MANUAL_FILE_NAME;
				File manualScreenshot = new File(manualScreenshotPath);
				if (!manualScreenshot.exists() || Objects.equals(screenshotName,
						SCREENSHOT_MANUAL_FILE_NAME)) {
					byte[] screenshot = ScreenUtils
							.getFrameBufferPixels(screenshotX, screenshotY, screenshotWidth, screenshotHeight, true);
					screenshotSaver.saveScreenshotAndNotify(
							screenshot,
							screenshotName,
							this::notifyScreenshotCallbackAndCleanup,
							GlobalScope.INSTANCE
					);
				}
				String automaticScreenShotPath = scene.getDirectory()
						+ "/" + SCREENSHOT_AUTOMATIC_FILE_NAME;
				File automaticScreenShot = new File(automaticScreenShotPath);
				if (manualScreenshot.exists() && automaticScreenShot.exists()) {
					automaticScreenShot.delete();
				}
				makeScreenshot = false;
			}

			if (axesOn && !finished) {
				drawAxes();
			}

			if (PhysicsDebugSettings.Render.RENDER_PHYSIC_OBJECT_LABELING) {
				printPhysicsLabelOnScreen();
			}

			if (PhysicsDebugSettings.Render.RENDER_COLLISION_FRAMES && !finished) {
				physicsWorld.render(camera.combined);
			}

			if (makeTestPixels) {
				testPixels = ScreenUtils.getFrameBufferPixels(testX, testY, testWidth, testHeight, false);
				makeTestPixels = false;
				if (testPixelsLatch != null) {
					testPixelsLatch.countDown();
				}
			}

			cameraPositioner.updateCameraPositionForFocusedSprite();
			if (!finished && !paused && hasAfterUpdateScripts) {
				long start = prof ? System.nanoTime() : 0L;
				executeAfterUpdateScripts(frameDelta);
				if (prof) afterUpdateNs = System.nanoTime() - start;
			}
			releaseRetiredWorlds();
		} catch (Exception e) {
						Log.e("RENDER_CRASH", "Fatal error during render loop", e);
            if (endLogic == 0) {
                endLogic = System.nanoTime();
                if (profileLogicStart != 0) {
                    frameLogicTime = (endLogic - profileLogicStart) - framePhysicsTime;
                }
            }
		}

        long endRender = System.nanoTime();

        if (batch instanceof SpriteBatch) {
            int totalRenderCalls = ((SpriteBatch) batch).totalRenderCalls;
            if (PerformanceTracker.enabled) {
                PerformanceTracker.batchFlushes += totalRenderCalls >= lastBatchTotalRenderCalls
                        ? totalRenderCalls - lastBatchTotalRenderCalls : totalRenderCalls;
            }
            lastBatchTotalRenderCalls = totalRenderCalls;
        }

        lastRenderEndNs = endRender;
        int profileActors = 0;
        int profileSprites = 0;
        int profileClones = 0;
        if (prof) {
            profileSections[PerformanceTracker.SECTION_PRE_LOGIC] = profDiff(mLogicStart, frameStart);
            profileSections[PerformanceTracker.SECTION_REBUILD_CACHES] = profDiff(mRebuildEnd, mLogicStart);
            profileSections[PerformanceTracker.SECTION_BEFORE_UPDATE] = beforeUpdateNs;
            profileSections[PerformanceTracker.SECTION_SCENE_UPDATE] = profDiff(mSceneEnd, mRebuildEnd);
            profileSections[PerformanceTracker.SECTION_AFTER_UPDATE] = afterUpdateNs;
            profileSections[PerformanceTracker.SECTION_TILEMAP_PREP] = profDiff(mTilemapEnd, mSceneEnd);
            profileSections[PerformanceTracker.SECTION_PHYSICS] = framePhysicsTime;
            profileSections[PerformanceTracker.SECTION_STAGE_ACT] = frameStageActTime;
            profileSections[PerformanceTracker.SECTION_UI_ACT] = frameUiActTime;
            long loopMisc = profDiff(mLoopEnd, mTilemapEnd) - framePhysicsTime - frameStageActTime - frameUiActTime;
            profileSections[PerformanceTracker.SECTION_LOOP_MISC] = loopMisc > 0 ? loopMisc : 0L;
            profileSections[PerformanceTracker.SECTION_LOGIC_TAIL] = profDiff(mLogicEnd, mLoopEnd);
            profileSections[PerformanceTracker.SECTION_VM_DRAW] = profDiff(mVmEnd, mVmStart);
            profileSections[PerformanceTracker.SECTION_THREE_D] = Math.max(0L, profDiff(mThreeDEnd, mVmEnd) - beforeUpdateNs);
            profileSections[PerformanceTracker.SECTION_PATHFINDING] = profDiff(mPathEnd, mThreeDEnd);
            profileSections[PerformanceTracker.SECTION_CAMERA] = profDiff(mCameraEnd, mPathEnd);
            profileSections[PerformanceTracker.SECTION_STAGE_DRAW] = profDiff(mStageDrawEnd, mCameraEnd);
            profileSections[PerformanceTracker.SECTION_LIGHTS] = profDiff(mLightsEnd, mStageDrawEnd);
            profileSections[PerformanceTracker.SECTION_UI_DRAW] = profDiff(mUiEnd, mLightsEnd);
            profileSections[PerformanceTracker.SECTION_TAIL] = Math.max(0L, profDiff(endRender, mTailStart) - afterUpdateNs);
            if (stage != null && stage.getActors() != null) {
                profileActors = stage.getActors().size;
            }
            if (sprites != null) {
                profileSprites = sprites.size();
            }
            profileClones = clonesByIndex.size();
        }
        PerformanceTracker.recordFrameSections(
                endRender - frameStart,
                swapWaitTime,
                profileSteps,
                prof ? profileSections : null,
                profileActors,
                profileSprites,
                profileClones
        );
	}

	private void renderMain3D() {
		if (threeDManager == null || !threeDManager.isInitialized()
				|| !RenderTextureManager.INSTANCE.isMain3DRenderEnabled()) {
			return;
		}
		try {
			Gdx.gl.glViewport(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
			threeDManager.render();
		} catch (Exception e) {
			Log.e(TAG, "3D render failed", e);
		} finally {
			if (viewPort != null) viewPort.apply();
		}
	}

    private void printPhysicsLabelOnScreen() {
        IPhysicsObject tempPhysicsObject;
        final int fontOffset = 5;
        batch.setProjectionMatrix(camera.combined);
        batch.begin();
        for (Sprite sprite : sprites) {
            if (sprite.look instanceof PhysicsLook) {
                tempPhysicsObject = physicsWorld.getPhysicsObject(sprite);
                float x = tempPhysicsObject.getX();
                float y = tempPhysicsObject.getY();
                float h = font.getXHeight();

                debugTextBuilder.setLength(0);
                debugTextBuilder.append("velocity_x: ").append(tempPhysicsObject.getVelocity().x);
                font.draw(batch, debugTextBuilder, x, y);

                debugTextBuilder.setLength(0);
                debugTextBuilder.append("velocity_y: ").append(tempPhysicsObject.getVelocity().y);
                font.draw(batch, debugTextBuilder, x, y + h + fontOffset);

                debugTextBuilder.setLength(0);
                debugTextBuilder.append("angular velocity: ").append(tempPhysicsObject.getRotationSpeed());
                font.draw(batch, debugTextBuilder, x, y + h * 2 + fontOffset * 2);

                debugTextBuilder.setLength(0);
                debugTextBuilder.append("direction: ").append(tempPhysicsObject.getDirection());
                font.draw(batch, debugTextBuilder, x, y + h * 3 + fontOffset * 3);
            }
        }
        batch.end();
    }

	private void drawAxes() {
		GlyphLayout layout = axisLayout;
		layout.setText(font, axisLabel(virtualWidthHalf, false));

		batch.setProjectionMatrix(camera.combined);
		batch.begin();
		batch.draw(axes, -virtualWidthHalf, -AXIS_WIDTH / 2, virtualWidth, AXIS_WIDTH);
		batch.draw(axes, -AXIS_WIDTH / 2, -virtualHeightHalf, AXIS_WIDTH, virtualHeight);

		final float fontOffset = layout.height / 2;

		font.draw(batch, axisLabel(virtualWidthHalf, true), -virtualWidthHalf + fontOffset, -fontOffset);
		font.draw(batch, axisLabel(virtualWidthHalf, false), virtualWidthHalf - layout.width - fontOffset,
				-fontOffset);

		font.draw(batch, axisLabel(virtualHeightHalf, true), fontOffset, -virtualHeightHalf + layout.height + fontOffset);
		font.draw(batch, axisLabel(virtualHeightHalf, false), fontOffset, virtualHeightHalf - fontOffset);

		font.draw(batch, "0", fontOffset, -fontOffset);
		batch.end();
	}

	private CharSequence axisLabel(float value, boolean negative) {
		debugTextBuilder.setLength(0);
		if (negative) debugTextBuilder.append('-');
		return debugTextBuilder.append((int) value);
	}

	public PenActor getPenActor() {
		return penActor;
	}

	public PlotActor getPlotActor() {
		return plotActor;
	}

    @Override
    public void resize(int width, int height) {
        StageActivity activity = StageActivity.activeStageActivity.get();
        boolean isFreeStageEnabled = (activity instanceof StageWorkspaceActivity);

        boolean isScreenLandscape = width > height;
        boolean isVirtualLandscape = virtualWidth > virtualHeight;

        if (!isFreeStageEnabled && isScreenLandscape != isVirtualLandscape) {
            float temp = virtualWidth;
            virtualWidth = virtualHeight;
            virtualHeight = temp;

            virtualWidthHalf = virtualWidth / 2f;
            virtualHeightHalf = virtualHeight / 2f;

            initScreenMode();

            if (stage != null) {
                stage.setViewport(viewPort);
            }

            if (cameraPositioner != null) {
                cameraPositioner = new CameraPositioner(camera, virtualHeightHalf, virtualWidthHalf);
            }

            if (maxViewPort != null) {
                passepartout = new Passepartout(
                        width, height,
                        maxViewPort.getWidth(), maxViewPort.getHeight(),
                        virtualWidth, virtualHeight);
            }
        }
        if (stage != null && viewPort != null) {
            stage.setViewport(viewPort);
        }
        if (uiStage != null && uiViewPort != null) {
            uiStage.setViewport(uiViewPort);
        }
        camera.viewportWidth = width;
        camera.viewportHeight = height;

        if (viewPort != null) {
            viewPort.update(width, height, false);
        }
        if (uiViewPort != null) {
            uiViewPort.update(width, height, true);
        }

        if (camera != null) {
            camera.update();
        }

        if (threeDManager != null && threeDManager.isInitialized()) threeDManager.resize(width, height);
        StageActivity stageActivity = StageActivity.activeStageActivity.get();
        if (stageActivity != null && stageActivity.getNeo3DEngine() != null) {
            try {
                stageActivity.getNeo3DEngine().resize(width, height);
            } catch (Throwable t) {
                Log.e("StageListener", "neo3D resize failed", t);
            }
        }
        if (fastTwoDManager != null) fastTwoDManager.resize(width, height);
        if (pathfindingManager != null) pathfindingManager.resize(width, height);
        if (transitionManager != null) transitionManager.resize(width, height);

        EventWrapper resizeEvent = new EventWrapper(new EventId(EventId.WINDOW_RESIZED), false);
        if (project != null) project.fireToAllSprites(resizeEvent);
    }


	public void executeExitScriptsSynchronously() {
				Log.d("StageListener", "Force-executing exit scripts...");
		Project project = ProjectManager.getInstance().getCurrentProject();
		if (project == null || sprites == null) {
					Log.e("StageListener", "Cannot execute exit scripts, project or sprites are null.");
			return;
		}

		for (Sprite sprite : sprites) {
			for (Script script : sprite.getScriptList()) {

				if (script instanceof ExitProjectScript && !script.isCommentedOut()) {
										Log.d("StageListener", "Found exit script in sprite: " + sprite.getName());

					ScriptSequenceAction sequence = sprite.createSequenceAction(script);




					sequence.act(Float.MAX_VALUE);
				}
			}
		}
				Log.d("StageListener", "Finished executing exit scripts.");
	}



	public void broadcastEventToAllSprites(EventId eventId) {

		if (sprites == null) {
			return;
		}

		for (Sprite sprite : sprites.receiversFor(eventId)) {
			Multimap<EventId, ScriptSequenceAction> eventMap = sprite.getIdToEventThreadMap();
			if (eventMap != null && eventMap.containsKey(eventId)) {
				for (ScriptSequenceAction sequence : eventMap.get(eventId)) {
					sequence.restart();
					sprite.look.addAction(sequence);
				}
			}
		}
	}

	public void resetCamera() {
		if (camera != null) {
			camera.position.set(0, 0, 0);

			camera.zoom = 1.0f;

			camera.rotate(-cameraRotation);
			cameraRotation = 0f;

			camera.update();
		}
	}

	private void resetPreload() {
		if (systemLoadingActor != null) {
			systemLoadingActor.remove();
			systemLoadingActor.dispose();
			systemLoadingActor = null;
		}
		if (pixmapPreloader != null) {
			pixmapPreloader.cancel();
			pixmapPreloader = null;
		}
		preloaded = false;
		preloading = false;
		progressiveInitActive = false;
		progressiveInitSprites = null;
		progressiveGlobalSprites = null;
	}

	private void rebuildDirtyTilemapPhysics() {
		if (physicsWorld == null || drawing.tilemaps.isEmpty()) return;
		for (Sprite sprite : drawing.tilemaps) {
			LookData lookData = sprite.look.getLookData();
			if (lookData instanceof TilemapLookData) {
				TilemapRuntimeManager.getOrCreate((TilemapLookData) lookData)
						.rebuildIfDirty(physicsWorld, sprite);
			}
		}
	}

	@Override
	public void dispose() {
		menuPaused = false;
		restoreFrameRate();
		try {
		resetPreload();
		executeExitScriptsSynchronously();

		SceneFileAction.cancelScene();
		NetworkEventDelivery.shutdown(this);
		stopProjectListeners();
		clearBackups();
		TilemapRuntimeManager.disposeAll(physicsWorld);
		drawing.clear();

		retireWorld(physicsWorld);
		if (project != null) {
			for (Scene item : project.getSceneList()) retireWorld(item.detachPhysicsWorld());
			if (project.hasGlobalScene()) retireWorld(project.getGlobalScene().detachPhysicsWorld());
		}
		physicsWorld = null;
		globalSceneSprites.clear();
		releaseRetiredWorlds();

		if (stage != null) {
			for (Actor actor : new Array<>(stage.getActors())) {
				if (actor instanceof Look) {
					((Look) actor).destroy();
				} else if (actor instanceof ShowTextActor) actor.remove();
			}
		}
		if (uiStage != null) {
			for (Actor actor : new Array<>(uiStage.getActors())) {
				if (actor instanceof Look) {
					((Look) actor).destroy();
				} else if (actor instanceof ShowTextActor) actor.remove();
			}
		}
        if (stage != null) {
            stage.dispose();
            stage = null;
        }
		if (uiStage != null) {
			uiStage.dispose();
			uiStage = null;
		}
		if (vmScreenMesh != null) {
			vmScreenMesh.dispose();
		}
		Look.disposeSharedEffectShader();
		ParticleManager.getInstance().dispose();
		if (vncSwizzleShader != null) {
			vncSwizzleShader.dispose();
		}
		if (!finished) {
			this.finish();
		}

		teardownNeo3DEngine();

		StageActivity stageActivity = StageActivity.activeStageActivity.get();
		if (stageActivity != null) {
			stageActivity.removeAllNativeViews();
		}

        if (fastTwoDManager != null) {
            org.catrobat.catroid.fast2d.mirror.MirrorScene.get().clear(fastTwoDManager);
            fastTwoDManager.dispose();
            fastTwoDManager = null;
        }
        if (pathfindingManager != null) {
            pathfindingManager.dispose();
            pathfindingManager = null;
        }
        if (transitionManager != null) {
            transitionManager.dispose();
            transitionManager = null;
        }

		RenderManager.INSTANCE.dispose();

        try {
            if (MainMenuActivity.pythonEngine != null) {
                MainMenuActivity.pythonEngine.clearEnvironment();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }

		disposeStageButKeepActors();
		font.dispose();
		axes.dispose();
		ColorAtXYDetection.Companion.disposeShared();
		org.catrobat.catroid.sensing.ColorDetection.Companion.disposeShared();

		GlobalShaderManager.INSTANCE.dispose();
		GlobalShaderManager.INSTANCE.clear();

		SoundCacheManager.getInstance().release();

		disposeTextures();
		disposeClonedSprites();

		SoundManager.getInstance().clear();
		PhysicsShapeBuilder.getInstance().reset();
		embroideryPatternManager = null;
		if (penActor != null) {
			penActor.dispose();
		}

		if(plotActor != null) {
			plotActor.dispose();
		}

		if (lightmapRenderer != null) {
			try {
				if (com.badlogic.gdx.Gdx.app != null
						&& com.badlogic.gdx.Gdx.graphics != null) {
					lightmapRenderer.dispose();
				} else {
					lightmapRenderer.dropProxies();
				}
			} catch (Throwable e) {
				e.printStackTrace();
			}
			lightmapRenderer = null;
		}
		lightManager2D = null;
		if (vmTexture != null) {
			vmTexture.dispose();
			vmTexture = null;
		}

		if (StageListenerHolder.INSTANCE.getListener() == this) {
			StageListenerHolder.INSTANCE.setListener(null);
		}
		} catch (Throwable t) {
			Log.e("StageListener", "Error during stage teardown; ignored to prevent app crash on exit", t);
		} finally {
			renderThread = null;
			releaseProjectRendering();
			Look.resetDirtyQueues();
			TouchingSpriteTrigger.invalidateGrid();
		}
	}

	public void finish() {
		finished = true;
	}

	public void requestTakingScreenshot(@NonNull String screenshotName,
										@NonNull ScreenshotSaverCallback screenshotCallback) {
		this.screenshotName = screenshotName;
		this.screenshotSaverCallback = screenshotCallback;
		makeScreenshot = true;
		requestPausedFrame();
	}

	private void notifyScreenshotCallbackAndCleanup(Boolean success) {
		if (screenshotSaverCallback != null) {
			screenshotSaverCallback.screenshotSaved(success);
			this.screenshotSaverCallback = null;
		} else {
						Log.e("StageListener", "Lost reference to screenshot callback");
		}
	}

	public byte[] getPixels(int x, int y, int width, int height) {
		testX = x;
		testY = y;
		testWidth = width;
		testHeight = height;
		testPixelsLatch = new CountDownLatch(1);
		makeTestPixels = true;
		requestPausedFrame();
		try {
			testPixelsLatch.await();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return new byte[0];
		}
		byte[] copyOfTestPixels = new byte[testPixels.length];
		System.arraycopy(testPixels, 0, copyOfTestPixels, 0, testPixels.length);
		return copyOfTestPixels;
	}

	public void toggleScreenMode() {
		switch (project.getScreenMode()) {
			case MAXIMIZE:
				project.setScreenMode(ScreenModes.STRETCH);
				break;
			case STRETCH:
				project.setScreenMode(ScreenModes.MAXIMIZE);
				break;
		}

		initScreenMode();
	}

	public void clearBackground() {
		penActor.reset();
		plotActor.reset();
	}

	private void initScreenMode() {
        int currentWidth = Gdx.graphics.getWidth();
        int currentHeight = Gdx.graphics.getHeight();

        if (currentWidth <= 0) currentWidth = ScreenValues.currentScreenResolution.getWidth();
        if (currentHeight <= 0) currentHeight = ScreenValues.currentScreenResolution.getHeight();

        screenshotWidth = ScreenValues.getResolutionForProject(project).getWidth();
        screenshotHeight = ScreenValues.getResolutionForProject(project).getHeight();

		switch (project.getScreenMode()) {
			case STRETCH:
				screenshotX = 0;
				screenshotY = 0;
				viewPort = new ScalingViewport(Scaling.stretch, virtualWidth, virtualHeight, camera);
				shapeRenderer.identity();
				break;
			case MAXIMIZE:
				float yScale = 1.0f;
				float xScale = 1.0f;
				if (screenshotWidth != maxViewPort.getWidth() && maxViewPort.getWidth() > 0) {
					xScale = screenshotWidth / (float) maxViewPort.getWidth();
				}
				if (screenshotHeight != maxViewPort.getHeight() && maxViewPort.getHeight() > 0) {
					yScale = screenshotHeight / (float) maxViewPort.getHeight();
				}

				screenshotWidth = maxViewPort.getWidth();
				screenshotHeight = maxViewPort.getHeight();
				screenshotX = maxViewPort.getOffsetX();
				screenshotY = maxViewPort.getOffsetY();

				viewPort = new ExtendViewport(virtualWidth, virtualHeight, camera);
				shapeRenderer.scale(xScale, yScale, 1.0f);
				break;
			default:
				break;
		}

        if (stage != null) {
            stage.setViewport(viewPort);
        }

        viewPort.update(currentWidth, currentHeight, false);
        camera.position.set(0, 0, 0);
        camera.update();
        shapeRenderer.updateMatrices();
	}

	private void disposeTextures() {
		List<Scene> scenes = new ArrayList<>(project.getSceneList());
		if (project.hasGlobalScene()) {
			scenes.add(project.getGlobalScene());
		}
		for (Scene scene : scenes) {
			for (Sprite sprite : scene.getSpriteList()) {
				for (LookData lookData : sprite.getLookList()) {
					lookData.dispose();
				}
			}
		}
		LookAtlas.dispose();
	}

	private void disposeStageButKeepActors() {
		if (stage != null) {
			stage.unfocusAll();
		}
		if (batch != null) {
			batch.dispose();
		}
	}

	public void gamepadPressed(String buttonType) {

		if (project == null) {
						Log.e("StageListener", "Gamepad event received, but project is null. Ignoring.");
			return;
		}
		EventId eventId = new GamepadEventId(buttonType);
		EventWrapper gamepadEvent = new EventWrapper(eventId, false);
		project.fireToAllSprites(gamepadEvent);
	}

	public void addActor(Actor actor) {
		stage.addActor(actor);
	}

	public Stage getStage() {
		return stage;
	}

	private void setSchedulerStateForAllLooks(@ThreadScheduler.SchedulerState int state) {
		if (stage == null) {
			return;
		}
		Array<Actor> actors = stage.getActors();
		for (int i = 0; i < actors.size; i++) {
			Actor actor = actors.get(i);
			if (actor instanceof Look) {
				((Look) actor).setSchedulerState(state);
			}
		}
	}

	public void setBubbleActorForSprite(Sprite sprite, ShowBubbleActor showBubbleActor) {
		addActor(showBubbleActor);
		bubbleActorMap.put(sprite, showBubbleActor);
	}

	public void removeBubbleActorForSprite(Sprite sprite) {
		ShowBubbleActor actor = getBubbleActorForSprite(sprite);
		if (actor != null) {
			actor.close();
			if (getStage() != null && getStage().getActors() != null) {
				getStage().getActors().removeValue(actor, true);
			}
			bubbleActorMap.remove(sprite);
		}
	}

	public ShowBubbleActor getBubbleActorForSprite(Sprite sprite) {
		return bubbleActorMap.get(sprite);
	}

	public void removeCloneByIndex(int index) {
		Sprite spriteToRemove = clonesByIndex.get(index);
		if (spriteToRemove != null) {
			removeClonedSpriteFromStage(spriteToRemove);
		}
	}

	public void removeCloneByIndexAndSprite(Sprite targetSprite, int index) {
		Sprite spriteToRemove = clonesByIndex.get(index);
		if (spriteToRemove != null && spriteToRemove.myOriginal != targetSprite) {
			spriteToRemove = null;
		}
		if (spriteToRemove != null) {
			removeClonedSpriteFromStage(spriteToRemove);
		}
	}

	public List<Sprite> getSpritesFromStage() {
		return sprites;
	}

	public int getCloneCount(String name) {
		return sprites == null ? 0 : sprites.cloneCount(name);
	}

	public int getSpritesVersion() {
		return spritesVersion;
	}

	public int nextCloneIndex() {
		return cloneCounter.get();
	}

	@VisibleForTesting
	public static class StageBackup {
		Scene scene;

		List<Sprite> sprites;
		Array<Actor> actors;
		PenActor penActor;
		PlotActor plotActor;
		EmbroideryPatternManager embroideryPatternManager;
		Map<Sprite, ShowBubbleActor> bubbleActorMap;
		List<SoundBackup> soundBackupList;

		boolean paused;
		boolean finished;
		boolean flashState;
		long timeToVibrate;

		IPhysicsWorld physicsWorld;
		OrthographicCamera camera;
		Sprite spriteToFocusOn;
		Batch batch;
		BitmapFont font;
		Passepartout passepartout;
		Viewport viewPort;

		boolean axesOn;
		float deltaActionTimeDivisor;
		boolean cameraRunning;
	}

	private StageBackup saveToBackup() {
		StageBackup backup = new StageBackup();
		backup.scene = scene;
		CameraManager cameraManager = StageActivity.getActiveCameraManager();
		VibrationManager vibrationManager = StageActivity.getActiveVibrationManager();

		backup.sprites = new ArrayList<>(sprites);
		backup.sprites.removeAll(globalSceneSprites);
		backup.actors = new Array<>(stage.getActors());
		backup.penActor = penActor;
		backup.plotActor = plotActor;
		backup.bubbleActorMap = new HashMap<>(bubbleActorMap);
		backup.embroideryPatternManager = embroideryPatternManager;

		backup.paused = paused;
		backup.finished = finished;
		backup.flashState = cameraManager != null && cameraManager.getFlashOn();
		if (backup.flashState) {
			cameraManager.disableFlash();
		}
		if (vibrationManager != null && vibrationManager.hasActiveVibration()) {
			vibrationManager.pause();
			backup.timeToVibrate = vibrationManager.getTimeToVibrate();
			vibrationManager.reset();
		}
		backup.physicsWorld = physicsWorld;
		backup.camera = camera;
		backup.spriteToFocusOn = cameraPositioner.getSpriteToFocusOn();
		cameraPositioner.reset();
		backup.batch = batch;
		backup.font = font;
		backup.passepartout = passepartout;
		backup.viewPort = viewPort;

		backup.axesOn = axesOn;
		backup.deltaActionTimeDivisor = deltaActionTimeDivisor;
		backup.cameraRunning = cameraManager != null && cameraManager.isCameraActive();
		if (backup.cameraRunning) {
			cameraManager.pause();
		}
		backup.soundBackupList = new ArrayList<>();
		backup.soundBackupList.addAll(SoundManager.getInstance().getPlayingSoundBackups());
		return backup;
	}

	private void restoreFromBackup(StageBackup backup) {
		resetPreload();
		TouchingSpriteTrigger.invalidateGrid();
		sprites = new StageSprites(backup.sprites);
		spritesVersion++;
		rebuildCloneIndex();
		loadGlobalSprites();
		drawing.clear();
		for (Sprite sprite : sprites) drawing.add(sprite);
		NetworkEventDelivery.enterScene(this, project, scene);
		CameraManager cameraManager = StageActivity.getActiveCameraManager();
		VibrationManager vibrationManager = StageActivity.getActiveVibrationManager();

		stage.clear();
		for (Actor actor : backup.actors) {
			stage.addActor(actor);
		}

		penActor = backup.penActor;
		plotActor = backup.plotActor;

		bubbleActorMap.clear();
		bubbleActorMap.putAll(backup.bubbleActorMap);

		embroideryPatternManager = backup.embroideryPatternManager;

		paused = backup.paused;
		finished = backup.finished;
		if (backup.flashState && cameraManager != null) {
			cameraManager.enableFlash();
		}
		if (backup.timeToVibrate > 0 && vibrationManager != null) {
			vibrationManager.setTimeToVibrate(backup.timeToVibrate);
			vibrationManager.resume();
		} else if (vibrationManager != null) {
			vibrationManager.pause();
		}
		physicsWorld = backup.physicsWorld;
		camera = backup.camera;
		cameraPositioner.setSpriteToFocusOn(backup.spriteToFocusOn);
		cameraPositioner.updateCameraPositionForFocusedSprite();
		batch = backup.batch;
		font = backup.font;
		passepartout = backup.passepartout;
		viewPort = backup.viewPort;
		axesOn = backup.axesOn;
		deltaActionTimeDivisor = backup.deltaActionTimeDivisor;
		if (backup.cameraRunning && cameraManager != null) {
			StageActivity.runOnMainThread(new Runnable() {
				@Override
				public void run() {
					cameraManager.resume();
				}
			});
		}
		for (SoundBackup soundBackup : backup.soundBackupList) {
			SoundManager.getInstance().playSoundFileWithStartTime(soundBackup.getPathToSoundFile(),
					soundBackup.getStartedBySprite(), soundBackup.getCurrentPosition());
		}
		initStageInputListener();
		cacheBeforeUpdateScripts();
		cacheAfterUpdateScripts();
	}

	private void rebuildCloneIndex() {
		invalidateClonesCache();
		clonesByIndex.clear();
		for (Sprite sprite : sprites) {
			if (sprite.isClone) {
				clonesByIndex.put(sprite.cloneIndex, sprite);
			}
		}
	}

	private float calculateScreenRatio() {
		XmlHeader header = ProjectManager.getInstance().getCurrentProject().getXmlHeader();
		float deviceDiagonalPixel = (float) Math.sqrt(Math.pow(Gdx.graphics.getWidth(), 2) + Math.pow(Gdx.graphics.getHeight(), 2));
		float creatorDiagonalPixel = (float) Math.sqrt(Math.pow(header.getVirtualScreenWidth(), 2)
				+ Math.pow(header.getVirtualScreenHeight(), 2));
		return creatorDiagonalPixel / deviceDiagonalPixel;
	}

	@VisibleForTesting
	public String getScreenshotPath() {
		return scene.getDirectory().getAbsolutePath() + "/";
	}

    public void executeConsoleScript(Sprite targetSprite, Script script) {
        if (targetSprite == null || script == null) return;

        Gdx.app.postRunnable(() -> {
            try {
                ScriptSequenceAction sequence = targetSprite.createSequenceAction(script);
                sequence.restart();

                targetSprite.look.addAction(sequence);

            } catch (Exception e) {
				Log.e("RuntimeConsole", "Failed to execute sandbox script", e);
            }
        });
    }

    public void setActorZIndexSafely(com.badlogic.gdx.scenes.scene2d.Actor actor, int desiredZIndex) {
        if (actor == null || stage == null) return;
        com.badlogic.gdx.utils.Array<com.badlogic.gdx.scenes.scene2d.Actor> actors = stage.getActors();
        if (actors == null || actors.size == 0) return;

        int safeZIndex = Math.max(0, Math.min(desiredZIndex, actors.size - 1));
        actor.setZIndex(safeZIndex);
    }
}
