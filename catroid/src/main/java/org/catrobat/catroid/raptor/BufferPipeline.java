package org.catrobat.catroid.raptor;

import static com.crashinvaders.vfx.effects.util.MixEffect.Method.MIX;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.utils.Disposable;
import com.crashinvaders.vfx.VfxManager;
import com.crashinvaders.vfx.effects.ChainVfxEffect;
import com.crashinvaders.vfx.effects.ChromaticAberrationEffect;
import com.crashinvaders.vfx.effects.CrtEffect;
import com.crashinvaders.vfx.effects.FilmGrainEffect;
import com.crashinvaders.vfx.effects.FisheyeEffect;
import com.crashinvaders.vfx.effects.FxaaEffect;
import com.crashinvaders.vfx.effects.GaussianBlurEffect;
import com.crashinvaders.vfx.effects.LevelsEffect;
import com.crashinvaders.vfx.effects.MotionBlurEffect;
import com.crashinvaders.vfx.effects.OldTvEffect;
import com.crashinvaders.vfx.effects.RadialBlurEffect;
import com.crashinvaders.vfx.effects.VignettingEffect;
import com.crashinvaders.vfx.effects.WaterDistortionEffect;
import com.crashinvaders.vfx.effects.ZoomEffect;

import net.mgsx.gltf.scene3d.lights.DirectionalShadowLight;
import org.catrobat.catroid.raptor.postprocessing.AutoLensFlareEffect;
import org.catrobat.catroid.raptor.postprocessing.CustomScreenShaderEffect;
import org.catrobat.catroid.raptor.postprocessing.DepthOfFieldEffect;
import org.catrobat.catroid.raptor.postprocessing.ExposureEffect;
import org.catrobat.catroid.raptor.postprocessing.EyeAdaptationManager;
import org.catrobat.catroid.raptor.postprocessing.GodRaysEffect;
import org.catrobat.catroid.raptor.postprocessing.HeightFogEffect;
import org.catrobat.catroid.raptor.postprocessing.LinearizeEffect;
import org.catrobat.catroid.raptor.postprocessing.SsaoEffect;
import org.catrobat.catroid.raptor.postprocessing.SsgiEffect;
import org.catrobat.catroid.raptor.postprocessing.SsrRayTracingEffect;
import org.catrobat.catroid.raptor.postprocessing.TonemappingEffect;
import org.catrobat.catroid.raptor.postprocessing.VolumetricFogEffect;

import java.util.ArrayList;
import java.util.List;

final class BufferPipeline implements Disposable {
    final FrameBuffer depthFbo;
    final FrameBuffer materialFbo;
    final VfxManager vfxManager;
    private final List<ChainVfxEffect> temporary = new ArrayList<>();
    private int version = -1;
    private EyeAdaptationManager eyeAdaptation;
    private PostProcessingData.EyeAdaptation eyeSettings;
    private float bloomSize;
    private float gaussianSize;
    private float blurOpacity;
    PostProcessingData.Upscaler upscaler;
    PostProcessingData.DepthOfField focus;
    float focusDistance;
    boolean needsDepth;
    private ExposureEffect exposureEffect;
    private TonemappingEffect tonemappingEffect;
    private LinearizeEffect linearizeEffect;
    private SsaoEffect ssaoEffect;
    private SsrRayTracingEffect rayTracingEffect;
    private SsgiEffect ssgiEffect;
    private GodRaysEffect godRaysEffect;
    private HeightFogEffect heightFogEffect;
    private VolumetricFogEffect volumetricFogEffect;
    private DepthOfFieldEffect dofEffect;
    private OptimizedBloomEffect bloomEffect;
    private VignettingEffect vignetteEffect;
    private FxaaEffect fxaaEffect;
    private MotionBlurEffect motionBlurEffect;
    private GaussianBlurEffect gaussianBlurEffect;
    private LevelsEffect levelsEffect;

    BufferPipeline(int width, int height) {
        vfxManager = new VfxManager(Pixmap.Format.RGBA8888, width, height);
        FrameBuffer depth = null;
        try {
            depth = new FrameBuffer(Pixmap.Format.RGBA8888, width, height, true);
            depth.getColorBufferTexture().setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
            depthFbo = depth;
            materialFbo = new FrameBuffer(Pixmap.Format.RGBA8888, Math.max(1, width / 2), Math.max(1, height / 2), true);
        } catch (RuntimeException | OutOfMemoryError failure) {
            if (depth != null) depth.dispose();
            vfxManager.dispose();
            throw failure;
        }
    }

    boolean matches(int width, int height) {
        return depthFbo.getWidth() == width && depthFbo.getHeight() == height
                && !vfxManager.isApplyingEffects() && !vfxManager.isCapturing();
    }

