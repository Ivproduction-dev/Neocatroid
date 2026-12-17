package org.catrobat.catroid.twodlight;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.Body;
import com.badlogic.gdx.physics.box2d.BodyDef;
import com.badlogic.gdx.physics.box2d.Filter;
import com.badlogic.gdx.physics.box2d.Fixture;
import com.badlogic.gdx.physics.box2d.PolygonShape;
import com.badlogic.gdx.physics.box2d.World;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.physics.PhysicsWorld;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ShadowProxyBodies {

    private static final float MIN_HALF_SIZE = 0.5f;

    public interface SpriteInfo {
        Sprite sprite();
        String name();
        float centerX();
        float centerY();
        float halfWidth();
        float halfHeight();
        float angleDegrees();
        boolean isVisible();
        boolean isBackground();
        boolean hasRealBody();
    }

    private static class Proxy {
        Body body;
        float halfWidth;
        float halfHeight;
        float appliedCenterX = Float.NaN;
        float appliedCenterY = Float.NaN;
        float appliedAngleDegrees = Float.NaN;
    }

    private final Map<Sprite, Proxy> proxies = new HashMap<>();
    private final Set<Sprite> seen = new HashSet<>();
    private final List<Sprite> stale = new ArrayList<>();
    private final Vector2 tempTransform = new Vector2();
    private World lastWorld;

    public void sync(World world, List<SpriteInfo> infos) {
        if (world == null) {
            return;
        }
        if (world != lastWorld) {
            proxies.clear();
            lastWorld = world;
        }
        seen.clear();
        float ratio = PhysicsWorld.RATIO;
        for (SpriteInfo info : infos) {
            if (info == null || info.sprite() == null || !info.isVisible()
                    || info.isBackground() || info.hasRealBody()
                    || info.halfWidth() < MIN_HALF_SIZE || info.halfHeight() < MIN_HALF_SIZE) {
                continue;
            }
            Sprite sprite = info.sprite();
            seen.add(sprite);
            float centerX = info.centerX();
            float centerY = info.centerY();
            float halfWidth = info.halfWidth();
            float halfHeight = info.halfHeight();
            float angleDegrees = info.angleDegrees();
            Proxy proxy = proxies.get(sprite);
            if (proxy == null || proxy.body == null) {
                Body body = createProxyBody(world, sprite, centerX, centerY, halfWidth, halfHeight,
                        angleDegrees, ratio);
                if (body == null) {
                    continue;
                }
                proxy = new Proxy();
                proxy.body = body;
                proxy.halfWidth = halfWidth;
                proxy.halfHeight = halfHeight;
                proxy.appliedCenterX = centerX;
                proxy.appliedCenterY = centerY;
                proxy.appliedAngleDegrees = angleDegrees;
                proxies.put(sprite, proxy);
            } else {
                if (Math.abs(proxy.halfWidth - halfWidth) > 1f
                        || Math.abs(proxy.halfHeight - halfHeight) > 1f) {
                    reshapeProxyBody(proxy, halfWidth, halfHeight, ratio);
                    proxy.halfWidth = halfWidth;
                    proxy.halfHeight = halfHeight;
                }
                if (proxy.appliedCenterX != centerX || proxy.appliedCenterY != centerY
                        || proxy.appliedAngleDegrees != angleDegrees) {
                    try {
                        tempTransform.set(centerX / ratio, centerY / ratio);
                        proxy.body.setTransform(tempTransform,
                                (float) Math.toRadians(angleDegrees));
                    } catch (Exception e) {
                        continue;
                    }
                    proxy.appliedCenterX = centerX;
                    proxy.appliedCenterY = centerY;
                    proxy.appliedAngleDegrees = angleDegrees;
                }
            }
        }
        stale.clear();
        for (Map.Entry<Sprite, Proxy> entry : proxies.entrySet()) {
            if (!seen.contains(entry.getKey())) {
                stale.add(entry.getKey());
            }
        }
        for (Sprite sprite : stale) {
            Proxy proxy = proxies.remove(sprite);
            if (proxy != null && proxy.body != null) {
                try {
                    world.destroyBody(proxy.body);
                } catch (Throwable e) {
                    // already gone with an old world, drop the reference
                }
            }
        }
        stale.clear();
        seen.clear();
    }

    public void dropAll() {
        proxies.clear();
        lastWorld = null;
    }

    public void destroyAll() {
        proxies.clear();
        lastWorld = null;
    }

    public int getProxyCount() {
        return proxies.size();
    }

    private Body createProxyBody(World world, Sprite sprite, float centerX, float centerY,
            float halfWidth, float halfHeight, float angleDegrees, float ratio) {
        try {
            BodyDef def = new BodyDef();
            def.type = BodyDef.BodyType.StaticBody;
            def.position.set(centerX / ratio, centerY / ratio);
            def.angle = (float) Math.toRadians(angleDegrees);
            Body body = world.createBody(def);
            attachProxyFixture(body, halfWidth, halfHeight, ratio);
            body.setUserData(sprite);
            return body;
        } catch (Exception e) {
            return null;
        }
    }

    private void reshapeProxyBody(Proxy proxy, float halfWidth, float halfHeight, float ratio) {
        try {
            ArrayList<Fixture> fixtures = new ArrayList<>();
            for (Fixture fixture : proxy.body.getFixtureList()) {
                fixtures.add(fixture);
            }
            for (Fixture fixture : fixtures) {
                proxy.body.destroyFixture(fixture);
            }
            attachProxyFixture(proxy.body, halfWidth, halfHeight, ratio);
        } catch (Exception e) {
            // keep the old shape on failure
        }
    }

    private void attachProxyFixture(Body body, float halfWidth, float halfHeight, float ratio) {
        PolygonShape shape = new PolygonShape();
        try {
            shape.setAsBox(halfWidth / ratio, halfHeight / ratio);
            Fixture fixture = body.createFixture(shape, 0f);
            Filter filter = fixture.getFilterData();
            filter.categoryBits = 0x0002;
            filter.maskBits = 0x0002;
            fixture.setFilterData(filter);
        } finally {
            shape.dispose();
        }
    }
}
