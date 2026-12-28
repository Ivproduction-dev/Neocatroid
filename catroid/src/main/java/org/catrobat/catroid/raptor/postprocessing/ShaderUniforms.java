package org.catrobat.catroid.raptor.postprocessing;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.Vector4;
import com.badlogic.gdx.utils.ObjectIntMap;

import java.util.Map;

public final class ShaderUniforms {
    private final ShaderProgram program;
    private final ObjectIntMap<String> locations = new ObjectIntMap<>();
    private int handle;

    public ShaderUniforms(ShaderProgram program) {
        this.program = program;
        handle = program.getHandle();
    }

    public int location(String name) {
        if (handle != program.getHandle()) {
            handle = program.getHandle();
            locations.clear();
        }
        int location = locations.get(name, -2);
        if (location == -2) {
            location = program.fetchUniformLocation(name, false);
            locations.put(name, location);
        }
        return location;
    }

    public void apply(Map<String, ?> uniforms) {
        for (Map.Entry<String, ?> entry : uniforms.entrySet()) {
            int loc = location(entry.getKey());
            if (loc < 0) continue;
            Object value = entry.getValue();
            if (value instanceof Float) program.setUniformf(loc, (Float) value);
            else if (value instanceof Integer) program.setUniformi(loc, (Integer) value);
            else if (value instanceof Vector2) program.setUniformf(loc, (Vector2) value);
            else if (value instanceof Vector3) program.setUniformf(loc, (Vector3) value);
            else if (value instanceof Vector4) program.setUniformf(loc, (Vector4) value);
            else if (value instanceof Color) program.setUniformf(loc, (Color) value);
            else if (value instanceof Matrix4) program.setUniformMatrix(loc, (Matrix4) value);
        }
    }
}