    void configure(PostProcessingComponent config, int revision, CustomScreenShaderEffect screenEffect) {
        if (version == revision) return;
        vfxManager.removeAllEffects();
        disposeTemporary();
        upscaler = null;
        eyeSettings = null;
        focus = null;
        needsDepth = usesDepth(config);
        float scale = config.isActive ? Math.max(0.01f, Math.min(1f, config.qualityScale)) : 1f;
        int width = Math.max(1, (int) (depthFbo.getWidth() * scale));
        int height = Math.max(1, (int) (depthFbo.getHeight() * scale));
        if (width != vfxManager.getWidth() || height != vfxManager.getHeight()) vfxManager.resize(width, height);
        if (config.isActive && config.effects != null) configureEffects(config);
        if (screenEffect != null) vfxManager.addEffect(screenEffect);
        version = revision;
    }

    static boolean usesDepth(PostProcessingComponent config) {
        if (!config.isActive) return false;
        return config.hasEffect(PostProcessingData.SSAO.class) || config.hasEffect(PostProcessingData.SSGI.class)
                || config.hasEffect(PostProcessingData.RayTracing.class) || config.hasEffect(PostProcessingData.DepthOfField.class)
                || config.hasEffect(PostProcessingData.HeightFog.class) || config.hasEffect(PostProcessingData.GodRays.class)
                || config.hasEffect(PostProcessingData.VolumetricFog.class);
    }

