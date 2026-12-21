package org.catrobat.catroid.fast2d;

import com.artemis.ComponentMapper;
import com.artemis.World;
import com.artemis.WorldConfiguration;
import com.artemis.WorldConfigurationBuilder;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.physics.box2d.Body;
import com.badlogic.gdx.physics.box2d.BodyDef;
import com.badlogic.gdx.physics.box2d.CircleShape;
import com.badlogic.gdx.physics.box2d.FixtureDef;
import com.badlogic.gdx.physics.box2d.PolygonShape;
import com.badlogic.gdx.physics.box2d.Shape;
import com.badlogic.gdx.utils.Disposable;

import org.catrobat.catroid.fast2d.components.MovementComponent;
import org.catrobat.catroid.fast2d.components.PhysicsComponent;
import org.catrobat.catroid.fast2d.components.TextureComponent;
import org.catrobat.catroid.fast2d.components.TransformComponent;
import org.catrobat.catroid.fast2d.systems.Fast2DMovementSystem;
import org.catrobat.catroid.fast2d.systems.Fast2DPhysicsSystem;
import org.catrobat.catroid.fast2d.systems.Fast2DRenderSystem;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

public class FastTwoDManager implements Disposable {
    private World world;
    private Fast2DRenderSystem renderSystem;
    private Fast2DMovementSystem movementSystem;

    private ComponentMapper<TransformComponent> mTransform;
    private ComponentMapper<TextureComponent> mTexture;
    private ComponentMapper<MovementComponent> mMovement;

    private com.badlogic.gdx.physics.box2d.World physicsWorld;
    private ComponentMapper<PhysicsComponent> mPhysics;

    private OrthographicCamera camera;
    private final Map<String, Integer> entities = new HashMap<>();
    private final Map<String, Texture> textureCache = new HashMap<>();
    private final Map<Texture, TextureRegion> regionCache = new HashMap<>();
    private int generation;
    private BodyDef reusableBodyDef;
    private FixtureDef reusableFixtureDef;
    private PolygonShape reusablePolygonShape;
    private CircleShape reusableCircleShape;
    private final Vector2 reusableGravity = new Vector2();

    public int getGeneration() {
        return generation;
    }

