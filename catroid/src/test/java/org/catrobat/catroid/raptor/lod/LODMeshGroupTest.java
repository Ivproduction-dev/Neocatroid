package org.catrobat.catroid.raptor.lod;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.utils.GdxNativesLoader;

import org.junit.BeforeClass;
import org.junit.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class LODMeshGroupTest {
    @BeforeClass
    public static void loadGdx() {
        GdxNativesLoader.load();
    }

    private static ModelInstance instance(Mesh mesh, int offset) {
        ModelInstance model = new ModelInstance(new Model());
        Node node = new Node();
        node.parts.add(new NodePart(new MeshPart("part", mesh, offset, 900, GL20.GL_TRIANGLES), new Material()));
        model.nodes.add(node);
        return model;
    }

    private static MeshPart part(ModelInstance instance) {
        return instance.nodes.first().parts.first().meshPart;
    }

    @Test
    public void failedRegistrationReleasesOnlyItsOwnReferencesAndAllowsRetry() {
        Mesh original = mock(Mesh.class);
        when(original.getNumIndices()).thenReturn(2700);
        when(original.getVertexAttribute(VertexAttributes.Usage.Position)).thenReturn(VertexAttribute.Position());
        Mesh shared = mock(Mesh.class);
        Mesh temporary = mock(Mesh.class);
        Mesh retried = mock(Mesh.class);
        AtomicInteger attempts = new AtomicInteger();
        LODMeshGroup.Cache cache = new LODMeshGroup.Cache(part -> {
            if (part.offset == 0) return shared;
            if (part.offset == 900) return temporary;
            if (attempts.incrementAndGet() == 1) throw new OutOfMemoryError("mesh");
            return retried;
        });
        ModelInstance a = instance(original, 0);
        LODMeshGroup first = new LODMeshGroup(a, cache);
        first.update(a, 0.01f);
        ModelInstance b = instance(original, 0);
        b.nodes.add(instance(original, 900).nodes.first());
        b.nodes.add(instance(original, 1800).nodes.first());
        try {
            new LODMeshGroup(b, cache);
            fail("Expected simulated allocation failure");
        } catch (OutOfMemoryError expected) {
            assertEquals("mesh", expected.getMessage());
        }
        assertSame(shared, part(a).mesh);
        verify(shared, never()).dispose();
        verify(temporary).dispose();
        new LODMeshGroup(instance(original, 1800), cache).dispose();
        verify(retried).dispose();
        first.dispose();
        verify(shared).dispose();
    }

    @Test
    public void instancesSelectDetailIndependentlyAndReleaseOnlyTheLastReference() {
        Mesh original = mock(Mesh.class);
        when(original.getNumIndices()).thenReturn(1800);
        when(original.getVertexAttribute(VertexAttributes.Usage.Position)).thenReturn(VertexAttribute.Position());
        Mesh reduced = mock(Mesh.class);
        when(reduced.getNumIndices()).thenReturn(300);
        AtomicInteger builds = new AtomicInteger();
        LODMeshGroup.Cache cache = new LODMeshGroup.Cache(part -> {
            builds.incrementAndGet();
            return part.offset == 900 ? reduced : null;
        });
        ModelInstance a = instance(original, 900);
        ModelInstance b = instance(original, 900);
        ModelInstance c = instance(original, 0);
        LODMeshGroup first = new LODMeshGroup(a, cache);
        LODMeshGroup second = new LODMeshGroup(b, cache);
        LODMeshGroup otherRange = new LODMeshGroup(c, cache);
        assertEquals(2, builds.get());
        first.update(a, 0.01f);
        assertSame(reduced, part(a).mesh);
        assertEquals(300, part(a).size);
        assertEquals(0, part(a).offset);
        assertSame(original, part(b).mesh);
        otherRange.update(c, 0.01f);
        assertSame(original, part(c).mesh);
        second.update(b, 0.01f);
        first.dispose();
        assertEquals(900, part(a).offset);
        assertEquals(900, part(a).size);
        assertSame(original, part(a).mesh);
        assertSame(reduced, part(b).mesh);
        verify(reduced, never()).dispose();
        second.update(b, 1f);
        assertSame(original, part(b).mesh);
        second.dispose();
        second.dispose();
        otherRange.dispose();
        verify(reduced).dispose();
        verify(original, never()).dispose();
        new LODMeshGroup(instance(original, 900), cache).dispose();
        assertEquals(3, builds.get());
    }
}
