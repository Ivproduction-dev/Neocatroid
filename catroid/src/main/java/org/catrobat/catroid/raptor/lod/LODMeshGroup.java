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
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;

public class LODMeshGroup implements Disposable {

    private static final class Geometry {
        final Mesh original;
        final int offset;
        final int size;
        Mesh simplified;
        int users;

        Geometry(MeshPart part) {
            original = part.mesh;
            offset = part.offset;
            size = part.size;
        }

        void apply(MeshPart part, boolean reduced) {
            if (simplified == null) return;
            part.mesh = reduced ? simplified : original;
            part.offset = reduced ? 0 : offset;
            part.size = reduced ? simplified.getNumIndices() : size;
        }
    }

    public static final class Cache {
        private final Map<Mesh, Map<Long, Geometry>> meshes = new IdentityHashMap<>();
        private final Function<MeshPart, Mesh> simplify;

        public Cache() {
            this(LODMeshGroup::simplify);
        }

        Cache(Function<MeshPart, Mesh> simplify) {
            this.simplify = simplify;
        }

        private static long range(int offset, int size) {
            return ((long) offset << 32) | (size & 0xffffffffL);
        }

        private void acquire(MeshPart part, Map<MeshPart, Geometry> parts) {
            Map<Long, Geometry> ranges = meshes.computeIfAbsent(part.mesh, mesh -> new HashMap<>());
            long key = range(part.offset, part.size);
            Geometry geometry = ranges.get(key);
            if (geometry == null) geometry = new Geometry(part);
            try {
                parts.put(part, geometry);
            } catch (RuntimeException | Error failure) {
                if (ranges.isEmpty()) meshes.remove(part.mesh);
                throw failure;
            }
            if (++geometry.users == 1) {
                ranges.put(key, geometry);
                geometry.simplified = simplify.apply(part);
            }
        }

        private void release(Geometry geometry) {
            if (--geometry.users != 0) return;
            Map<Long, Geometry> ranges = meshes.get(geometry.original);
            ranges.remove(range(geometry.offset, geometry.size));
            if (ranges.isEmpty()) meshes.remove(geometry.original);
            if (geometry.simplified != null) geometry.simplified.dispose();
        }
    }

    private final Cache cache;
    private final Map<MeshPart, Geometry> parts = new IdentityHashMap<>();

    private int currentLod = 0;
    private float lastCoverage = 1.0f;

    private static final float LOD0_LIMIT = 0.05f;
    private static final float LOD1_LIMIT = 0.02f;
    private static final float HYSTERESIS = 0.015f;

    public LODMeshGroup(ModelInstance instance) {
        this(instance, new Cache());
    }

    public LODMeshGroup(ModelInstance instance, Cache cache) {
        this.cache = cache;
        try {
            for (Node node : instance.nodes) {
                processNode(node);
            }
        } catch (RuntimeException | Error ex) {
            dispose();
            throw ex;
        }
    }

    private void processNode(Node node) {
        for (NodePart np : node.parts) {
            MeshPart part = np.meshPart;
            Mesh mesh = part.mesh;
            if (mesh == null || parts.containsKey(part) || part.size < 800 || part.primitiveType != GL20.GL_TRIANGLES
                    || part.size % 3 != 0 || part.offset < 0 || part.size > mesh.getNumIndices() - part.offset
                    || mesh.getVertexAttribute(VertexAttributes.Usage.BoneWeight) != null) {
                continue;
            }
            VertexAttribute position = mesh.getVertexAttribute(VertexAttributes.Usage.Position);
            if (position == null || position.offset != 0 || position.numComponents < 3 || position.type != GL20.GL_FLOAT) continue;

            cache.acquire(part, parts);
        }

        for (Node child : node.getChildren()) {
            processNode(child);
        }
    }

    private static Mesh simplify(MeshPart part) {
        Mesh mesh = part.mesh;
        int count = mesh.getNumVertices();
        int stride = mesh.getVertexSize() / Float.BYTES;
        VertexAttribute normal = mesh.getVertexAttribute(VertexAttributes.Usage.Normal);
        int normalOffset = normal != null ? normal.offset / Float.BYTES : -1;
        float[] vertices = mesh.getVertices(new float[count * stride]);
        short[] original = new short[part.size];
        mesh.getIndices(part.offset, part.size, original, 0);
        short[] indices = NativeLODGenerator.nativeSimplifyMesh(vertices, stride, normalOffset, original, 0.65f);
        if (indices == null) throw new OutOfMemoryError("Native LOD allocation failed");
        if (Arrays.equals(indices, original)) return null;
        Mesh reduced = new Mesh(true, count, indices.length, mesh.getVertexAttributes());
        try {
            reduced.setVertices(vertices);
            reduced.setIndices(indices);
            return reduced;
        } catch (RuntimeException | Error failure) {
            reduced.dispose();
            throw failure;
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
        boolean switchMesh = (currentLod == 0) != (targetLod == 0);
        currentLod = targetLod;
        if (switchMesh) applyLOD();
    }

    private void applyLOD() {
        for (Map.Entry<MeshPart, Geometry> entry : parts.entrySet()) {
            entry.getValue().apply(entry.getKey(), currentLod != 0);
        }
    }

    public void restoreOriginalMeshes(ModelInstance instance) {
        if (currentLod == 0) return;
        currentLod = 0;
        applyLOD();
    }

    @Override
    public void dispose() {
        for (Map.Entry<MeshPart, Geometry> entry : parts.entrySet()) {
            Geometry geometry = entry.getValue();
            geometry.apply(entry.getKey(), false);
            cache.release(geometry);
        }
        parts.clear();
    }
}
