package org.catrobat.catroid.editor;

import android.annotation.SuppressLint;
import androidx.appcompat.app.AlertDialog;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Choreographer;
import android.view.GestureDetector;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.GestureDetectorCompat;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.preference.PreferenceManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.android.AndroidFragmentApplication;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Json;
import com.badlogic.gdx.utils.JsonWriter;
import com.flask.colorpicker.ColorPickerView;
import com.flask.colorpicker.builder.ColorPickerDialogBuilder;

import org.catrobat.catroid.BuildConfig;
import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.R;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scene;
import org.catrobat.catroid.neo3d.Neo3DEngine;
import org.catrobat.catroid.neo3d.Neo3DFacade;
import org.catrobat.catroid.neo3d.Neo3DGameObject;
import org.catrobat.catroid.neo3d.Neo3DScene;
import org.catrobat.catroid.raptor.GameObject;
import org.catrobat.catroid.raptor.ParticleSystem3DComponent;
import org.catrobat.catroid.raptor.SceneData;
import org.catrobat.catroid.raptor.SceneManager;
import org.catrobat.catroid.raptor.ThreeDManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public class EditorActivity extends AppCompatActivity implements AndroidFragmentApplication.Callbacks, HierarchyAdapter.OnItemClickListener {

    private DrawerLayout drawerLayout;
    private SceneManager sceneManager;
    private InspectorManager inspectorManager;
    private ListView hierarchyListView;
    private RecyclerView hierarchyRecyclerView;
    private HierarchyAdapter hierarchyAdapter;
    private final List<HierarchyAdapter.HierarchyItem> hierarchyItems = new ArrayList<>();
    private final List<GameObject> hierarchyObjects = new ArrayList<>();

    public EditorListener editorListener;
    private Gizmo gizmo;
    final GridSnap gridSnap = new GridSnap();
    private MenuItem gridToggle;
    private MenuItem gridStep;

    private ItemTouchHelper touchHelper;
    private HierarchyDragCallback hierarchyDragCallback;
    private boolean uiInitialized = false;
    private View mainContentView;
    private View leftDrawerView;

    private GameObject currentSelectedObject = null;
    private View quickActions;
    private UndoManager undoManager;

    private Thread.UncaughtExceptionHandler defaultCrashHandler;
    private Thread.UncaughtExceptionHandler installedCrashHandler;
    private static final String AUTOSAVE_FILE_NAME = "_recovery_autosave.rscene";
    private String currentSceneFileName = null;
    private int sceneReadRequest;

    private enum EditorSceneMode { LEGACY, NEO3D }

    private EditorSceneMode editorSceneMode = EditorSceneMode.LEGACY;
    private Neo3DEngine neo3DEngine;
    private SurfaceView neo3dSurfaceView;
    private boolean neo3dSurfaceShown;
    private String neo3DSceneId;
    private final List<String> neo3DObjectIds = new ArrayList<>();
    private String selectedNeo3DObjectId;
    private long neo3DLastFrameNanos;
    private float neo3DTouchDownX;
    private float neo3DTouchDownY;
    private long neo3DTouchDownTime;

    private final Choreographer.FrameCallback neo3DFrameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (editorSceneMode != EditorSceneMode.NEO3D || neo3DSceneId == null || !Neo3DFacade.isReady()) {
                neo3DLastFrameNanos = 0;
                return;
            }
            float dt = neo3DLastFrameNanos == 0 ? 0.016f
                    : Math.min((frameTimeNanos - neo3DLastFrameNanos) / 1_000_000_000f, 0.1f);
            neo3DLastFrameNanos = frameTimeNanos;
            try {
                Neo3DFacade.facadeUpdate(neo3DSceneId, dt, frameTimeNanos);
            } catch (Throwable t) {
                Log.e("EditorActivity", "Neo3D frame update failed", t);
            }
            updateNeo3DViewport();
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null || ProjectManager.getInstance().getCurrentProject() == null) {
            finish();
            return;
        }
        setupCrashHandler();
        setContentView(R.layout.editor_activity);
        setupNeo3DEditorSurface();

        setupToolbarAndDrawer();

        if (savedInstanceState == null) {
            EditorFragment fragment = new EditorFragment();
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.fragment_container, fragment)
                    .commitNow();
            this.editorListener = fragment.getListener();
        }

        OnBackPressedCallback callback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START);
                } else if (drawerLayout.isDrawerOpen(GravityCompat.END)) {
                    drawerLayout.closeDrawer(GravityCompat.END);
                } else {
                    showExitConfirmationDialog();
                }
            }
        };
        getOnBackPressedDispatcher().addCallback(this, callback);
    }

    public void onEditorReady(SceneManager manager, ThreeDManager TDmanager) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || TDmanager.isDisposed()) return;
            this.undoManager = new UndoManager(this);
            findViewById(R.id.btn_undo).setOnClickListener(v -> undoManager.undo());
            findViewById(R.id.btn_redo).setOnClickListener(v -> undoManager.redo());
            onEngineReset(manager, TDmanager);
            checkForRecovery();
        });
    }

    public void onObjectSelected(GameObject go) {
        onObjectSelected(go, true);
    }

    void refreshSelectionAfterHistory() {
        runOnUiThread(() -> {
            GameObject sel = currentSelectedObject;
            if (sel != null && sceneManager != null && sceneManager.findGameObject(sel.id) != sel) {
                sel = null;
            }
            currentSelectedObject = sel;

            if (inspectorManager != null) {
                inspectorManager.populateInspector(sel);
            }
            if (quickActions != null) {
                quickActions.setVisibility(sel != null ? View.VISIBLE : View.GONE);
            }
            if (hierarchyAdapter != null) {
                hierarchyAdapter.setSelectedObject(sel);
            }
            if (editorListener != null && editorListener.getGizmo() != null) {
                editorListener.getGizmo().setSelectedObject(sel);
            }
        });
    }

    public void onObjectSelected(GameObject go, boolean showInspector) {
        runOnUiThread(() -> {
            if (inspectorManager != null && currentSelectedObject != go) {
                inspectorManager.populateInspector(go);
                currentSelectedObject = go;
            }

            if (quickActions != null) {
                quickActions.setVisibility(go != null ? View.VISIBLE : View.GONE);
            }

            if (go != null && showInspector && drawerLayout != null) {
                drawerLayout.openDrawer(GravityCompat.END);
            }

            if (hierarchyAdapter != null) {
                hierarchyAdapter.setSelectedObject(go);
            }
            if (editorListener != null && editorListener.getGizmo() != null) {
                editorListener.getGizmo().setSelectedObject(go);
            }
        });
    }

    private void setupToolbarAndDrawer() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        drawerLayout = findViewById(R.id.drawer_layout);
        mainContentView = findViewById(R.id.main_content_coordinator);
        leftDrawerView = findViewById(R.id.left_drawer);
        ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(this, drawerLayout, toolbar,
                R.string.navigation_drawer_open, R.string.navigation_drawer_close);

        drawerLayout.addDrawerListener(new DrawerLayout.DrawerListener() {
            @Override
            public void onDrawerSlide(@NonNull View drawerView, float slideOffset) {
                if (mainContentView != null && drawerView != null && leftDrawerView != null) {
                    if (drawerView.getId() == leftDrawerView.getId()) {
                        mainContentView.setTranslationX(drawerView.getWidth() * slideOffset);
                    } else {
                        mainContentView.setTranslationX(-drawerView.getWidth() * slideOffset);
                    }
                }
            }
            @Override
            public void onDrawerOpened(@NonNull View drawerView) {
                drawerView.requestLayout();
            }
            @Override public void onDrawerClosed(@NonNull View drawerView) {}
            @Override public void onDrawerStateChanged(int newState) {}
        });

        toggle.syncState();
    }

    private void setupUI() {
        if (uiInitialized) {
            if (hierarchyDragCallback != null) {
                hierarchyDragCallback.setSceneManager(sceneManager);
            }
            updateHierarchy();
            return;
        }
        uiInitialized = true;

        hierarchyRecyclerView = findViewById(R.id.hierarchy_recyclerview);
        DraggableLinearLayoutManager layoutManager = new DraggableLinearLayoutManager(this);
        hierarchyRecyclerView.setLayoutManager(layoutManager);
        hierarchyAdapter = new HierarchyAdapter(this);
        hierarchyRecyclerView.setAdapter(hierarchyAdapter);

        quickActions = findViewById(R.id.quick_actions_panel);


        ItemTouchHelper.Callback callback = new HierarchyDragCallback(
                hierarchyAdapter, sceneManager, this, layoutManager);
        hierarchyDragCallback = (HierarchyDragCallback) callback;

        this.touchHelper = new ItemTouchHelper(callback);
        touchHelper.attachToRecyclerView(hierarchyRecyclerView);

        if (PreferenceManager.getDefaultSharedPreferences(this).getBoolean("pref_pc_mode_enabled", false)) {
            findViewById(R.id.btn_cam_w).setVisibility(View.GONE);
            findViewById(R.id.btn_cam_a).setVisibility(View.GONE);
            findViewById(R.id.btn_cam_s).setVisibility(View.GONE);
            findViewById(R.id.btn_cam_d).setVisibility(View.GONE);
            findViewById(R.id.btn_cam_q).setVisibility(View.GONE);
            findViewById(R.id.btn_cam_e).setVisibility(View.GONE);
            findViewById(R.id.btn_cam_shift).setVisibility(View.GONE);
        }


        hierarchyRecyclerView.addOnItemTouchListener(new RecyclerView.OnItemTouchListener() {

            private final GestureDetectorCompat gestureDetector = new GestureDetectorCompat(hierarchyRecyclerView.getContext(),
                    new GestureDetector.SimpleOnGestureListener() {
                        @Override
                        public void onLongPress(MotionEvent e) {

                            View child = hierarchyRecyclerView.findChildViewUnder(e.getX(), e.getY());
                            if (child != null) {
                                RecyclerView.ViewHolder vh = hierarchyRecyclerView.getChildViewHolder(child);
                                if (vh != null) {


                                    drawerLayout.requestDisallowInterceptTouchEvent(true);

                                    touchHelper.startDrag(vh);
                                }
                            }
                        }
                    });

            @Override
            public boolean onInterceptTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {

                gestureDetector.onTouchEvent(e);


                if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) {
                    drawerLayout.requestDisallowInterceptTouchEvent(false);
                }

                return false;
            }

            @Override
            public void onTouchEvent(@NonNull RecyclerView rv, @NonNull MotionEvent e) {}

            @Override
            public void onRequestDisallowInterceptTouchEvent(boolean disallowIntercept) {}
        });

        findViewById(R.id.btn_add_empty).setOnClickListener(v ->
                Gdx.app.postRunnable(() -> {
                    GameObject newGo = sceneManager.createGameObject("Empty");
                    if (newGo != null) {
                        undoManager.pushCommand(new Commands.AddCommand(sceneManager, newGo));
                        runOnUiThread(() -> updateAndSelect(newGo));
                    }
                }));

        findViewById(R.id.btn_add_cube).setOnClickListener(v ->
                Gdx.app.postRunnable(() -> {
                    GameObject newGo = sceneManager.createPrimitive("cube");
                    if (newGo != null) {
                        undoManager.pushCommand(new Commands.AddCommand(sceneManager, newGo));
                        runOnUiThread(() -> updateAndSelect(newGo));
                    }
                }));

        findViewById(R.id.btn_add_sphere).setOnClickListener(v ->
                Gdx.app.postRunnable(() -> {
                    GameObject newGo = sceneManager.createPrimitive("sphere");
                    if (newGo != null) {
                        undoManager.pushCommand(new Commands.AddCommand(sceneManager, newGo));
                        runOnUiThread(() -> updateAndSelect(newGo));
                    }
                }));

        updateHierarchy();

        setupCameraButton(R.id.btn_cam_w, 0, 0, 1);
        setupCameraButton(R.id.btn_cam_s, 0, 0, -1);
        setupCameraButton(R.id.btn_cam_a, -1, 0, 0);
        setupCameraButton(R.id.btn_cam_d, 1, 0, 0);
        setupCameraButton(R.id.btn_cam_q, 0, -1, 0);
        setupCameraButton(R.id.btn_cam_e, 0, 1, 0);

        Button shiftButton = findViewById(R.id.btn_cam_shift);
        shiftButton.setOnTouchListener((v, event) -> {
            if (editorListener == null) return false;

            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                editorListener.onCameraAccelerate(true);
            } else if (event.getAction() == MotionEvent.ACTION_UP
                    || event.getAction() == MotionEvent.ACTION_CANCEL) {
                editorListener.onCameraAccelerate(false);
            }
            return true;
        });

        EditText searchBar = findViewById(R.id.hierarchy_search);
        searchBar.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                hierarchySearchHandler.removeCallbacks(hierarchySearchRunnable);
                final String query = s.toString();
                hierarchySearchRunnable = () -> {
                    if (hierarchyAdapter != null) {
                        hierarchyAdapter.filter(query);
                    }
                };
                hierarchySearchHandler.postDelayed(hierarchySearchRunnable, HIERARCHY_SEARCH_DEBOUNCE_MS);
            }
            @Override
            public void afterTextChanged(Editable s) {}
        });

        findViewById(R.id.btn_quick_inspector).setOnClickListener(v -> {
            if (currentSelectedObject != null) {
                drawerLayout.openDrawer(GravityCompat.END);
            }
        });

        findViewById(R.id.btn_quick_particles).setOnClickListener(v -> {
            GameObject target = currentSelectedObject;
            SceneManager manager = sceneManager;
            if (target == null || manager == null) return;
            if (target.hasComponent(ParticleSystem3DComponent.class)) {
                ParticleEditorActivity.Companion.launch(this, target.id, false);
                return;
            }
            new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                    .setTitle(R.string.component_particle_3d)
                    .setMessage(R.string.editor_3d_particles_add_prompt)
                    .setPositiveButton(android.R.string.yes, (dialog, which) -> {
                        if (target != currentSelectedObject || manager != sceneManager) return;
                        ParticleSystem3DComponent ps3d = new ParticleSystem3DComponent();
                        target.addComponent(ps3d);
                        manager.postForObject(target, () -> {
                            if (target.getComponent(ParticleSystem3DComponent.class) != ps3d) return;
                            manager.engine.createParticleProxy(target.id);
                            manager.engine.updateParticleEffect3D(target.id, ps3d, target.transform.worldTransform);
                        });
                        if (inspectorManager != null) {
                            inspectorManager.populateInspector(target);
                        }
                        ParticleEditorActivity.Companion.launch(this, target.id, false);
                    })
                    .setNegativeButton(android.R.string.no, null)
                    .show();
        });

        findViewById(R.id.btn_mass_delete).setOnClickListener(v -> {
            String query = ((EditText)findViewById(R.id.hierarchy_search)).getText().toString().trim();
            if (query.isEmpty()) return;

            new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                    .setTitle(R.string.editor_3d_mass_delete_title)
                    .setMessage(getString(R.string.editor_3d_mass_delete_msg, query))
                    .setPositiveButton(R.string.editor_3d_delete_all, (dialog, which) -> {
                        Gdx.app.postRunnable(() -> {
                            Commands.CompositeCommand compositeDelete = new Commands.CompositeCommand();
                            List<GameObject> toRemove = new ArrayList<>();
                            final String lowerQuery = query.toLowerCase(java.util.Locale.ROOT);

                            for (GameObject go : sceneManager.getAllGameObjects().values()) {
                                if (go.name.toLowerCase(java.util.Locale.ROOT).contains(lowerQuery)) {
                                    toRemove.add(go);
                                }
                            }

                            for (GameObject go : toRemove) {
                                if (sceneManager.findGameObject(go.id) != go) continue;
                                compositeDelete.addCommand(new Commands.DeleteCommand(sceneManager, go));
                                sceneManager.removeGameObject(go);
                            }

                            if (!compositeDelete.isEmpty()) {
                                undoManager.pushCommand(compositeDelete);
                            }

                            runOnUiThread(() -> {
                                updateHierarchy();
                                onObjectSelected(null, false);
                                Toast.makeText(this, getString(R.string.editor_3d_removed_objects_toast, toRemove.size()), Toast.LENGTH_SHORT).show();
                            });
                        });
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        });

        findViewById(R.id.btn_quick_rotate_to_cam).setOnClickListener(v -> alignToCamera(currentSelectedObject, true));

        findViewById(R.id.btn_quick_duplicate).setOnLongClickListener(v -> {
            if (currentSelectedObject == null) return false;

            View viewDialog = getLayoutInflater().inflate(R.layout.dialog_array_duplicate, null);
            EditText inputAmount = viewDialog.findViewById(R.id.edit_array_count);
            EditText inputDist = viewDialog.findViewById(R.id.edit_array_step);
            Spinner spinAxis = viewDialog.findViewById(R.id.spinner_array_axis);

            String[] axesOptions = {
                    getString(R.string.editor_3d_axis_x),
                    getString(R.string.editor_3d_axis_y),
                    getString(R.string.editor_3d_axis_z),
                    getString(R.string.editor_3d_axis_cam_forward)
            };
            ArrayAdapter<String> spinAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, axesOptions);
            spinAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinAxis.setAdapter(spinAdapter);

            new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                    .setView(viewDialog)
                    .setPositiveButton(R.string.editor_3d_clone, (dialog, which) -> {
                        try {
                            int count = Integer.parseInt(inputAmount.getText().toString());
                            float step = Float.parseFloat(inputDist.getText().toString());
                            if (count < 1 || count > 1000 || !Float.isFinite(step)) {
                                throw new IllegalArgumentException("Invalid duplication parameters");
                            }
                            int axisIdx = spinAxis.getSelectedItemPosition();
                            GameObject source = currentSelectedObject;

                            Gdx.app.postRunnable(() -> {
                                Commands.CompositeCommand bulkAdd = new Commands.CompositeCommand();
                                Vector3 offset = new Vector3();

                                if (axisIdx == 0) offset.set(step, 0, 0);
                                else if (axisIdx == 1) offset.set(0, step, 0);
                                else if (axisIdx == 2) offset.set(0, 0, step);
                                else if (threeDManager != null) offset.set(threeDManager.getCamera().direction).scl(step);
                                else offset.set(step, 0, 0);

                                int added = 0;
                                for (int i = 1; i <= count; i++) {
                                    GameObject copy = sceneManager.cloneGameObject(source, null);
                                    if (copy != null) {
                                        copy.transform.position.add(offset.x * i, offset.y * i, offset.z * i);
                                        bulkAdd.addCommand(new Commands.AddCommand(sceneManager, copy));
                                        added++;
                                    }
                                }

                                sceneManager.updateWorldTransforms();

                                if (!bulkAdd.isEmpty()) {
                                    undoManager.pushCommand(bulkAdd);
                                }

                                final int createdCount = added;
                                runOnUiThread(() -> {
                                    updateHierarchy();
                                    Toast.makeText(this, getString(R.string.editor_3d_created_objects_toast, createdCount), Toast.LENGTH_SHORT).show();
                                });
                            });

                        } catch (Exception e) {
                            Toast.makeText(this, R.string.editor_3d_error_inputs, Toast.LENGTH_SHORT).show();
                        }
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        });

        findViewById(R.id.btn_quick_move_to_cam).setOnClickListener(v -> alignToCamera(currentSelectedObject, false));

        findViewById(R.id.btn_quick_duplicate).setOnClickListener(v -> {
            final GameObject original = currentSelectedObject;
            if (original == null) {
                return;
            }
            Gdx.app.postRunnable(() -> {
                GameObject copy = sceneManager.cloneGameObject(original, null);
                if (copy != null && copy.transform != null) {
                    undoManager.pushCommand(new Commands.AddCommand(sceneManager, copy));
                    runOnUiThread(() -> {
                        updateHierarchy();
                        onObjectSelected(copy, false);
                        Toast.makeText(this, R.string.editor_3d_duplicated, Toast.LENGTH_SHORT).show();
                    });
                }
            });
        });

        findViewById(R.id.btn_quick_focus).setOnClickListener(v -> {
            if (currentSelectedObject != null && threeDManager != null) {
                Vector3 pos = currentSelectedObject.transform.worldTransform.getTranslation(new Vector3());

                Gdx.app.postRunnable(() -> {
                    Camera cam = threeDManager.getCamera();
                    cam.position.set(pos.x + 7, pos.y + 7, pos.z + 7);
                    cam.up.set(0, 1, 0);
                    cam.lookAt(pos);
                    cam.update();
                });

                Toast.makeText(this, getString(R.string.editor_3d_focused_on, currentSelectedObject.name), Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btn_quick_delete).setOnClickListener(v -> {
            final GameObject target = currentSelectedObject;
            if (target != null) {
                Gdx.app.postRunnable(() -> {
                    undoManager.pushCommand(new Commands.DeleteCommand(sceneManager, target));
                    sceneManager.removeGameObject(target);
                    runOnUiThread(() -> {
                        onObjectSelected(null);
                        updateHierarchy();
                    });
                });
            }
        });
    }

    void alignToCamera(GameObject target, boolean rotate) {
        SceneManager scene = sceneManager;
        if (target == null || scene == null) return;
        scene.postForObject(target, () -> {
            Camera camera = scene.engine.getCamera();
            Vector3 pos = target.transform.position.cpy();
            Quaternion rot = target.transform.rotation.cpy();
            Vector3 scale = target.transform.scale.cpy();
            if (rotate) {
                Quaternion local = camera.view.getRotation(new Quaternion(), true).conjugate();
                GameObject parent = scene.findGameObject(target.parentId);
                if (parent != null) {
                    local.mulLeft(parent.transform.worldTransform.getRotation(new Quaternion(), true).conjugate());
                }
                scene.setRotation(target, local);
            } else {
                scene.repositionObjectAndChildren(target, camera.position);
            }
            undoManager.pushCommand(new Commands.TransformCommand(scene, target, pos, rot, scale));
            runOnUiThread(() -> {
                if (scene != sceneManager || currentSelectedObject != target) return;
                inspectorManager.populateInspector(target);
                Toast.makeText(this, rotate ? R.string.editor_3d_aligned_to_cam : R.string.editor_3d_moved_to_view,
                        Toast.LENGTH_SHORT).show();
            });
        });
    }

    @Override
    public void onItemClick(GameObject gameObject) {
        gizmo.setSelectedObject(gameObject);
        onObjectSelected(gameObject);
        drawerLayout.closeDrawer(GravityCompat.START);
    }

    private void setupCameraButton(int buttonId, float vx, float vy, float vz) {
        Button button = findViewById(buttonId);
        button.setOnTouchListener((v, event) -> {
            if (editorListener == null) return false;

            if (event.getAction() == MotionEvent.ACTION_DOWN) {
                editorListener.onCameraMove(vx, vy, vz);
            } else if (event.getAction() == MotionEvent.ACTION_UP
                    || event.getAction() == MotionEvent.ACTION_CANCEL) {
                editorListener.onCameraMove(-vx, -vy, -vz);
            }
            return true;
        });
    }

    private void updateAndSelect(GameObject go) {
        updateHierarchy();
        onObjectSelected(go);
        drawerLayout.closeDrawer(GravityCompat.START);
    }

    public InspectorManager getInspectorManager() {
        return inspectorManager;
    }

    public void updateHierarchy() {
        if (sceneManager == null || hierarchyAdapter == null) return;

        hierarchyItems.clear();


        List<GameObject> rootObjects = new ArrayList<>();
        for (GameObject go : sceneManager.getAllGameObjects().values()) {
            if (go.parentId == null) {
                rootObjects.add(go);
            }
        }
        rootObjects.sort(Comparator.comparing(go -> go.name, String.CASE_INSENSITIVE_ORDER));


        for (GameObject root : rootObjects) {
            addGameObjectToHierarchyList(root, 0);
        }


        hierarchyAdapter.updateData(hierarchyItems);
    }

    private void addGameObjectToHierarchyList(GameObject go, int depth) {
        StringBuilder prefix = new StringBuilder(depth * 4);
        for (int i = 0; i < depth; i++) {
            prefix.append("    ");
        }
        String displayName = prefix + go.name;

        hierarchyItems.add(new HierarchyAdapter.HierarchyItem(go, displayName, sceneManager.isObjectActiveInHierarchy(go)));

        if (!go.childrenIds.isEmpty()) {
            List<GameObject> children = new ArrayList<>();
            for (String childId : go.childrenIds) {
                GameObject child = sceneManager.findGameObject(childId);
                if (child != null) children.add(child);
            }
            children.sort(Comparator.comparing(child -> child.name, String.CASE_INSENSITIVE_ORDER));

            for (GameObject child : children) {
                addGameObjectToHierarchyList(child, depth + 1);
            }
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.editor_tools_menu, menu);
        getMenuInflater().inflate(R.menu.editor_toolbar_menu, menu);
        gridToggle = menu.findItem(R.id.action_grid_snap);
        gridStep = menu.findItem(R.id.action_grid_step);
        updateGridMenu();
        MenuItem translateItem = menu.findItem(R.id.tool_translate);
        if (translateItem != null) {
            translateItem.setChecked(true);
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (editorListener != null) {
            if (id == R.id.tool_hand) {
                editorListener.setCurrentTool(EditorTool.HAND);
                item.setChecked(true);
                return true;
            } else if (id == R.id.tool_translate) {
                editorListener.setCurrentTool(EditorTool.TRANSLATE);
                item.setChecked(true);
                return true;
            } else if (id == R.id.tool_rotate) {
                editorListener.setCurrentTool(EditorTool.ROTATE);
                item.setChecked(true);
                return true;
            } else if (id == R.id.tool_scale) {
                editorListener.setCurrentTool(EditorTool.SCALE);
                item.setChecked(true);
                return true;
            }
        }
        if (id == R.id.action_grid_snap) {
            gridSnap.enabled = !gridSnap.enabled;
            item.setChecked(gridSnap.enabled);
            return true;
        } else if (id == R.id.action_grid_step) {
            showGridStepDialog();
            return true;
        } else if (id == R.id.action_save_scene) {
            showSaveSceneDialog();
            return true;
        } else if (id == R.id.action_load_scene) {
            showLoadSceneDialog();
            return true;
        } else if (id == R.id.action_scene_settings) {
            showSceneSettingsDialog();
            return true;
        } else if (id == R.id.action_clear_scene) {
            if (editorListener == null || !requireEngineReady()) {
                return true;
            }
            new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                    .setTitle(R.string.editor_3d_clear_scene_title)
                    .setMessage(R.string.editor_3d_clear_scene_msg)
                    .setPositiveButton(R.string.editor_3d_clear_btn, (dialog, which) -> {
                        sceneReadRequest++;
                        deleteRecoveryFile();
                        currentSceneFileName = null;
                        if (editorListener != null) {
                            editorListener.resetEngine();
                        }
                        Toast.makeText(this, R.string.editor_3d_cleared_toast, Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        } else if (id == R.id.action_exit) {
            showExitConfirmationDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void updateGridMenu() {
        if (gridToggle == null || gridStep == null) return;
        boolean visible = editorSceneMode == EditorSceneMode.LEGACY;
        gridToggle.setVisible(visible).setChecked(gridSnap.enabled);
        gridStep.setVisible(visible);
    }

    private void showGridStepDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog);
        EditText input = new EditText(builder.getContext());
        input.setSingleLine();
        input.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789.,"));
        input.setRawInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setHint(R.string.editor_3d_grid_step_hint);
        input.setText(gridSnap.stepText());
        input.selectAll();
        AlertDialog dialog = builder.setTitle(R.string.editor_3d_grid_step)
                .setMessage(R.string.editor_3d_grid_step_message)
                .setView(input)
                .setPositiveButton(R.string.editor_3d_apply, null)
                .setNegativeButton(R.string.cancel, null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (!gridSnap.apply(input.getText().toString())) {
                input.setError(getString(R.string.editor_3d_grid_step_error));
                return;
            }
            updateGridMenu();
            dialog.dismiss();
        });
    }

    private void showSaveSceneDialog() {
        showSaveSceneDialog(null);
    }

    public void onEngineReset(SceneManager manager, ThreeDManager engine) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed() || engine.isDisposed()) return;
            if (undoManager != null) undoManager.clear();
            if (inspectorManager != null) inspectorManager.cancelPendingUpdates();
            this.sceneManager = manager;
            this.threeDManager = engine;
            this.inspectorManager = new InspectorManager(this, manager, engine);
            EditorFragment fragment = (EditorFragment) getSupportFragmentManager().findFragmentById(R.id.fragment_container);
            if (fragment != null && fragment.getListener() != null) {
                this.editorListener = fragment.getListener();
                this.gizmo = fragment.getListener().getGizmo();
                if (this.gizmo != null) {
                    this.inspectorManager.setGizmo(this.gizmo);
                }
            }
            currentSelectedObject = null;
            if (inspectorManager != null) {
                inspectorManager.populateInspector(null);
            }
            if (hierarchyAdapter != null) {
                hierarchyAdapter.setSelectedObject(null);
            }
            if (quickActions != null) {
                quickActions.setVisibility(View.GONE);
            }
            setupUI();
        });
    }

    private int libGdxColorToAndroidColor(com.badlogic.gdx.graphics.Color gdxColor) {
        int r = (int)(gdxColor.r * 255);
        int g = (int)(gdxColor.g * 255);
        int b = (int)(gdxColor.b * 255);
        int a = (int)(gdxColor.a * 255);
        return android.graphics.Color.argb(a, r, g, b);
    }

    private void showSceneSettingsDialog() {
        if (sceneManager == null) return;

        View dialogView = getLayoutInflater().inflate(R.layout.dialog_scene_settings, null);
        Button colorButton = dialogView.findViewById(R.id.btn_sky_color);
        SeekBar ambientSeekBar = dialogView.findViewById(R.id.seekbar_ambient_light);
        TextView ambientValueText = dialogView.findViewById(R.id.text_ambient_value);
        TextView skyboxPathText = dialogView.findViewById(R.id.text_skybox_path);
        Button selectSkyboxButton = dialogView.findViewById(R.id.btn_select_skybox);
        ImageButton clearSkyboxButton = dialogView.findViewById(R.id.btn_clear_skybox);

        EditText shadowDistEdit = dialogView.findViewById(R.id.edit_shadow_distance);
        android.widget.Spinner shadowResSpinner = dialogView.findViewById(R.id.spinner_shadow_resolution);
        Button applyShadowsBtn = dialogView.findViewById(R.id.btn_apply_shadows);

        android.widget.CheckBox csmCheckBox = dialogView.findViewById(R.id.checkbox_csm);
        android.view.View csmLayout = dialogView.findViewById(R.id.layout_csm_factor);
        EditText csmFactorEdit = dialogView.findViewById(R.id.edit_csm_factor);
        android.widget.TextView csmHintText = dialogView.findViewById(R.id.text_csm_hint);


        String[] resolutions = {"2", "64", "128", "256", "512", "1024", "2048", "4096", "8192", "16384", "32768"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, R.layout.simple_spinner_item_white_text, resolutions);
        adapter.setDropDownViewResource(R.layout.simple_spinner_dropdown_item_white_text);
        shadowResSpinner.setAdapter(adapter);


        if (threeDManager != null) {
            SceneData settings = new SceneData();
            sceneManager.copyShadowSettings(settings);
            shadowDistEdit.setText(String.valueOf(settings.shadowSize));
            csmCheckBox.setChecked(settings.useCSM);
            csmFactorEdit.setText(String.valueOf(settings.csmSplitFactor));

            String currentRes = String.valueOf((int) settings.shadowResolution);
            for (int i = 0; i < resolutions.length; i++) {
                if (resolutions[i].equals(currentRes)) {
                    shadowResSpinner.setSelection(i);
                    break;
                }
            }
        }

        Runnable updateCsmVisibility = () -> {
            boolean checked = csmCheckBox.isChecked();
            csmLayout.setVisibility(checked ? View.VISIBLE : View.GONE);
            csmHintText.setVisibility(checked ? View.VISIBLE : View.GONE);
        };
        updateCsmVisibility.run();
        csmCheckBox.setOnCheckedChangeListener((btn, isChecked) -> updateCsmVisibility.run());

        applyShadowsBtn.setOnClickListener(v -> {
            try {
                float size = Float.parseFloat(shadowDistEdit.getText().toString());
                int res = Integer.parseInt(shadowResSpinner.getSelectedItem().toString());
                boolean enableCsm = csmCheckBox.isChecked();
                float csmFactor = enableCsm ? Float.parseFloat(csmFactorEdit.getText().toString()) : 4f;

                SceneManager manager = sceneManager;
                if (manager != null && !manager.engine.isDisposed()) {
                    Gdx.app.postRunnable(() -> manager.applyShadowSettings(size, res, enableCsm, csmFactor));
                    scheduleSceneAutosave();
                    Toast.makeText(this, "Shadow settings applied.", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Toast.makeText(this, "Invalid shadow values.", Toast.LENGTH_SHORT).show();
                e.printStackTrace();
            }
        });


        float currentIntensity = sceneManager.ambientIntensity;
        com.badlogic.gdx.graphics.Color skyColor = new Color(sceneManager.skyR, sceneManager.skyG, sceneManager.skyB, 1f);
        int initialAndroidColor = libGdxColorToAndroidColor(skyColor);

        colorButton.setBackgroundColor(initialAndroidColor);

        skyboxPathText.setText(sceneManager.skyboxPath != null && !sceneManager.skyboxPath.isEmpty() ? sceneManager.skyboxPath : "None");
        clearSkyboxButton.setVisibility(sceneManager.skyboxPath != null && !sceneManager.skyboxPath.isEmpty() ? View.VISIBLE : View.GONE);

        selectSkyboxButton.setOnClickListener(v -> showSkyboxPicker(skyboxPathText, clearSkyboxButton));
        clearSkyboxButton.setOnClickListener(v -> {
            sceneManager.setSkybox(null);
            skyboxPathText.setText("None");
            clearSkyboxButton.setVisibility(View.GONE);
        });

        ambientSeekBar.setProgress((int)(currentIntensity * 100));
        ambientValueText.setText(String.format("%.2f", currentIntensity));

        ambientSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                float intensity = progress / 100.0f;
                ambientValueText.setText(String.format("%.2f", intensity));
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                float intensity = seekBar.getProgress() / 100.0f;
                Gdx.app.postRunnable(() -> sceneManager.setBackgroundLightIntensity(intensity));
            }
        });

        colorButton.setOnClickListener(v -> {
            ColorPickerDialogBuilder
                    .with(this)
                    .setTitle(getString(R.string.editor_3d_choose_sky_color))
                    .initialColor(initialAndroidColor)
                    .wheelType(ColorPickerView.WHEEL_TYPE.FLOWER)
                    .density(12)
                    .setPositiveButton(getString(android.R.string.ok), (dialog, selectedColor, allColors) -> {
                        colorButton.setBackgroundColor(selectedColor);

                        int a = android.graphics.Color.alpha(selectedColor);
                        int r = android.graphics.Color.red(selectedColor);
                        int g = android.graphics.Color.green(selectedColor);
                        int b = android.graphics.Color.blue(selectedColor);

                        final float libgdx_r = r / 255f;
                        final float libgdx_g = g / 255f;
                        final float libgdx_b = b / 255f;

                        Gdx.app.postRunnable(() -> sceneManager.setSkyColor(libgdx_r, libgdx_g, libgdx_b));})
                    .setNegativeButton("Cancel", null)
                    .build()
                    .show();
        });

        EditText pointLightsEditor = dialogView.findViewById(R.id.edit_point_lights);
        EditText spotLightsEditor = dialogView.findViewById(R.id.edit_spot_lights);
        EditText dirLightsEditor = dialogView.findViewById(R.id.edit_dir_lights);
        EditText bonesEditor = dialogView.findViewById(R.id.edit_bones);
        Button applyButton = dialogView.findViewById(R.id.btn_apply_performance);


        final ThreeDManager.SceneSettings currentSettings = threeDManager.getSceneSettings();

        pointLightsEditor.setText(String.valueOf(currentSettings.numPointLights));
        spotLightsEditor.setText(String.valueOf(currentSettings.numSpotLights));
        dirLightsEditor.setText(String.valueOf(currentSettings.numDirectionalLights));
        bonesEditor.setText(String.valueOf(currentSettings.numBones));

        AlertDialog dialog = new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                .setTitle(getString(R.string.editor_3d_scene_settings))
                .setView(dialogView)
                .setPositiveButton(getString(R.string.editor_3d_close), null)
                .create();

        applyButton.setOnClickListener(v -> {
            try {
                ThreeDManager.SceneSettings newSettings = new ThreeDManager.SceneSettings();
                newSettings.numPointLights = Integer.parseInt(pointLightsEditor.getText().toString());
                newSettings.numSpotLights = Integer.parseInt(spotLightsEditor.getText().toString());
                newSettings.numDirectionalLights = Integer.parseInt(dirLightsEditor.getText().toString());
                newSettings.numBones = Math.min(256, Integer.parseInt(bonesEditor.getText().toString()));

                new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                        .setTitle("Restart 3D Engine")
                        .setMessage("Applying these settings requires reloading the 3D editor. Unsaved changes might be lost. Continue?")
                        .setPositiveButton("Restart", (d, which) -> {
                            if (editorListener != null) {
                                sceneReadRequest++;
                                editorListener.changeSettings(newSettings);
                                Toast.makeText(this, "3D Engine restarted with new settings.", Toast.LENGTH_SHORT).show();
                                dialog.dismiss();
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();

            } catch (NumberFormatException e) {
                Toast.makeText(this, "Please enter valid numbers.", Toast.LENGTH_SHORT).show();
            }
        });

        dialog.show();
    }

    private void showSkyboxPicker(TextView pathTextView, View clearButton) {
        Project currentProject = ProjectManager.getInstance().getCurrentProject();
        if (currentProject == null) {
            Toast.makeText(this, "Cannot access project files.", Toast.LENGTH_SHORT).show();
            return;
        }
        File projectFilesDir = currentProject.getFilesDir();
        File[] allFiles = projectFilesDir.listFiles();
        if (allFiles == null) {
            Toast.makeText(this, "Cannot access project files.", Toast.LENGTH_SHORT).show();
            return;
        }

        final List<String> textureFiles = new ArrayList<>();
        for (File file : allFiles) {
            String name = file.getName().toLowerCase();
            if (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".hdr")) {
                textureFiles.add(file.getName());
            }
        }

        if (textureFiles.isEmpty()) {
            Toast.makeText(this, R.string.editor_3d_no_textures_found, Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                .setTitle(getString(R.string.editor_3d_select_skybox))
                .setItems(textureFiles.toArray(new String[0]), (dialog, which) -> {
                    String selectedFile = textureFiles.get(which);
                    sceneManager.skyboxPath = selectedFile;
                    sceneManager.setSkybox(selectedFile);
                    pathTextView.setText(selectedFile);
                    clearButton.setVisibility(View.VISIBLE);
                })
                .show();
    }

    private boolean requireEngineReady() {
        if (sceneManager == null || sceneManager.engine.isDisposed()) {
            Toast.makeText(this, R.string.editor_3d_engine_not_ready, Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private AlertDialog exitDialog;
    private AlertDialog recoveryDialog;

    private void showExitConfirmationDialog() {
        if (exitDialog != null && exitDialog.isShowing()) {
            return;
        }
        exitDialog = new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                .setTitle(R.string.editor_3d_exit_title)
                .setMessage(R.string.editor_3d_exit_msg)
                .setPositiveButton(R.string.editor_3d_save_exit, (dialog, which) -> {
                    showSaveSceneDialog(this::finish);
                })
                .setNeutralButton(R.string.editor_3d_exit_no_save, (dialog, which) -> {
                    deleteRecoveryFile();
                    finish();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void showSaveSceneDialog(Runnable onSaveComplete) {
        if (!requireEngineReady()) {
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog);

        final EditText input = new EditText(builder.getContext());
        input.setHint("my_level_1");
        if (currentSceneFileName != null && currentSceneFileName.endsWith(".rscene")) {
            input.setText(currentSceneFileName.substring(0, currentSceneFileName.length() - 7));
            input.setSelection(input.getText().length());
        }

        builder.setTitle(R.string.editor_3d_save_scene_as)
                .setMessage(R.string.editor_3d_enter_file_name)
                .setView(input)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    String rawName = input.getText().toString().trim();
                    if (rawName.isEmpty()) {
                        Toast.makeText(this, R.string.editor_3d_file_name_empty, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String sanitized = sanitizeFileName(rawName);
                    if (sanitized.isEmpty() || sanitized.startsWith("_recovery")) {
                        Toast.makeText(this, R.string.editor_3d_file_name_invalid, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String fileNameWithExt = sanitized + ".rscene";

                    File projectDir = ProjectManager.getInstance().getCurrentProject().getFilesDir();
                    if (new File(projectDir, fileNameWithExt).exists()
                            && !fileNameWithExt.equals(currentSceneFileName)) {
                        new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                                .setTitle(R.string.editor_3d_overwrite_title)
                                .setMessage(getString(R.string.editor_3d_overwrite_msg, fileNameWithExt))
                                .setPositiveButton(R.string.save,
                                        (d, w) -> writeSceneToFile(fileNameWithExt, onSaveComplete))
                                .setNegativeButton(R.string.cancel, null)
                                .show();
                        return;
                    }
                    writeSceneToFile(fileNameWithExt, onSaveComplete);
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private void writeSceneToFile(String fileNameWithExt, Runnable onSaveComplete) {
        final SceneManager manager = sceneManager;
        Gdx.app.postRunnable(() -> {
            if (manager == null || manager.engine.isDisposed()) return;
            final String sceneJson;
            try {
                SceneData sceneData = manager.getCurrentSceneData();
                Json json = manager.getJson();
                json.setOutputType(JsonWriter.OutputType.json);
                json.setUsePrototypes(false);
                json.setIgnoreUnknownFields(true);
                sceneJson = json.toJson(sceneData);
            } catch (Exception e) {
                Log.e("EditorActivity", "Scene serialize failed", e);
                runOnUiThread(() -> Toast.makeText(this,
                        R.string.editor_3d_scene_save_failed, Toast.LENGTH_LONG).show());
                return;
            }

            Thread t = new Thread(() -> {
                boolean saved;
                try {
                    writeSceneFileAtomically(fileNameWithExt, sceneJson);
                    saved = true;
                } catch (Exception e) {
                    Log.e("EditorActivity", "Scene save failed", e);
                    saved = false;
                }
                final boolean success = saved;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed() || manager != sceneManager || manager.engine.isDisposed()) return;
                    if (success) {
                        currentSceneFileName = fileNameWithExt;
                        deleteRecoveryFile();
                        Toast.makeText(this,
                                getString(R.string.editor_3d_scene_saved, fileNameWithExt),
                                Toast.LENGTH_SHORT).show();
                        if (onSaveComplete != null) {
                            onSaveComplete.run();
                        }
                    } else {
                        Toast.makeText(this,
                                R.string.editor_3d_scene_save_failed, Toast.LENGTH_LONG).show();
                    }
                });
            }, "editor-save");
            t.start();
        });
    }

    private static String sanitizeFileName(String name) {
        String cleaned = name.replaceAll("[\\\\/:*?\"<>|\u0000-\u001f]", "").trim();
        if (cleaned.equals(".") || cleaned.equals("..")) {
            return "";
        }
        return cleaned;
    }

    private static void replaceFileAtomically(File tmpFile, File targetFile) throws Exception {
        File backupFile = new File(targetFile.getParent(), targetFile.getName() + ".bak");
        boolean hadTarget = targetFile.exists();
        if (hadTarget) {
            if (backupFile.exists()) {
                backupFile.delete();
            }
            if (!targetFile.renameTo(backupFile)) {
                throw new java.io.IOException("Could not back up " + targetFile.getName());
            }
        }
        if (!tmpFile.renameTo(targetFile)) {
            if (hadTarget) {
                backupFile.renameTo(targetFile);
            }
            throw new java.io.IOException("Could not move " + tmpFile.getName() + " to " + targetFile.getName());
        }
        if (hadTarget) {
            backupFile.delete();
        }
    }

    private void writeSceneFileAtomically(String fileNameWithExt, String sceneJson) throws Exception {
        File projectDir = ProjectManager.getInstance().getCurrentProject().getFilesDir();
        File targetFile = new File(projectDir, fileNameWithExt);
        File tmpFile = new File(projectDir, fileNameWithExt + ".tmp");

        try (java.io.FileWriter writer = new java.io.FileWriter(tmpFile)) {
            writer.write(sceneJson);
        }
        replaceFileAtomically(tmpFile, targetFile);
    }

    private void showLoadSceneDialog() {
        if (!requireEngineReady()) {
            return;
        }

        File projectFilesDir = ProjectManager.getInstance().getCurrentProject().getFilesDir();
        File[] allFiles = projectFilesDir.listFiles((dir, name) ->
                name.toLowerCase().endsWith(".rscene") && !name.equals(AUTOSAVE_FILE_NAME));
        if (allFiles == null) {
            allFiles = new File[0];
        }

        int sceneOffset = BuildConfig.FEATURE_NEO3D_ENABLED ? 1 : 0;
        String[] sceneNames = new String[allFiles.length + sceneOffset];
        if (BuildConfig.FEATURE_NEO3D_ENABLED) {
            sceneNames[0] = getString(R.string.editor_3d_neo3d_entry);
        }
        for(int i = 0; i < allFiles.length; i++) {
            sceneNames[i + sceneOffset] = allFiles[i].getName();
        }
        final File[] rsceneFiles = allFiles;

        new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                .setTitle(R.string.editor_3d_load_scene)
                .setItems(sceneNames, (dialog, which) -> {
                    if (BuildConfig.FEATURE_NEO3D_ENABLED && which == 0) {
                        openNeo3DMode();
                        return;
                    }
                    File selectedFile = rsceneFiles[which - sceneOffset];
                    new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                            .setTitle(R.string.editor_3d_load_scene)
                            .setMessage(R.string.editor_3d_load_unsaved_msg)
                            .setPositiveButton(R.string.save,
                                    (d, w) -> showSaveSceneDialog(() -> loadSceneFile(selectedFile)))
                            .setNeutralButton(R.string.editor_3d_load_no_save,
                                    (d, w) -> loadSceneFile(selectedFile))
                            .setNegativeButton(R.string.cancel, null)
                            .show();
                })
                .show();
    }

    private void loadSceneFile(File selectedFile) {
        SceneManager previous = sceneManager;
        EditorSceneMode mode = editorSceneMode;
        int request = ++sceneReadRequest;
        Toast.makeText(this, getString(R.string.editor_3d_loading_scene, selectedFile.getName()), Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            SceneData data = SceneManager.readScene(new FileHandle(selectedFile));
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed() || request != sceneReadRequest || previous != sceneManager
                        || previous == null || previous.engine.isDisposed() || mode != editorSceneMode) return;
                if (data == null) onSceneReadFailed();
                else openSceneFile(selectedFile, data);
            });
        }, "editor-scene-read").start();
    }

    private void openSceneFile(File selectedFile, SceneData data) {
        EditorFragment fragment = (EditorFragment) getSupportFragmentManager().findFragmentById(R.id.fragment_container);
        if (fragment != null && fragment.getListener() != null) {
            fragment.getListener().resetWithScene(data, data.renderSettings);
            currentSceneFileName = selectedFile.getName();
            setEditorSceneMode(EditorSceneMode.LEGACY);
            restoreLegacyHierarchyAdapter();

            updateHierarchy();
            onObjectSelected(null);
        }
    }

    private void setupNeo3DEditorSurface() {
        if (!BuildConfig.FEATURE_NEO3D_ENABLED) {
            return;
        }
        try {
            neo3DEngine = Neo3DEngine.create(this, Neo3DEngine.BackendType.AUTO);
            Neo3DFacade.install(neo3DEngine);
            ViewGroup container = findViewById(R.id.fragment_container);
            neo3dSurfaceView = new SurfaceView(this);
            neo3dSurfaceView.setZOrderOnTop(false);
            neo3dSurfaceView.setZOrderMediaOverlay(false);
            container.addView(neo3dSurfaceView, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            neo3dSurfaceView.setVisibility(View.GONE);
            neo3dSurfaceView.setOnTouchListener((v, event) -> {
                if (editorSceneMode != EditorSceneMode.NEO3D) {
                    return false;
                }
                if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                    neo3DTouchDownX = event.getX();
                    neo3DTouchDownY = event.getY();
                    neo3DTouchDownTime = System.currentTimeMillis();
                } else if (event.getAction() == android.view.MotionEvent.ACTION_UP) {
                    float dx = event.getX() - neo3DTouchDownX;
                    float dy = event.getY() - neo3DTouchDownY;
                    if (System.currentTimeMillis() - neo3DTouchDownTime < 300
                            && dx * dx + dy * dy < 400) {
                        pickNeo3DObject(event.getX(), event.getY());
                    }
                }
                return true;
            });
            neo3DEngine.attachSurfaceView(neo3dSurfaceView);
        } catch (Throwable t) {
            Log.e("EditorActivity", "Neo3D editor setup failed", t);
            neo3DEngine = null;
            neo3dSurfaceView = null;
        }
    }

    private void setEditorSceneMode(EditorSceneMode mode) {
        editorSceneMode = mode;
        updateGridMenu();
        EditorFragment fragment = (EditorFragment) getSupportFragmentManager().findFragmentById(R.id.fragment_container);
        View legacyView = fragment != null ? fragment.getView() : null;
        boolean neo3d = mode == EditorSceneMode.NEO3D;
        if (legacyView != null) {
            legacyView.setVisibility(neo3d ? View.GONE : View.VISIBLE);
        }
        if (touchHelper != null && hierarchyRecyclerView != null) {
            touchHelper.attachToRecyclerView(neo3d ? null : hierarchyRecyclerView);
        }
        if (neo3d) {
            neo3DLastFrameNanos = 0;
            Choreographer.getInstance().postFrameCallback(neo3DFrameCallback);
        } else {
            Choreographer.getInstance().removeFrameCallback(neo3DFrameCallback);
        }
        updateNeo3DViewport();
    }

    private void updateNeo3DViewport() {
        if (neo3dSurfaceView == null) {
            return;
        }
        boolean shouldShow = editorSceneMode == EditorSceneMode.NEO3D
                && neo3DEngine != null
                && neo3DEngine.getBackend().isFilament()
                && neo3DEngine.getLoadedModelCount() > 0;
        if (shouldShow == neo3dSurfaceShown) {
            return;
        }
        neo3dSurfaceShown = shouldShow;
        neo3dSurfaceView.setVisibility(shouldShow ? View.VISIBLE : View.GONE);
    }

    private void openNeo3DMode() {
        if (!BuildConfig.FEATURE_NEO3D_ENABLED || !Neo3DFacade.isReady()) {
            Toast.makeText(this, R.string.editor_3d_neo3d_unavailable, Toast.LENGTH_LONG).show();
            return;
        }
        closeNeo3DMode();
        try {
            Project project = ProjectManager.getInstance().getCurrentProject();
            Scene projectScene = ProjectManager.getInstance().getCurrentlyPlayingScene();
            neo3DSceneId = Neo3DFacade.facadeCreateScene("Editor");
            Neo3DFacade.facadeLoadScene(project, projectScene, neo3DSceneId);
        } catch (Throwable t) {
            Log.e("EditorActivity", "Neo3D editor scene load failed", t);
            closeNeo3DMode();
            return;
        }
        currentSceneFileName = null;
        selectedNeo3DObjectId = null;
        setEditorSceneMode(EditorSceneMode.NEO3D);
        populateNeo3DHierarchy();
        onObjectSelected(null);
    }

    private void closeNeo3DMode() {
        if (!BuildConfig.FEATURE_NEO3D_ENABLED) {
            neo3DSceneId = null;
            neo3DObjectIds.clear();
            selectedNeo3DObjectId = null;
            return;
        }
        Choreographer.getInstance().removeFrameCallback(neo3DFrameCallback);
        try {
            if (neo3DSceneId != null && Neo3DFacade.isReady()) {
                Neo3DFacade.facadeDeleteScene(neo3DSceneId);
            }
        } catch (Throwable t) {
            Log.e("EditorActivity", "Neo3D editor scene close failed", t);
        }
        neo3DSceneId = null;
        neo3DObjectIds.clear();
        selectedNeo3DObjectId = null;
    }

    private void populateNeo3DHierarchy() {
        if (hierarchyRecyclerView == null || neo3DSceneId == null || !Neo3DFacade.isReady()) {
            return;
        }
        Neo3DScene neoScene = Neo3DFacade.getEngineForTest().getScene(neo3DSceneId);
        if (neoScene == null) {
            return;
        }
        List<String> names = new ArrayList<>();
        neo3DObjectIds.clear();
        for (Neo3DGameObject obj : neoScene.getAllObjects()) {
            names.add(obj.getName());
            neo3DObjectIds.add(obj.getId());
        }
        hierarchyRecyclerView.setAdapter(new Neo3DNameAdapter(names, position -> {
            if (position < 0 || position >= neo3DObjectIds.size()) {
                return;
            }
            String objectId = neo3DObjectIds.get(position);
            if (objectId.equals(selectedNeo3DObjectId)) {
                showNeo3DTransformDialog(objectId);
            } else {
                selectNeo3DObject(objectId);
            }
        }, neo3DObjectIds.indexOf(selectedNeo3DObjectId)));
    }

    private void selectNeo3DObject(String objectId) {
        selectedNeo3DObjectId = objectId;
        if (hierarchyRecyclerView != null && hierarchyRecyclerView.getAdapter() instanceof Neo3DNameAdapter) {
            ((Neo3DNameAdapter) hierarchyRecyclerView.getAdapter())
                    .setSelectedPosition(neo3DObjectIds.indexOf(objectId));
        }
    }

    private void pickNeo3DObject(float x, float y) {
        if (neo3DSceneId == null || !Neo3DFacade.isReady() || neo3dSurfaceView == null) {
            return;
        }
        try {
            String pickedId = Neo3DFacade.facadePickObject(neo3DSceneId, x,
                    neo3dSurfaceView.getHeight() - y);
            if (pickedId != null && !pickedId.isEmpty()) {
                selectNeo3DObject(pickedId);
            }
        } catch (Throwable t) {
            Log.e("EditorActivity", "Neo3D pick failed", t);
        }
    }

    private void showNeo3DTransformDialog(String objectId) {
        if (neo3DSceneId == null || !Neo3DFacade.isReady()) {
            return;
        }
        Neo3DScene neoScene = Neo3DFacade.getEngineForTest().getScene(neo3DSceneId);
        Neo3DGameObject obj = neoScene == null ? null : neoScene.getObject(objectId);
        if (obj == null) {
            return;
        }
        float[] pos = obj.getTransform().getPosition();
        float[] eul = obj.getTransform().getEulerDeg();
        float[] scl = obj.getTransform().getScale();
        android.widget.GridLayout grid = new android.widget.GridLayout(this);
        grid.setColumnCount(3);
        EditText[] fields = new EditText[9];
        float[] initial = {pos[0], pos[1], pos[2], eul[0], eul[1], eul[2], scl[0], scl[1], scl[2]};
        for (int i = 0; i < 9; i++) {
            EditText field = new EditText(this);
            field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                    | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                    | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
            field.setText(String.valueOf(initial[i]));
            fields[i] = field;
            grid.addView(field);
        }
        final float[] oldPos = pos;
        final float[] oldEul = eul;
        final float[] oldScl = scl;
        new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                .setTitle(obj.getName())
                .setView(grid)
                .setPositiveButton(R.string.save, (dialog, which) -> {
                    float[] newPos = {parseFloat(fields[0], oldPos[0]), parseFloat(fields[1], oldPos[1]), parseFloat(fields[2], oldPos[2])};
                    float[] newEul = {parseFloat(fields[3], oldEul[0]), parseFloat(fields[4], oldEul[1]), parseFloat(fields[5], oldEul[2])};
                    float[] newScl = {parseFloat(fields[6], oldScl[0]), parseFloat(fields[7], oldScl[1]), parseFloat(fields[8], oldScl[2])};
                    applyNeo3DTransform(objectId, newPos, newEul, newScl);
                    if (getUndoManager() != null) {
                        getUndoManager().pushCommand(new UndoManager.EditorCommand() {
                            @Override
                            public void undo() {
                                applyNeo3DTransform(objectId, oldPos, oldEul, oldScl);
                            }

                            @Override
                            public void redo() {
                                applyNeo3DTransform(objectId, newPos, newEul, newScl);
                            }
                        });
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private float parseFloat(EditText field, float fallback) {
        try {
            return Float.parseFloat(field.getText().toString());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void applyNeo3DTransform(String objectId, float[] pos, float[] eul, float[] scl) {
        if (neo3DSceneId == null || !Neo3DFacade.isReady()) {
            return;
        }
        try {
            Neo3DFacade.facadeSetPosition(neo3DSceneId, objectId, pos[0], pos[1], pos[2]);
            Neo3DFacade.facadeSetRotation(neo3DSceneId, objectId, eul[0], eul[1], eul[2]);
            Neo3DFacade.facadeSetScale(neo3DSceneId, objectId, scl[0], scl[1], scl[2]);
        } catch (Throwable t) {
            Log.e("EditorActivity", "Neo3D transform apply failed", t);
        }
    }

    private static class Neo3DNameAdapter extends RecyclerView.Adapter<Neo3DNameAdapter.NameViewHolder> {
        interface OnNameClickListener {
            void onNameClick(int position);
        }

        private final List<String> names;
        private final OnNameClickListener clickListener;
        private int selectedPosition;

        Neo3DNameAdapter(List<String> names, OnNameClickListener clickListener, int selectedPosition) {
            this.names = names;
            this.clickListener = clickListener;
            this.selectedPosition = selectedPosition;
        }

        void setSelectedPosition(int selectedPosition) {
            int old = this.selectedPosition;
            this.selectedPosition = selectedPosition;
            if (old >= 0) {
                notifyItemChanged(old);
            }
            if (selectedPosition >= 0) {
                notifyItemChanged(selectedPosition);
            }
        }

        static class NameViewHolder extends RecyclerView.ViewHolder {
            final TextView textView;

            NameViewHolder(TextView textView) {
                super(textView);
                this.textView = textView;
            }
        }

        @Override
        public NameViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            TextView textView = new TextView(parent.getContext());
            textView.setTextColor(0xFFFFFFFF);
            int padding = (int) (16 * parent.getContext().getResources().getDisplayMetrics().density);
            textView.setPadding(padding, padding, padding, padding);
            NameViewHolder holder = new NameViewHolder(textView);
            textView.setOnClickListener(v -> {
                if (clickListener != null) {
                    clickListener.onNameClick(holder.getAdapterPosition());
                }
            });
            return holder;
        }

        @Override
        public void onBindViewHolder(NameViewHolder holder, int position) {
            holder.textView.setText(names.get(position));
            holder.itemView.setBackgroundColor(position == selectedPosition ? 0xFF00D4FF : 0x00000000);
        }

        @Override
        public int getItemCount() {
            return names.size();
        }
    }

    private void restoreLegacyHierarchyAdapter() {
        if (hierarchyRecyclerView != null && hierarchyAdapter != null) {
            hierarchyRecyclerView.setAdapter(hierarchyAdapter);
            updateHierarchy();
        }
    }

    private void checkForRecovery() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        Project currentProject = ProjectManager.getInstance().getCurrentProject();
        if (currentProject == null) {
            return;
        }
        File recoveryFile = new File(currentProject.getFilesDir(), AUTOSAVE_FILE_NAME);

        if (!recoveryFile.exists()) {
            return;
        }

        checkingRecovery = true;
        new Thread(() -> {
            SceneData data = SceneManager.readScene(new FileHandle(recoveryFile));
            runOnUiThread(() -> {
                checkingRecovery = false;
                if (isFinishing() || isDestroyed()) {
                    return;
                }
                if (data == null) {
                    Toast.makeText(this, R.string.editor_3d_recovered_failed, Toast.LENGTH_LONG).show();
                    return;
                }
                showRecoveryDialog(data);
            });
        }, "editor-recovery-check").start();
    }

    void onSceneReadFailed() {
        if (!isFinishing() && !isDestroyed()) {
            Toast.makeText(this, R.string.editor_3d_cannot_access_files, Toast.LENGTH_LONG).show();
        }
    }

    private boolean checkingRecovery;

    private void showRecoveryDialog(SceneData data) {
        if (recoveryDialog != null && recoveryDialog.isShowing()) {
            return;
        }
        recoveryDialog = new AlertDialog.Builder(this, R.style.Theme_NeoCatroid_Dialog)
                .setTitle(R.string.editor_3d_crash_recovery_title)
                .setMessage(R.string.editor_3d_crash_recovery_msg)
                .setCancelable(false)
                .setPositiveButton(R.string.editor_3d_recover_btn, (dialog, which) -> {
                    if (editorListener == null) {
                        onSceneReadFailed();
                        return;
                    }
                    sceneReadRequest++;
                    editorListener.resetWithScene(data, data.renderSettings);
                    Toast.makeText(this, R.string.editor_3d_recovered_success, Toast.LENGTH_LONG).show();
                })
                .setNegativeButton(R.string.editor_3d_discard_btn, (dialog, which) ->
                        deleteRecoveryFile())
                .show();
    }

    public UndoManager getUndoManager() {
        return undoManager;
    }

    private ThreeDManager threeDManager;

    @Override
    protected void onPause() {
        if (inspectorManager != null) inspectorManager.stopAudioPreview();
        if (!isFinishing()) postSceneSnapshotToDisk(sceneManager);
        if (editorListener != null) {
            editorListener.resetCameraMotion();
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (neo3DEngine != null && !neo3DEngine.isDisposed()) {
            Neo3DFacade.install(neo3DEngine);
        }
    }

    private final android.os.Handler autosaveHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final long AUTOSAVE_DEBOUNCE_MS = 3000L;
    private final android.os.Handler hierarchySearchHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private static final long HIERARCHY_SEARCH_DEBOUNCE_MS = 300L;
    private Runnable hierarchySearchRunnable = () -> {};
    private final Runnable autosaveRunnable = () -> {
        if (!isFinishing() && !isDestroyed()) {
            postSceneSnapshotToDisk(sceneManager);
        }
    };

    public void scheduleSceneAutosave() {
        autosaveHandler.removeCallbacks(autosaveRunnable);
        autosaveHandler.postDelayed(autosaveRunnable, AUTOSAVE_DEBOUNCE_MS);
    }

    private void postSceneSnapshotToDisk(SceneManager manager) {
        if (manager == null || checkingRecovery || (recoveryDialog != null && recoveryDialog.isShowing())) {
            return;
        }
        Gdx.app.postRunnable(() -> {
            if (manager.engine.isDisposed() || isFinishing()) return;
            final String sceneJson;
            try {
                long snapshotStart = System.currentTimeMillis();
                SceneData currentSceneData = manager.getCurrentSceneData();
                Json json = manager.getJson();
                json.setOutputType(JsonWriter.OutputType.json);
                sceneJson = json.toJson(currentSceneData);
                long snapshotMs = System.currentTimeMillis() - snapshotStart;
                if (snapshotMs > 500) {
                    Log.w("EditorActivity", "Scene snapshot took " + snapshotMs + "ms on GL thread");
                }
            } catch (Exception e) {
                Log.e("EditorActivity", "Scene snapshot failed", e);
                return;
            }

            Thread t = new Thread(() -> {
                try {
                    writeStringAtomically(sceneJson);
                    Gdx.app.log("EditorActivity", "Scene autosaved to disk.");
                } catch (Throwable e) {
                    Log.e("EditorActivity", "Scene autosave failed", e);
                }
            }, "editor-autosave");
            t.setDaemon(true);
            t.start();
        });
    }

    @Override
    public void exit() {}

    private void setupCrashHandler() {
        defaultCrashHandler = Thread.getDefaultUncaughtExceptionHandler();

        Thread.UncaughtExceptionHandler wrapper = (thread, exception) -> {
            if (sceneManager != null) {
                try {
                    Log.e("EditorCrash", "FATAL CRASH DETECTED! Attempting emergency save...");

                    SceneData sceneData = sceneManager.getCurrentSceneData();
                    String sceneJson = sceneManager.getJson().toJson(sceneData);

                    writeStringAtomically(sceneJson);
                    Log.e("EditorCrash", "Emergency save SUCCESSFUL");
                } catch (Throwable t) {
                    Log.e("EditorCrash", "Emergency save FAILED!", t);
                }
            }

            if (defaultCrashHandler != null) {
                defaultCrashHandler.uncaughtException(thread, exception);
            }
        };
        installedCrashHandler = wrapper;
        Thread.setDefaultUncaughtExceptionHandler(wrapper);
    }

    private synchronized void writeStringAtomically(String sceneJson) throws Exception {
        File projectDir = ProjectManager.getInstance().getCurrentProject().getFilesDir();
        File recoveryFile = new File(projectDir, AUTOSAVE_FILE_NAME);
        File tmpFile = new File(projectDir, AUTOSAVE_FILE_NAME + ".tmp");

        try (java.io.FileWriter writer = new java.io.FileWriter(tmpFile)) {
            writer.write(sceneJson);
        }
        replaceFileAtomically(tmpFile, recoveryFile);
    }

    private synchronized void deleteRecoveryFile() {
        autosaveHandler.removeCallbacks(autosaveRunnable);
        try {
            File projectDir = ProjectManager.getInstance().getCurrentProject().getFilesDir();
            new File(projectDir, AUTOSAVE_FILE_NAME).delete();
            new File(projectDir, AUTOSAVE_FILE_NAME + ".tmp").delete();
        } catch (Exception e) {
            Log.w("EditorActivity", "Could not delete recovery file", e);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        Choreographer.getInstance().removeFrameCallback(neo3DFrameCallback);
        closeNeo3DMode();
        Neo3DEngine engine = neo3DEngine;
        if (engine != null) {
            try {
                engine.dispose();
            } catch (Throwable t) {
                Log.e("EditorActivity", "Neo3D editor dispose failed", t);
            }
            neo3DEngine = null;
        }
        Neo3DFacade.uninstall(engine);
        autosaveHandler.removeCallbacks(autosaveRunnable);
        hierarchySearchHandler.removeCallbacks(hierarchySearchRunnable);
        if (exitDialog != null && exitDialog.isShowing()) {
            exitDialog.dismiss();
        }
        if (recoveryDialog != null && recoveryDialog.isShowing()) {
            recoveryDialog.dismiss();
        }
        if (inspectorManager != null) {
            inspectorManager.cancelPendingUpdates();
        }
        if (installedCrashHandler != null
                && Thread.getDefaultUncaughtExceptionHandler() == installedCrashHandler) {
            Thread.setDefaultUncaughtExceptionHandler(defaultCrashHandler);
        }
    }
}