    public void init(SpriteBatch batch) {
        generation++;
        if (world != null) {
            dispose();
        }
        physicsWorld = new com.badlogic.gdx.physics.box2d.World(new Vector2(0, -9.8f), true);

        renderSystem = new Fast2DRenderSystem(batch);
        movementSystem = new Fast2DMovementSystem();
        Fast2DPhysicsSystem physicsSystem = new Fast2DPhysicsSystem(physicsWorld);

        WorldConfiguration config = new WorldConfigurationBuilder()
                .with(movementSystem, physicsSystem, renderSystem)
                .build();

        world = new World(config);

        mTransform = world.getMapper(TransformComponent.class);
        mTexture = world.getMapper(TextureComponent.class);
        mMovement = world.getMapper(MovementComponent.class);
        mPhysics = world.getMapper(PhysicsComponent.class);

        camera = new OrthographicCamera(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        camera.position.set(0, 0, 0);
        camera.update();
    }

    public void resize(int width, int height) {
        camera.setToOrtho(false, width, height);
        camera.position.set(0, 0, 0);
        camera.update();
    }

    public void updateAndRender(float delta) {
        if (entities.isEmpty()) {
            return;
        }
        renderSystem.setCamera(camera);
        world.setDelta(delta);
        world.process();
    }

    private int getOrCreateEntity(String entityId) {
        Integer entity = entities.get(entityId);
        if (entity == null) {
            int newEntity = world.create();
            mTransform.create(newEntity);
            entities.put(entityId, newEntity);
            return newEntity;
        }
        return entity;
    }

    private Texture getOrLoadTexture(String absolutePath) {
        String cacheKey = isCleanAbsolutePath(absolutePath)
                ? absolutePath : new File(absolutePath).getAbsolutePath();
        Texture cached = textureCache.get(cacheKey);
        if (cached != null) return cached;
        try {
            Texture texture = new Texture(Gdx.files.absolute(cacheKey), false);
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            textureCache.put(cacheKey, texture);
            return texture;
        } catch (Exception e) {
            Gdx.app.error("Fast2D", "Failed to load texture: " + absolutePath, e);
        }
        return null;
    }

    private static boolean isCleanAbsolutePath(String path) {
        return path.startsWith("/") && !path.contains("//")
                && !path.contains("/./") && !path.contains("/../")
                && !path.endsWith("/.") && !path.endsWith("/..") && !path.endsWith("/");
    }

    private TextureRegion getOrCreateRegion(Texture texture) {
        TextureRegion region = regionCache.get(texture);
        if (region == null) {
            region = new TextureRegion(texture);
            regionCache.put(texture, region);
        }
        return region;
    }

    private void rebuildFixture(int e) {
        if (!mPhysics.has(e)) return;
        PhysicsComponent phys = mPhysics.get(e);
        if (phys.body == null) return;

        TransformComponent t = mTransform.get(e);
        TextureComponent tex = mTexture.has(e) ? mTexture.get(e) : null;

        float w = (tex != null && tex.region != null) ? Math.abs(tex.width * t.scaleX) / 2f : 25f;
        float h = (tex != null && tex.region != null) ? Math.abs(tex.height * t.scaleY) / 2f : 25f;

        if (w < 0.1f) w = 0.1f;
        if (h < 0.1f) h = 0.1f;

        if (phys.fixtureValid && phys.fixtureBody == phys.body
                && phys.fixtureHalfWidth == w && phys.fixtureHalfHeight == h
                && java.util.Objects.equals(phys.fixtureShapeType, phys.shapeType)
                && phys.fixtureDensity == phys.density
                && phys.fixtureFriction == phys.friction
                && phys.fixtureBounce == phys.bounce
                && phys.fixtureIsSensor == phys.isSensor
                && phys.fixtureGroupIndex == phys.groupIndex
                && phys.fixtureIsDynamic == phys.isDynamic
                && phys.body.getFixtureList().size == 1) {
            return;
        }

        com.badlogic.gdx.utils.Array<com.badlogic.gdx.physics.box2d.Fixture> fixtures = phys.body.getFixtureList();
        while (fixtures.size > 0) {
            phys.body.destroyFixture(fixtures.first());
        }

        Shape box2dShape;
        if ("CIRCLE".equalsIgnoreCase(phys.shapeType)) {
            if (reusableCircleShape == null) {
                reusableCircleShape = new CircleShape();
            }
            reusableCircleShape.setRadius(Math.max(w, h) / Fast2DPhysicsSystem.PPM);
            box2dShape = reusableCircleShape;
        } else {
            if (reusablePolygonShape == null) {
                reusablePolygonShape = new PolygonShape();
            }
            reusablePolygonShape.setAsBox(w / Fast2DPhysicsSystem.PPM, h / Fast2DPhysicsSystem.PPM);
            box2dShape = reusablePolygonShape;
        }

        if (reusableFixtureDef == null) {
            reusableFixtureDef = new FixtureDef();
        }
        FixtureDef fdef = reusableFixtureDef;
        fdef.shape = box2dShape;
        fdef.density = phys.density;
        fdef.friction = phys.friction;
        fdef.restitution = phys.bounce;
        fdef.isSensor = phys.isSensor;
        fdef.filter.categoryBits = 0x0001;
        fdef.filter.maskBits = -1;
        fdef.filter.groupIndex = phys.groupIndex;

        phys.body.createFixture(fdef);

        phys.fixtureValid = true;
        phys.fixtureBody = phys.body;
        phys.fixtureHalfWidth = w;
        phys.fixtureHalfHeight = h;
        phys.fixtureShapeType = phys.shapeType;
        phys.fixtureDensity = phys.density;
        phys.fixtureFriction = phys.friction;
        phys.fixtureBounce = phys.bounce;
        phys.fixtureIsSensor = phys.isSensor;
        phys.fixtureGroupIndex = phys.groupIndex;
        phys.fixtureIsDynamic = phys.isDynamic;

        if (phys.isDynamic) {
            phys.body.resetMassData();
        }
        phys.body.setAwake(true);
    }

    public void createEntity(final String id) {
        Gdx.app.postRunnable(() -> getOrCreateEntity(id));
    }

    public int obtainEntityImmediate(String id) {
        return getOrCreateEntity(id);
    }

    public void writeTransformImmediate(String id, float x, float y, float rotation, float sx, float sy, float z) {
        int e = getOrCreateEntity(id);
        TransformComponent t = mTransform.get(e);
        boolean zChanged = t.z != z;
        t.x = x;
        t.y = y;
        t.rotation = rotation;
        t.scaleX = sx;
        t.scaleY = sy;
        t.z = z;
        if (zChanged) {
            renderSystem.requestSort();
        }
    }

    public boolean writeTextureImmediate(String id, String absolutePath) {
        int e = getOrCreateEntity(id);
        Texture texture = getOrLoadTexture(absolutePath);
        if (texture == null) return false;
        TextureComponent tex = mTexture.create(e);
        tex.region = getOrCreateRegion(texture);
        int lastSlashIndex = absolutePath.lastIndexOf('/');
        tex.textureName = lastSlashIndex >= 0 ? absolutePath.substring(lastSlashIndex + 1) : absolutePath;
        tex.width = texture.getWidth();
        tex.height = texture.getHeight();
        tex.originX = tex.width / 2f;
        tex.originY = tex.height / 2f;
        return true;
    }

    public void writeColorImmediate(String id, float r, float g, float b, float a) {
        int e = getOrCreateEntity(id);
        TextureComponent tex;
        if (mTexture.has(e)) {
            tex = mTexture.get(e);
        } else {
            tex = mTexture.create(e);
        }
        tex.color.set(r, g, b, a);
    }

    public void writeVisibleImmediate(String id, boolean visible) {
        int e = getOrCreateEntity(id);
        if (mTexture.has(e)) {
            mTexture.get(e).visible = visible;
        }
    }

    public void removeEntityImmediate(String id) {
        Integer e = entities.remove(id);
        if (e != null) world.delete(e);
    }

    public void copyCameraFrom(OrthographicCamera src) {
        if (src == null) return;
        if (camera.position.x == src.position.x && camera.position.y == src.position.y
                && camera.position.z == src.position.z && camera.zoom == src.zoom
                && camera.viewportWidth == src.viewportWidth
                && camera.viewportHeight == src.viewportHeight) {
            return;
        }
        camera.position.set(src.position);
        camera.zoom = src.zoom;
        camera.viewportWidth = src.viewportWidth;
        camera.viewportHeight = src.viewportHeight;
        camera.update();
    }

    public void destroyEntity(final String id) {
        Gdx.app.postRunnable(() -> {
            Integer e = entities.remove(id);
            if (e != null) world.delete(e);
        });
    }

    public void setPosition(final String id, final float x, final float y) {
        Gdx.app.postRunnable(() -> {
            int e = getOrCreateEntity(id);
            TransformComponent t = mTransform.get(e);
            t.x = x;
            t.y = y;

            PhysicsComponent phys = mPhysics.get(e);
            if (phys != null && phys.body != null) {
                phys.body.setTransform(x / Fast2DPhysicsSystem.PPM, y / Fast2DPhysicsSystem.PPM, phys.body.getAngle());
                phys.body.setAwake(true);
            }
        });
    }

    public void setRotation(final String id, final float angle) {
        Gdx.app.postRunnable(() -> {
            int e = getOrCreateEntity(id);
            mTransform.get(e).rotation = angle;
            PhysicsComponent phys = mPhysics.get(e);
            if (phys != null && phys.body != null) {
                Body b = phys.body;
                b.setTransform(b.getPosition(), angle * com.badlogic.gdx.math.MathUtils.degreesToRadians);
                b.setAwake(true);
            }
        });
    }

    public void setScale(final String id, final float sx, final float sy) {
        Gdx.app.postRunnable(() -> {
            int e = getOrCreateEntity(id);
            mTransform.get(e).scaleX = sx;
            mTransform.get(e).scaleY = sy;
            rebuildFixture(e);
        });
    }

    public void setZIndex(final String id, final float z) {
        Gdx.app.postRunnable(() -> {
            TransformComponent t = mTransform.get(getOrCreateEntity(id));
            if (t.z != z) {
                t.z = z;
                renderSystem.requestSort();
            }
        });
    }

    public void setTexture(final String id, final String absolutePath) {
        Gdx.app.postRunnable(() -> {
            int e = getOrCreateEntity(id);
            Texture texture = getOrLoadTexture(absolutePath);
            if (texture == null) return;

            TextureComponent tex = mTexture.create(e);
            tex.region = getOrCreateRegion(texture);

            int lastSlashIndex = absolutePath.lastIndexOf('/');
            tex.textureName = lastSlashIndex >= 0 ? absolutePath.substring(lastSlashIndex + 1) : absolutePath;

            tex.width = texture.getWidth();
            tex.height = texture.getHeight();
            tex.originX = tex.width / 2f;
            tex.originY = tex.height / 2f;

            rebuildFixture(e);
        });
    }

    public void setColor(final String id, final float r, final float g, final float b, final float a) {
        Gdx.app.postRunnable(() -> {
            int e = getOrCreateEntity(id);
            TextureComponent tex;
            if (mTexture.has(e)) {
                tex = mTexture.get(e);
            } else {
                tex = mTexture.create(e);
            }
            tex.color.set(r / 255f, g / 255f, b / 255f, a / 100f);
        });
    }

    public void setVelocity(final String id, final float vx, final float vy) {
        Gdx.app.postRunnable(() -> {
            MovementComponent m = mMovement.create(getOrCreateEntity(id));
            m.velocityX = vx; m.velocityY = vy;
        });
    }

    public void setAngularVelocity(final String id, final float angVel) {
        Gdx.app.postRunnable(() -> {
            mMovement.create(getOrCreateEntity(id)).angularVelocity = angVel;
        });
    }

    public void makePhysicsBody(final String id, final boolean isDynamic, final String shape, final float density, final float friction, final float bounce) {
        Gdx.app.postRunnable(() -> {
            int e = getOrCreateEntity(id);
            TransformComponent t = mTransform.get(e);

            PhysicsComponent oldPhys = mPhysics.get(e);
            if (oldPhys != null && oldPhys.body != null) {
                physicsWorld.destroyBody(oldPhys.body);
            }

            if (reusableBodyDef == null) {
                reusableBodyDef = new BodyDef();
            }
            BodyDef bdef = reusableBodyDef;
            bdef.type = isDynamic ? BodyDef.BodyType.DynamicBody : BodyDef.BodyType.StaticBody;
            bdef.position.set(t.x / Fast2DPhysicsSystem.PPM, t.y / Fast2DPhysicsSystem.PPM);
            bdef.angle = t.rotation * com.badlogic.gdx.math.MathUtils.degreesToRadians;
            bdef.awake = true;
            bdef.allowSleep = true;

            Body body = physicsWorld.createBody(bdef);

            PhysicsComponent phys = mPhysics.create(e);
            phys.body = body;
            phys.fixtureValid = false;
            phys.fixtureBody = null;
            phys.isDynamic = isDynamic;
            phys.shapeType = shape;
            phys.density = density;
            phys.friction = friction;
            phys.bounce = bounce;

            rebuildFixture(e);
        });
    }

    public void applyForce(final String id, final float forceX, final float forceY) {
        Gdx.app.postRunnable(() -> {
            Integer e = entities.get(id);
            PhysicsComponent phys = e != null ? mPhysics.get(e) : null;
            if (phys != null && phys.body != null) {
                phys.body.applyForceToCenter(forceX, forceY, true);
            }
        });
    }

    public void applyImpulse(final String id, final float impX, final float impY) {
        Gdx.app.postRunnable(() -> {
            Integer e = entities.get(id);
            PhysicsComponent phys = e != null ? mPhysics.get(e) : null;
            if (phys != null && phys.body != null) {
                Body b = phys.body;
                Vector2 center = b.getWorldCenter();
                b.applyLinearImpulse(impX, impY, center.x, center.y, true);
            }
        });
    }

    public void setPhysicsVelocity(final String id, final float vx, final float vy) {
        Gdx.app.postRunnable(() -> {
            Integer e = entities.get(id);
            PhysicsComponent phys = e != null ? mPhysics.get(e) : null;
            if (phys != null && phys.body != null) {
                phys.body.setLinearVelocity(vx, vy);
            }
        });
    }

    public void setCamera(final float x, final float y, final float zoom) {
        Gdx.app.postRunnable(() -> {
            camera.position.set(x, y, 0);
            camera.zoom = zoom;
            camera.update();
        });
    }

    public void setCollisionFilter(final String id, final boolean isSensor, final int groupIndex) {
        Gdx.app.postRunnable(() -> {
            try {
                int e = getOrCreateEntity(id);
                if (mPhysics.has(e)) {
                    PhysicsComponent phys = mPhysics.get(e);
                    phys.isSensor = isSensor;
                    phys.groupIndex = (short) groupIndex;
                    phys.fixtureValid = false;
                    if (phys.body == null) return;

                    com.badlogic.gdx.physics.box2d.Body body = phys.body;
                    com.badlogic.gdx.utils.Array<com.badlogic.gdx.physics.box2d.Fixture> fixtures = body.getFixtureList();

                    for (int i = 0; i < fixtures.size; i++) {
                        com.badlogic.gdx.physics.box2d.Fixture f = fixtures.get(i);
                        f.setSensor(isSensor);

                        com.badlogic.gdx.physics.box2d.Filter filter = f.getFilterData();
                        filter.groupIndex = (short) groupIndex;
                        f.setFilterData(filter);
                    }
                    body.setAwake(true);
                }
            } catch (Exception ex) {
                Gdx.app.error("Fast2D_Physics", "Failed to set collision filter for: " + id, ex);
            }
        });
    }

    private final Vector3 tempVec = new Vector3();

    public boolean isEntityTouched(String id, int pointer) {
        Integer e = entities.get(id);
        if (e == null || !Gdx.input.isTouched(pointer)) return false;

        TransformComponent t = mTransform.get(e);
        TextureComponent tex = mTexture.get(e);
        if (t == null || tex == null || tex.region == null) return false;

        tempVec.set(Gdx.input.getX(pointer), Gdx.input.getY(pointer), 0);
        camera.unproject(tempVec);

        float dx = tempVec.x - t.x;
        float dy = tempVec.y - t.y;

        if (t.rotation != 0) {
            float cos = com.badlogic.gdx.math.MathUtils.cosDeg(-t.rotation);
            float sin = com.badlogic.gdx.math.MathUtils.sinDeg(-t.rotation);
            float rx = dx * cos - dy * sin;
            float ry = dx * sin + dy * cos;
            dx = rx;
            dy = ry;
        }

        float halfW = Math.abs(tex.width * t.scaleX) * 0.5f;
        float halfH = Math.abs(tex.height * t.scaleY) * 0.5f;

        return dx >= -halfW && dx <= halfW && dy >= -halfH && dy <= halfH;
    }

    public float getPositionX(String id) { Integer e = entities.get(id); return e != null ? mTransform.get(e).x : 0f; }
    public float getPositionY(String id) { Integer e = entities.get(id); return e != null ? mTransform.get(e).y : 0f; }
    public float getRotation(String id) { Integer e = entities.get(id); return e != null ? mTransform.get(e).rotation : 0f; }
    public float getScaleX(String id) { Integer e = entities.get(id); return e != null ? mTransform.get(e).scaleX : 1f; }
    public float getScaleY(String id) { Integer e = entities.get(id); return e != null ? mTransform.get(e).scaleY : 1f; }
    public String getTextureName(String id) { Integer e = entities.get(id); TextureComponent tex = e != null ? mTexture.get(e) : null; return tex != null ? tex.textureName : ""; }
    public float getColorR(String id) { Integer e = entities.get(id); TextureComponent tex = e != null ? mTexture.get(e) : null; return tex != null ? tex.color.r * 255f : 255f; }
    public float getColorG(String id) { Integer e = entities.get(id); TextureComponent tex = e != null ? mTexture.get(e) : null; return tex != null ? tex.color.g * 255f : 255f; }
    public float getColorB(String id) { Integer e = entities.get(id); TextureComponent tex = e != null ? mTexture.get(e) : null; return tex != null ? tex.color.b * 255f : 255f; }
    public float getAlpha(String id) { Integer e = entities.get(id); TextureComponent tex = e != null ? mTexture.get(e) : null; return tex != null ? tex.color.a * 100f : 100f; }

    public float getCamX() { return camera.position.x; }
    public float getCamY() { return camera.position.y; }
    public float getCamZoom() { return camera.zoom; }

    public boolean isEmpty() {
        return entities.isEmpty();
    }

    public void clearScene() {
        generation++;
        for (int entityId : entities.values()) {
            world.delete(entityId);
        }
        entities.clear();
    }

    public void setGravity(final float gx, final float gy) {
        Gdx.app.postRunnable(() -> {
            physicsWorld.setGravity(reusableGravity.set(gx, gy));
        });
    }

    @Override
    public void dispose() {
        clearScene();
        for (Texture tex : textureCache.values()) tex.dispose();
        textureCache.clear();
        regionCache.clear();
        if (reusablePolygonShape != null) {
            reusablePolygonShape.dispose();
            reusablePolygonShape = null;
        }
        if (reusableCircleShape != null) {
            reusableCircleShape.dispose();
            reusableCircleShape = null;
        }
        world.dispose();
        physicsWorld.dispose();
    }
}