    private void configureEffects(PostProcessingComponent config) {
        boolean toneMap = config.hasEffect(PostProcessingData.ACES.class) || config.hasEffect(PostProcessingData.EyeAdaptation.class);
        if (toneMap) {
            if (linearizeEffect == null) linearizeEffect = new LinearizeEffect();
            vfxManager.addEffect(linearizeEffect);
        }

        if (config.hasEffect(PostProcessingData.EyeAdaptation.class)) {
            if (exposureEffect == null) exposureEffect = new ExposureEffect();
            if (eyeAdaptation == null) eyeAdaptation = new EyeAdaptationManager();
            vfxManager.addEffect(exposureEffect);
        }

        for (PostProcessingData data : config.effects) {
            if (data == null || !data.isEnabled) continue;
            if (data instanceof PostProcessingData.Upscaler) {
                upscaler = (PostProcessingData.Upscaler) data;
                continue;
            }

            if (data instanceof PostProcessingData.EyeAdaptation) {
                eyeSettings = (PostProcessingData.EyeAdaptation) data;
            } else if (data instanceof PostProcessingData.SSAO) {
                PostProcessingData.SSAO ssaoData = (PostProcessingData.SSAO) data;
                if (ssaoEffect == null) ssaoEffect = new SsaoEffect();
                ssaoEffect.setParams(ssaoData.radius, ssaoData.intensity, ssaoData.bias);
                vfxManager.addEffect(ssaoEffect);
            } else if (data instanceof PostProcessingData.RayTracing) {
                PostProcessingData.RayTracing rt = (PostProcessingData.RayTracing) data;
                if (rayTracingEffect == null) rayTracingEffect = new SsrRayTracingEffect();
                rayTracingEffect.setParams(rt.steps, rt.reflectivity, rt.thickness, rt.maxDistance, rt.stride, rt.edgeFade);
                vfxManager.addEffect(rayTracingEffect);
            } else if (data instanceof PostProcessingData.SSGI) {
                PostProcessingData.SSGI ssgiData = (PostProcessingData.SSGI) data;
                if (ssgiEffect == null) ssgiEffect = new SsgiEffect();
                ssgiEffect.setParams(ssgiData.radius, ssgiData.intensity, ssgiData.bias, ssgiData.ssaoStrength, new Color(ssgiData.baseAlbedoR, ssgiData.baseAlbedoG, ssgiData.baseAlbedoB, 1.0f), ssgiData.flipDepth);
                vfxManager.addEffect(ssgiEffect);
            } else if (data instanceof PostProcessingData.GodRays) {
                PostProcessingData.GodRays grData = (PostProcessingData.GodRays) data;
                if (godRaysEffect == null) godRaysEffect = new GodRaysEffect();
                godRaysEffect.exposure = grData.exposure;
                godRaysEffect.decay = grData.decay;
                godRaysEffect.density = grData.density;
                godRaysEffect.weight = grData.weight;
                vfxManager.addEffect(godRaysEffect);
            } else if (data instanceof PostProcessingData.HeightFog) {
                PostProcessingData.HeightFog fogData = (PostProcessingData.HeightFog) data;
                if (heightFogEffect == null) heightFogEffect = new HeightFogEffect();
                heightFogEffect.fogDensity = fogData.density;
                heightFogEffect.heightFalloff = fogData.falloff;
                heightFogEffect.fogHeight = fogData.height;
                heightFogEffect.fogColor.set(fogData.color);
                vfxManager.addEffect(heightFogEffect);
            } else if (data instanceof PostProcessingData.VolumetricFog) {
                PostProcessingData.VolumetricFog vfData = (PostProcessingData.VolumetricFog) data;
                if (volumetricFogEffect == null) volumetricFogEffect = new VolumetricFogEffect();
                volumetricFogEffect.setParams(vfData.density, vfData.scattering, vfData.steps, vfData.maxDistance);
                vfxManager.addEffect(volumetricFogEffect);
            } else if (data instanceof PostProcessingData.DepthOfField) {
                PostProcessingData.DepthOfField dofData = (PostProcessingData.DepthOfField) data;
                if (dofEffect == null) dofEffect = new DepthOfFieldEffect();
                focus = dofData;
                focusDistance = dofData.focusDistance;
                dofEffect.focusRange = dofData.focusRange;
                dofEffect.blurSize = dofData.blurSize;
                dofEffect.transition = dofData.transition;
                vfxManager.addEffect(dofEffect);
            } else if (data instanceof PostProcessingData.Bloom) {
                PostProcessingData.Bloom b = (PostProcessingData.Bloom) data;
                if (bloomEffect == null || bloomSize != b.size) {
                    if (bloomEffect != null) bloomEffect.dispose();
                    bloomSize = b.size;
                    bloomEffect = new OptimizedBloomEffect(b.size);
                }
                bloomEffect.setBlurPasses(b.blurPasses);
                bloomEffect.setBlurAmount(b.blurAmount);
                bloomEffect.setThreshold(b.threshold);
                bloomEffect.setBloomIntensity(b.intensity);
                vfxManager.addEffect(bloomEffect);
            } else if (data instanceof PostProcessingData.Vignette) {
                PostProcessingData.Vignette v = (PostProcessingData.Vignette) data;
                if (vignetteEffect == null) vignetteEffect = new VignettingEffect(false);
                vignetteEffect.setIntensity(v.intensity);
                vignetteEffect.setSaturation(v.saturation);
                vfxManager.addEffect(vignetteEffect);
            } else if (data instanceof PostProcessingData.Levels) {
                PostProcessingData.Levels l = (PostProcessingData.Levels) data;
                if (levelsEffect == null) levelsEffect = new LevelsEffect();
                levelsEffect.setContrast(l.contrast);
                levelsEffect.setSaturation(l.saturation);
                levelsEffect.setGamma(l.gamma);
                vfxManager.addEffect(levelsEffect);
            } else if (data instanceof PostProcessingData.Grain) {
                PostProcessingData.Grain g = (PostProcessingData.Grain) data;
                FilmGrainEffect effect = new FilmGrainEffect();
                effect.setNoiseAmount(g.amount);
                addTemporary(effect);
            } else if (data instanceof PostProcessingData.Chromatic) {
                PostProcessingData.Chromatic c = (PostProcessingData.Chromatic) data;
                ChromaticAberrationEffect effect = new ChromaticAberrationEffect((int) c.maxDistortion);
                effect.setMaxDistortion(c.strength);
                addTemporary(effect);
            } else if (data instanceof PostProcessingData.RadialBlur) {
                PostProcessingData.RadialBlur r = (PostProcessingData.RadialBlur) data;
                RadialBlurEffect effect = new OptimizedRadialBlurEffect(r.blurPasses, r.size);
                effect.setStrength(r.strength);
                addTemporary(effect);
            } else if (data instanceof PostProcessingData.OldTv) {
                PostProcessingData.OldTv tv = (PostProcessingData.OldTv) data;
                OldTvEffect effect = new OldTvEffect();
                effect.setTime(tv.strength);
                addTemporary(effect);
            } else if (data instanceof PostProcessingData.Gaussian) {
                PostProcessingData.Gaussian g = (PostProcessingData.Gaussian) data;
                if (gaussianBlurEffect == null || gaussianSize != g.size) {
                    if (gaussianBlurEffect != null) gaussianBlurEffect.dispose();
                    gaussianSize = g.size;
                    gaussianBlurEffect = new OptimizedGaussianBlurEffect(g.size);
                }
                gaussianBlurEffect.setPasses(g.passes);
                gaussianBlurEffect.setAmount(g.amount);
                vfxManager.addEffect(gaussianBlurEffect);
            } else if (data instanceof PostProcessingData.Zoom) {
                PostProcessingData.Zoom z = (PostProcessingData.Zoom) data;
                ZoomEffect effect = new ZoomEffect();
                effect.setZoom(z.zoom);
                effect.setOrigin(z.originX, z.originY);
                addTemporary(effect);
            } else if (data instanceof PostProcessingData.Crt) {
                CrtEffect effect = new CrtEffect();
                addTemporary(effect);
            } else if (data instanceof PostProcessingData.Fisheye) {
                FisheyeEffect effect = new FisheyeEffect();
                addTemporary(effect);
            } else if (data instanceof PostProcessingData.Water) {
                PostProcessingData.Water w2 = (PostProcessingData.Water) data;
                WaterDistortionEffect effect = new WaterDistortionEffect(w2.amount, w2.speed);
                addTemporary(effect);
            } else if (data instanceof PostProcessingData.MotionBlur) {
                PostProcessingData.MotionBlur mb = (PostProcessingData.MotionBlur) data;
                if (motionBlurEffect == null || blurOpacity != mb.blurOpacity) {
                    if (motionBlurEffect != null) motionBlurEffect.dispose();
                    blurOpacity = mb.blurOpacity;
                    motionBlurEffect = new MotionBlurEffect(Pixmap.Format.RGBA8888, MIX, mb.blurOpacity);
                }
                vfxManager.addEffect(motionBlurEffect);
            } else if (data instanceof PostProcessingData.LensFlare) {
                PostProcessingData.LensFlare lf = (PostProcessingData.LensFlare) data;
                AutoLensFlareEffect effect = new AutoLensFlareEffect();
                effect.setThreshold(lf.threshold);
                effect.setIntensity(lf.intensity * 2.0f);
                effect.setDispersal(lf.dispersal);
                effect.setSize(lf.size);
                addTemporary(effect);
            } else if (data instanceof PostProcessingData.Fxaa) {
                if (fxaaEffect == null) fxaaEffect = new FxaaEffect();
                vfxManager.addEffect(fxaaEffect);
            }
        }

        if (config.hasEffect(PostProcessingData.ACES.class)) {
            if (tonemappingEffect == null) tonemappingEffect = new TonemappingEffect();
            vfxManager.addEffect(tonemappingEffect);
        }
    }


