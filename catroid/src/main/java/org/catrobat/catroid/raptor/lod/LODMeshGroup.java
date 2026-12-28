package org.catrobat.catroid.raptor.lod;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.utils.Disposable;

import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.Map;

public class LODMeshGroup implements Disposable {

    public static class LODLevel {
        public final short[] indices;
        public Mesh mesh;

        public LODLevel(short[] indices, Mesh mesh) {
            this.indices = indices;
            this.mesh = mesh;
        }
    }

    public static class OriginalPartState {
        public final Mesh mesh;
        public final int offset;
        public final int size;

        public OriginalPartState(MeshPart part) {
            this.mesh = part.mesh;
            this.offset = part.offset;
            this.size = part.size;
        }
    }

    private final Map<MeshPart, LODLevel[]> partLods = new IdentityHashMap<>();
    private final Map<MeshPart, OriginalPartState> originalStates = new IdentityHashMap<>();

    private int currentLod = 0;
    private float lastCoverage = 1.0f;

    private static final float LOD0_LIMIT = 0.05f;
    private static final float LOD1_LIMIT = 0.02f;
    private static final float HYSTERESIS = 0.015f;

    public LODMeshGroup(ModelInstance instance) {
        try {
            for (Node node : instance.nodes) {
                processNode(node);
            }
        } catch (RuntimeException | LinkageError | OutOfMemoryError ex) {
            dispose();
            throw ex;
        }
    }

    private void processNode(Node node) {
        for (NodePart np : node.parts) {
            MeshPart part = np.meshPart;
            Mesh mesh = part.mesh;
            if (mesh == null || part.size < 800 || part.primitiveType != GL20.GL_TRIANGLES
                    || part.size % 3 != 0 || part.offset < 0 || part.size > mesh.getNumIndices() - part.offset
                    || mesh.getVertexAttribute(VertexAttributes.Usage.BoneWeight) != null) {
                continue;
            }
            VertexAttribute position = mesh.getVertexAttribute(VertexAttributes.Usage.Position);
            if (position == null || position.offset != 0 || position.numComponents < 3 || position.type != GL20.GL_FLOAT) continue;

            int numVertices = mesh.getNumVertices();
            int stride = mesh.getVertexSize() / 4;

            VertexAttribute normAttr = mesh.getVertexAttribute(VertexAttributes.Usage.Normal);
            int normalOffset = (normAttr != null) ? normAttr.offset / 4 : -1;

            float[] vertices = new float[numVertices * stride];
            mesh.getVertices(vertices);

            short[] originalIndices = new short[part.size];
            mesh.getIndices(part.offset, part.size, originalIndices, 0);

            short[] lod1 = NativeLODGenerator.nativeSimplifyMesh(vertices, stride, normalOffset, originalIndices, 0.65f);
            short[] lod2 = NativeLODGenerator.nativeSimplifyMesh(vertices, stride, normalOffset, originalIndices, 0.35f);

            if (lod1 == null || lod2 == null || Arrays.equals(lod1, originalIndices) && Arrays.equals(lod2, originalIndices)) continue;
            LODLevel[] levels = new LODLevel[2];
            originalStates.put(part, new OriginalPartState(part));
            partLods.put(part, levels);

            Mesh m1 = new Mesh(true, numVertices, lod1.length, mesh.getVertexAttributes());
            levels[0] = new LODLevel(lod1, m1);
            m1.setVertices(vertices);
            m1.setIndices(lod1);

            if (Arrays.equals(lod1, lod2)) {
                levels[1] = levels[0];
                continue;
            }
            Mesh m2 = new Mesh(true, numVertices, lod2.length, mesh.getVertexAttributes());
            levels[1] = new LODLevel(lod2, m2);
            m2.setVertices(vertices);
            m2.setIndices(lod2);
        }

        for (Node child : node.getChildren()) {
            processNode(child);
        }
    }

    public void update(ModelInstance instance, float coverage) {
        int targetLod = 0;
        float h = (coverage > lastCoverage) ? -HYSTERESIS : HYSTERESIS;

        if (coverage > (LOD0_LIMIT + h)) {
            targetLod = 0;
        } else if (coverage > (LOD1_LIMIT + h)) {
            targetLod = 1;
        } else {
            targetLod = 2;
        }
        lastCoverage = coverage;

        if (targetLod == currentLod) return;
        currentLod = targetLod;

        applyLOD(instance);
    }

    private void applyLOD(ModelInstance instance) {
        for (Node node : instance.nodes) {
            applyNode(node);
        }
    }

    private void applyNode(Node node) {
        for (NodePart np : node.parts) {
            OriginalPartState orig = originalStates.get(np.meshPart);
            LODLevel[] lvls = partLods.get(np.meshPart);

            if (orig == null || lvls == null) continue;

            if (currentLod == 0) {
                np.meshPart.mesh = orig.mesh;
                np.meshPart.offset = orig.offset;
                np.meshPart.size = orig.size;
            } else {
                LODLevel target = lvls[currentLod - 1];
                np.meshPart.mesh = target.mesh;
                np.meshPart.offset = 0;
                np.meshPart.size = target.indices.length;
            }
        }

        for (Node child : node.getChildren()) {
            applyNode(child);
        }
    }

    public void restoreOriginalMeshes(ModelInstance instance) {
        currentLod = 0;
        if (instance != null) applyLOD(instance);
    }

    @Override
    public void dispose() {
        for (Map.Entry<MeshPart, OriginalPartState> entry : originalStates.entrySet()) {
            MeshPart part = entry.getKey();
            OriginalPartState orig = entry.getValue();
            part.mesh = orig.mesh;
            part.offset = orig.offset;
            part.size = orig.size;
        }
        for (LODLevel[] lvls : partLods.values()) {
            for (LODLevel l : lvls) {
                if (l != null && l.mesh != null) {
                    l.mesh.dispose();
                    l.mesh = null;
                }
            }
        }
        partLods.clear();
        originalStates.clear();
    }
}
