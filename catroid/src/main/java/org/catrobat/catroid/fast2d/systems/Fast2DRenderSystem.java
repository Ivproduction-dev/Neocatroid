package org.catrobat.catroid.fast2d.systems;

import com.artemis.Aspect;
import com.artemis.BaseEntitySystem;
import com.artemis.ComponentMapper;
import com.artemis.EntitySubscription;
import com.artemis.utils.IntBag;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;

import org.catrobat.catroid.fast2d.components.TextureComponent;
import org.catrobat.catroid.fast2d.components.TransformComponent;

public class Fast2DRenderSystem extends BaseEntitySystem {

    protected ComponentMapper<TransformComponent> mTransform;
    protected ComponentMapper<TextureComponent> mTexture;

    private final SpriteBatch batch;
    private OrthographicCamera camera;
    private boolean needSort = false;
    private int[] renderIds = new int[0];
    private int[] sortTemp = new int[0];
    private float camLeft, camRight, camBottom, camTop;
    private float lastColorR, lastColorG, lastColorB, lastColorA;
    private boolean colorSet;

    private float camX, camY, camHalfW, camHalfH;

    public Fast2DRenderSystem(SpriteBatch batch) {
        super(Aspect.all(TransformComponent.class, TextureComponent.class));
        this.batch = batch;
    }

    @Override
    protected void initialize() {
        getSubscription().addSubscriptionListener(new EntitySubscription.SubscriptionListener() {
            @Override
            public void inserted(IntBag entities) { needSort = true; }
            @Override
            public void removed(IntBag entities) { needSort = true; }
        });
    }

    public void setCamera(OrthographicCamera camera) {
        this.camera = camera;
    }

    public void requestSort() {
        needSort = true;
    }

    @Override
    protected void processSystem() {
        IntBag activeEntities = getSubscription().getEntities();
        int size = activeEntities.size();
        if (renderIds.length < size) {
            renderIds = new int[Math.max(size, renderIds.length * 2 + 1)];
        }
        System.arraycopy(activeEntities.getData(), 0, renderIds, 0, size);

        if (needSort && size > 1) {
            if (sortTemp.length < size) {
                sortTemp = new int[Math.max(size, sortTemp.length * 2 + 1)];
            }
            boolean hasNaNZ = false;
            for (int i = 0; i < size; i++) {
                if (Float.isNaN(mTransform.get(renderIds[i]).z)) {
                    hasNaNZ = true;
                    break;
                }
            }
            if (hasNaNZ) {
                insertionSort(renderIds, size);
            } else {
                mergeSort(renderIds, sortTemp, 0, size);
            }
            needSort = false;
        }

        if (camera != null) {
            camX = camera.position.x;
            camY = camera.position.y;
            camHalfW = (camera.viewportWidth * camera.zoom) * 0.5f;
            camHalfH = (camera.viewportHeight * camera.zoom) * 0.5f;
            camLeft = camX - camHalfW;
            camRight = camX + camHalfW;
            camBottom = camY - camHalfH;
            camTop = camY + camHalfH;
            batch.setProjectionMatrix(camera.combined);
        }

        if (size == 0) {
            return;
        }
        colorSet = false;
        batch.begin();
        for (int i = 0; i < size; i++) {
            renderEntity(renderIds[i]);
        }
        batch.end();
    }

    private void renderEntity(int entityId) {
        TextureComponent tex = mTexture.get(entityId);
        if (tex.region == null || !tex.visible) return;

        TransformComponent t = mTransform.get(entityId);

        float halfW = (tex.width * t.scaleX) * 0.5f;
        float halfH = (tex.height * t.scaleY) * 0.5f;

        if (t.x + halfW < camLeft || t.x - halfW > camRight ||
                t.y + halfH < camBottom || t.y - halfH > camTop) {
            return;
        }

        if (!colorSet || tex.color.r != lastColorR || tex.color.g != lastColorG
                || tex.color.b != lastColorB || tex.color.a != lastColorA) {
            batch.setColor(tex.color);
            lastColorR = tex.color.r;
            lastColorG = tex.color.g;
            lastColorB = tex.color.b;
            lastColorA = tex.color.a;
            colorSet = true;
        }
        batch.draw(
                tex.region,
                t.x - tex.originX, t.y - tex.originY,
                tex.originX, tex.originY,
                tex.width, tex.height,
                t.scaleX, t.scaleY,
                t.rotation
        );
    }

    private void insertionSort(int[] arr, int size) {
        for (int i = 1; i < size; i++) {
            int key = arr[i];
            float keyZ = mTransform.get(key).z;
            int j = i - 1;
            while (j >= 0 && mTransform.get(arr[j]).z > keyZ) {
                arr[j + 1] = arr[j];
                j--;
            }
            arr[j + 1] = key;
        }
    }

    private void mergeSort(int[] arr, int[] temp, int from, int to) {
        if (to - from < 2) {
            return;
        }
        int mid = (from + to) >>> 1;
        mergeSort(arr, temp, from, mid);
        mergeSort(arr, temp, mid, to);
        if (mTransform.get(arr[mid - 1]).z <= mTransform.get(arr[mid]).z) {
            return;
        }
        System.arraycopy(arr, from, temp, from, to - from);
        int i = from;
        int j = mid;
        int k = from;
        while (i < mid && j < to) {
            if (mTransform.get(temp[i]).z <= mTransform.get(temp[j]).z) {
                arr[k++] = temp[i++];
            } else {
                arr[k++] = temp[j++];
            }
        }
        while (i < mid) {
            arr[k++] = temp[i++];
        }
        while (j < to) {
            arr[k++] = temp[j++];
        }
    }
}