    void bindCamera(Camera camera, ThreeDManager engine, DirectionalShadowLight shadowLight) {
        Texture depth = depthFbo.getColorBufferTexture();
        if (ssaoEffect != null) {
            ssaoEffect.setCamera(camera);
            ssaoEffect.setDepthTexture(depth);
        }
        if (ssgiEffect != null) {
            ssgiEffect.setCamera(camera);
            ssgiEffect.setDepthTexture(depth);
        }
        if (rayTracingEffect != null) {
            rayTracingEffect.setCamera(camera);
            rayTracingEffect.setDepthTexture(depth);
            rayTracingEffect.setMaterialTexture(materialFbo.getColorBufferTexture());
        }
        if (godRaysEffect != null) {
            godRaysEffect.setCamera(camera);
            godRaysEffect.setDepthTexture(depth);
            godRaysEffect.setSunDirection(engine.getSunLightDirection());
        }
        if (heightFogEffect != null) {
            heightFogEffect.setCamera(camera);
            heightFogEffect.setDepthTexture(depth);
        }
        if (volumetricFogEffect != null) {
            volumetricFogEffect.setCamera(camera);
            volumetricFogEffect.setDepthTexture(depth);
            if (shadowLight != null) {
                volumetricFogEffect.setShadowMap(shadowLight.getFrameBuffer().getColorBufferTexture(), shadowLight.getCamera().combined);
                volumetricFogEffect.setLightParams(shadowLight.direction, shadowLight.color);
            }
        }
        if (focus != null) {
            dofEffect.setCamera(camera);
            dofEffect.setDepthTexture(depth);
            dofEffect.focusDistance = focusDistance;
        }
    }

    Texture apply(Texture color, float delta) {
        if (eyeSettings != null) {
            eyeAdaptation.update(delta, color, eyeSettings);
            exposureEffect.setExposure(eyeAdaptation.getCurrentExposure());
        }
        vfxManager.cleanUpBuffers();
        vfxManager.useAsInput(color);
        vfxManager.update(delta);
        vfxManager.applyEffects();
        return vfxManager.getResultBuffer().getTexture();
    }

    private void addTemporary(ChainVfxEffect effect) {
        temporary.add(effect);
        vfxManager.addEffect(effect);
    }

    private void disposeTemporary() {
        for (ChainVfxEffect effect : temporary) effect.dispose();
        temporary.clear();
    }

    @Override
    public void dispose() {
        vfxManager.removeAllEffects();
        disposeTemporary();
        Disposable[] resources = {exposureEffect, tonemappingEffect, linearizeEffect, ssaoEffect,
                rayTracingEffect, ssgiEffect, godRaysEffect, heightFogEffect, volumetricFogEffect,
                dofEffect, bloomEffect, vignetteEffect, fxaaEffect, motionBlurEffect, gaussianBlurEffect,
                levelsEffect, eyeAdaptation, vfxManager, depthFbo, materialFbo};
        for (Disposable resource : resources) if (resource != null) resource.dispose();
    }
}
