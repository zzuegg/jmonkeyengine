/*
 * Copyright (c) 2009-2026 jMonkeyEngine
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are
 * met:
 *
 * * Redistributions of source code must retain the above copyright
 *   notice, this list of conditions and the following disclaimer.
 *
 * * Redistributions in binary form must reproduce the above copyright
 *   notice, this list of conditions and the following disclaimer in the
 *   documentation and/or other materials provided with the distribution.
 *
 * * Neither the name of 'jMonkeyEngine' nor the names of its contributors
 *   may be used to endorse or promote products derived from this software
 *   without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED
 * TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.jme3.effect.gpu;

import com.jme3.asset.AssetManager;
import com.jme3.bounding.BoundingBox;
import com.jme3.bounding.BoundingVolume;
import com.jme3.collision.Collidable;
import com.jme3.collision.CollisionResults;
import com.jme3.effect.ParticleEmitter;
import com.jme3.effect.influencers.DefaultParticleInfluencer;
import com.jme3.effect.influencers.NewtonianParticleInfluencer;
import com.jme3.effect.influencers.ParticleInfluencer;
import com.jme3.effect.shapes.EmitterPointShape;
import com.jme3.effect.shapes.EmitterShape;
import com.jme3.export.InputCapsule;
import com.jme3.export.JmeExporter;
import com.jme3.export.JmeImporter;
import com.jme3.export.OutputCapsule;
import com.jme3.light.Light;
import com.jme3.light.LightList;
import com.jme3.light.LightProbe;
import com.jme3.light.PointLight;
import com.jme3.light.SpotLight;
import com.jme3.light.DirectionalLight;
import com.jme3.material.MatParam;
import com.jme3.material.MatParamTexture;
import com.jme3.material.Material;
import com.jme3.material.RenderState;
import com.jme3.math.ColorRGBA;
import com.jme3.math.FastMath;
import com.jme3.math.Matrix4f;
import com.jme3.math.Transform;
import com.jme3.math.Vector2f;
import com.jme3.math.Vector3f;
import com.jme3.math.Vector4f;
import com.jme3.post.Filter;
import com.jme3.post.FilterPostProcessor;
import com.jme3.post.SceneProcessor;
import com.jme3.renderer.Camera;
import com.jme3.renderer.RenderManager;
import com.jme3.renderer.Renderer;
import com.jme3.renderer.ViewPort;
import com.jme3.renderer.framegraph.FrameGraph;
import com.jme3.renderer.pipeline.RenderPipeline;
import com.jme3.renderer.queue.RenderQueue;
import com.jme3.scene.Geometry;
import com.jme3.scene.Spatial;
import com.jme3.scene.control.AbstractControl;
import com.jme3.texture.Image;
import com.jme3.texture.Texture;
import com.jme3.texture.Texture2D;
import com.jme3.texture.image.ColorSpace;
import com.jme3.util.BufferUtils;
import com.jme3.util.TempVars;
import com.jme3.util.clone.Cloner;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * A particle emitter for very large numbers of particles. The graphics card
 * creates, moves, sorts and draws them, so the time spent on the CPU does not
 * depend on the number of particles. It needs OpenGL 3.3 or OpenGL ES 3.0 with
 * float render targets, see {@link #isSupported(Renderer)}. For everything
 * else there is {@link ParticleEmitter}.
 * <p>
 * Slots for new particles are free again after the longest lifetime, so the
 * maximum number of particles should be at least the emission rate multiplied
 * by the longest lifetime. When no slot is free, fewer particles are emitted.
 * <p>
 * To get soft particles and collisions with the scene, add a
 * TranslucentBucketFilter with soft particles enabled to the
 * {@link FilterPostProcessor} of the viewport, or a {@link GpuParticlesTechnique}
 * to its {@link FrameGraph}. Emitters find them by themselves.
 * <p>
 * Where many faint particles overlap, as in thick smoke, set the frame buffer
 * format of the FilterPostProcessor to RGBA16F. Its default packed format has
 * fewer bits, and rounding every layer shifts the hue towards green.
 */
public class GpuParticleEmitter extends Geometry {

    private static final Logger logger = Logger.getLogger(GpuParticleEmitter.class.getName());

    private static final int MAX_LIGHTS = 8;
    private static final int MAX_FORCES = 8;
    private static final int MAX_TRAIL_SEGMENTS = 64;
    private static final int CURVE_SAMPLES = 128;
    private static final int SHAPE_TABLE_SIZE = 128;
    private static final int TRAIL_BOXES = 8;
    private static final float MAX_TIME_STEP = 1f / 30f;
    private static final int MAX_STEPS = 48;
    private static final int NO_UPDATE = -1;
    /**
     * Without collisions, longer steps are good enough.
     */
    private static final float SKIP_TIME_STEP = 0.1f;
    private static final int MAX_SKIP_STEPS = 1000;
    /**
     * Lifetimes are made up to 1/4096 longer in the shader.
     */
    private static final double LIFE_MARGIN = 1.0 + 1.0 / 2048.0;

    /**
     * When particles are drawn from far to near.
     */
    public enum Sorting {
        /**
         * Sort unless all particles are fully additive, which look the same in
         * any order.
         */
        Auto,
        /**
         * Always sort.
         */
        Always,
        /**
         * Never sort, which is faster.
         */
        Never
    }

    // settings
    private AssetManager assetManager;
    private int maxParticles;
    private boolean enabled = true;
    private boolean worldSpace = true;
    private EmitterShape shape = new EmitterPointShape(new Vector3f());
    private float particlesPerSec = 20f;
    private float lowLife = 3f;
    private float highLife = 7f;
    private Vector3f initialVelocity = new Vector3f();
    private float velocityVariation = 0.2f;
    private float normalVelocity;
    private float inheritedVelocity;
    private Vector3f gravity = new Vector3f(0f, 0.1f, 0f);
    private Vector3f wind = new Vector3f();
    private float drag;
    private float turbulenceStrength;
    private float turbulenceFrequency = 1f;
    private float turbulenceSpeed = 0.2f;
    private ArrayList<ParticleForce> forces = new ArrayList<>();
    private boolean collisionEnabled;
    private float collisionRadius = 0.02f;
    private float bounciness = 0.3f;
    private float friction = 0.2f;
    private float collisionThickness = 0.5f;
    private float collisionLifeLoss;
    private ParticleGradient colorOverLife
            = ParticleGradient.of(new ColorRGBA(0.4f, 0.4f, 0.4f, 0.5f), new ColorRGBA(0.1f, 0.1f, 0.1f, 0f));
    private ParticleCurve sizeOverLife = ParticleCurve.linear(0.2f, 2f);
    private ParticleCurve additiveOverLife = ParticleCurve.constant(1f);
    private float softness = 0.5f;
    private boolean lit;
    private boolean pbrLighting = true;
    private float selfShadow = 1f;
    private Sorting sorting = Sorting.Auto;
    private float ribbonSeconds;
    private int ribbonSegments;
    private int randomSeed = 1;
    private float warmUp;
    private BoundingBox customBound;

    // state
    private GpuParticleSimulation simulation;
    private EmissionRing ring;
    private ParticleShadow shadow;
    private Texture2D curveTexture;
    private Texture2D shapePoints;
    private Texture2D shapeNormals;
    private boolean curvesChanged = true;
    private boolean shapeChanged = true;
    private boolean simulationSettingsChanged = true;
    private Vector3f shapeMin = new Vector3f();
    private Vector3f shapeMax = new Vector3f();
    private double time;
    private double pendingTime;
    private double pendingSkip;
    private boolean warmedUp;
    private float emissionPhase;
    private int pendingBurst;
    private int stepCount;
    private boolean emitterPlaced;
    private Matrix4f emitterFrom = new Matrix4f();
    private Vector3f[] trailMin = new Vector3f[TRAIL_BOXES];
    private Vector3f[] trailMax = new Vector3f[TRAIL_BOXES];
    private int trailIndex;
    private Vector3f boundPosition;
    private double trailTime;
    private boolean deferred;
    private int updateCount;
    private int depthUpdate = NO_UPDATE;
    private boolean unsupportedReported;

    /**
     * Updates an emitter with the scene. For internal use.
     */
    public static class EmitterControl extends AbstractControl {

        /**
         * For serialization only. Do not use.
         */
        protected EmitterControl() {
        }

        @Override
        protected void controlUpdate(float tpf) {
            ((GpuParticleEmitter) spatial).updateEmitter(tpf);
        }

        @Override
        protected void controlRender(RenderManager rm, ViewPort vp) {
            ((GpuParticleEmitter) spatial).queueEmitter(rm, vp);
        }
    }

    /**
     * For serialization only. Do not use.
     */
    protected GpuParticleEmitter() {
        setBatchHint(BatchHint.Never);
    }

    /**
     * Creates an emitter in world space, with a point shape and the same
     * default settings as a {@link ParticleEmitter}.
     *
     * @param name the name of the spatial
     * @param assetManager loads the materials (not null)
     * @param maxParticles the largest number of particles that can live at the
     * same time (more than 0)
     */
    public GpuParticleEmitter(String name, AssetManager assetManager, int maxParticles) {
        super(name);
        if (maxParticles <= 0 || maxParticles > 1 << 22) {
            throw new IllegalArgumentException("The number of particles must be between 1 and 4194304.");
        }
        this.assetManager = assetManager;
        this.maxParticles = maxParticles;
        setBatchHint(BatchHint.Never);
        setIgnoreTransform(true);
        setShadowMode(RenderQueue.ShadowMode.Off);
        setQueueBucket(RenderQueue.Bucket.Transparent);
        setMesh(new GpuParticleMesh());
        getMesh().setBound(new BoundingBox(new Vector3f(), 0f, 0f, 0f));

        Material drawMaterial = new Material(assetManager, "Common/MatDefs/Effect/GpuParticle.j3md");
        drawMaterial.setFloat("MinPixelRadius", 1.5f);
        drawMaterial.setFloat("NearFade", 0.5f);
        drawMaterial.setFloat("Translucency", 0.5f);
        drawMaterial.setVector2("TrailEnd", new Vector2f(0f, 0f));
        setMaterial(drawMaterial);
        addControl(new EmitterControl());
    }

    /**
     * Creates an emitter that looks like an existing one. The original does not
     * change. The settings of {@link DefaultParticleInfluencer} and the normal
     * velocity of {@link NewtonianParticleInfluencer} are used, other
     * influencers cannot be converted.
     *
     * @param assetManager loads the materials (not null)
     * @param original the emitter to convert (not null)
     * @return a new emitter without a parent
     */
    public static GpuParticleEmitter fromParticleEmitter(AssetManager assetManager, ParticleEmitter original) {
        GpuParticleEmitter result = new GpuParticleEmitter(original.getName(), assetManager,
                Math.max(1, original.getMaxNumParticles()));
        result.setLocalTransform(original.getLocalTransform());
        result.setEnabled(original.isEnabled());
        result.setInWorldSpace(original.isInWorldSpace());
        result.setShape(original.getShape().deepClone());
        result.setParticlesPerSec(original.getParticlesPerSec());
        result.setLifetime(original.getLowLife(), original.getHighLife());
        result.setGravity(original.getGravity());
        result.setColorOverLife(ParticleGradient.of(original.getStartColor(), original.getEndColor()));
        result.setSizeOverLife(ParticleCurve.linear(original.getStartSize(), original.getEndSize()));
        result.setRandomAngle(original.isRandomAngle());
        result.setRotateSpeed(original.getRotateSpeed());
        result.setFacingVelocity(original.isFacingVelocity(), 0f);
        result.setFaceNormal(original.getFaceNormal());
        result.setQueueBucket(original.getLocalQueueBucket());

        ParticleInfluencer influencer = original.getParticleInfluencer();
        result.setInitialVelocity(influencer.getInitialVelocity());
        result.setVelocityVariation(influencer.getVelocityVariation());
        if (influencer instanceof NewtonianParticleInfluencer) {
            result.setNormalVelocity(((NewtonianParticleInfluencer) influencer).getNormalVelocity());
        }

        int columns = original.getImagesX();
        int rows = original.getImagesY();
        if (columns * rows > 1) {
            boolean random = original.isSelectRandomImage();
            result.setFlipbook(columns, rows, random ? 0f : 1f, 0f);
            result.setFlipbookRandomStart(random);
            result.setFlipbookBlending(false);
        }
        Material material = original.getMaterial();
        if (material != null) {
            MatParamTexture texture = material.getTextureParam("Texture");
            if (texture != null) {
                result.setTexture(texture.getTextureValue());
            }
            RenderState.BlendMode blend = material.getAdditionalRenderState().getBlendMode();
            result.setAdditive(blend == RenderState.BlendMode.Alpha
                    || blend == RenderState.BlendMode.PremultAlpha ? 0f : 1f);
        }
        return result;
    }

    /**
     * Tests whether the graphics card can run these emitters. Emitters that
     * are not supported draw nothing.
     *
     * @param renderer the renderer (not null)
     * @return true if supported
     */
    public static boolean isSupported(Renderer renderer) {
        return GpuParticleSimulation.isSupported(renderer);
    }

    // ------------------------------------------------------------- emission

    /**
     * Returns the largest number of particles that can live at the same time.
     *
     * @return the number of particles
     */
    public int getMaxNumParticles() {
        return maxParticles;
    }

    /**
     * Returns the number of particles that may be alive. It is an upper limit,
     * because only the graphics card knows when each particle dies.
     *
     * @return the number of particles
     */
    public int getNumParticlesInUse() {
        return ring == null ? 0 : ring.getCount();
    }

    /**
     * Pauses or continues the emission and the movement of the particles.
     *
     * @param enabled false to pause
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * Tests whether the emitter is running.
     *
     * @return false if it is paused
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Changes how many particles are emitted.
     *
     * @param particlesPerSec particles per second, or 0 to only emit with
     * {@link #emitParticles(int)}
     */
    public void setParticlesPerSec(float particlesPerSec) {
        if (!(particlesPerSec >= 0f)) {
            throw new IllegalArgumentException("The emission rate cannot be negative.");
        }
        this.particlesPerSec = particlesPerSec;
    }

    /**
     * Returns how many particles are emitted.
     *
     * @return particles per second
     */
    public float getParticlesPerSec() {
        return particlesPerSec;
    }

    /**
     * Emits particles at once, in addition to the constant emission. They
     * appear in the next frame.
     *
     * @param count the number of particles
     */
    public void emitParticles(int count) {
        pendingBurst = (int) Math.min((long) pendingBurst + Math.max(count, 0), maxParticles);
    }

    /**
     * Lets this emitter start as if it had been running for a while, for
     * example to have smoke in the air when a level starts. This happens the
     * first time that the emitter is drawn while it is enabled, and again after
     * the graphics context was lost. It takes up to 1000 simulation steps in
     * one frame. See {@link #skipTime(float)} for what is left out.
     *
     * @param seconds the time, or 0 to start without particles (default=0)
     */
    public void setWarmUp(float seconds) {
        if (!(seconds >= 0f)) {
            throw new IllegalArgumentException("The time must not be negative: " + seconds);
        }
        warmUp = seconds;
    }

    /**
     * Returns how long this emitter seems to have been running when it starts.
     *
     * @return the time in seconds
     */
    public float getWarmUp() {
        return warmUp;
    }

    /**
     * Moves the particles forward in time at once, for example after the player
     * has slept. Particles are emitted, move and die as usual, with the current
     * settings and as if the emitter had not moved. Only collisions are left
     * out, because the scene is not known at other times. The jump happens the
     * next time that the emitter is drawn while it is enabled.
     *
     * @param seconds the time to skip (not negative)
     */
    public void skipTime(float seconds) {
        if (!(seconds >= 0f)) {
            throw new IllegalArgumentException("The time must not be negative: " + seconds);
        }
        pendingSkip += seconds;
    }

    /**
     * Emits as many particles as possible at once.
     */
    public void emitAllParticles() {
        pendingBurst = maxParticles;
    }

    /**
     * Removes all particles.
     */
    public void killAllParticles() {
        pendingBurst = 0;
        pendingSkip = 0;
        if (ring != null) {
            ring.clear();
            simulation.forgetTrail();
        }
        clearTrail();
    }

    /**
     * Changes where particles are emitted. Large shapes are sampled at 16384
     * random points. Set the shape again after changing it.
     *
     * @param shape the shape, in the coordinates of the emitter (not null,
     * alias created)
     */
    public void setShape(EmitterShape shape) {
        this.shape = shape;
        shapeChanged = true;
    }

    /**
     * Returns where particles are emitted.
     *
     * @return the shape (not null)
     */
    public EmitterShape getShape() {
        return shape;
    }

    /**
     * Chooses whether particles stay behind when the emitter moves. Living
     * particles are removed when this changes.
     *
     * @param worldSpace true to move particles in world space, false to attach
     * them to the emitter
     */
    public void setInWorldSpace(boolean worldSpace) {
        if (this.worldSpace != worldSpace) {
            killAllParticles();
        }
        this.worldSpace = worldSpace;
        setIgnoreTransform(worldSpace);
    }

    /**
     * Tests whether particles stay behind when the emitter moves.
     *
     * @return true if they move in world space
     */
    public boolean isInWorldSpace() {
        return worldSpace;
    }

    /**
     * Changes how long new particles live. Each particle gets a random value
     * between the two.
     *
     * @param shortest the shortest lifetime in seconds
     * @param longest the longest lifetime in seconds
     */
    public void setLifetime(float shortest, float longest) {
        if (!(shortest >= 0f && longest >= shortest && longest > 0f)) {
            throw new IllegalArgumentException("Invalid lifetime.");
        }
        lowLife = shortest;
        highLife = longest;
        simulationSettingsChanged = true;
    }

    /**
     * Returns the shortest lifetime of new particles.
     *
     * @return the time in seconds
     */
    public float getLowLife() {
        return lowLife;
    }

    /**
     * Returns the longest lifetime of new particles.
     *
     * @return the time in seconds
     */
    public float getHighLife() {
        return highLife;
    }

    /**
     * Makes effects repeatable. Emitters with the same seed, settings and
     * frame times have the same particles, apart from the random points of
     * shapes.
     *
     * @param seed any number
     */
    public void setRandomSeed(int seed) {
        randomSeed = seed;
    }

    // ------------------------------------------------------------- movement

    /**
     * Changes the velocity of new particles.
     *
     * @param velocity the velocity, in the coordinates of the emitter (copied)
     */
    public void setInitialVelocity(Vector3f velocity) {
        initialVelocity.set(velocity);
        simulationSettingsChanged = true;
    }

    /**
     * Returns the velocity of new particles.
     *
     * @return the velocity (not null, do not modify)
     */
    public Vector3f getInitialVelocity() {
        return initialVelocity;
    }

    /**
     * Changes how random the velocity of new particles is.
     *
     * @param variation from 0 (all the same) to 1 (any direction)
     */
    public void setVelocityVariation(float variation) {
        velocityVariation = variation;
        simulationSettingsChanged = true;
    }

    /**
     * Returns how random the velocity of new particles is.
     *
     * @return from 0 to 1
     */
    public float getVelocityVariation() {
        return velocityVariation;
    }

    /**
     * Makes particles fly away from the surface of the shape. Works with
     * spheres and mesh shapes, which have normals.
     *
     * @param speed the speed along the normal
     */
    public void setNormalVelocity(float speed) {
        normalVelocity = speed;
        simulationSettingsChanged = true;
    }

    /**
     * Returns the speed away from the surface of the shape.
     *
     * @return the speed along the normal
     */
    public float getNormalVelocity() {
        return normalVelocity;
    }

    /**
     * Gives new particles a part of the velocity of a moving emitter. Only used
     * in world space.
     *
     * @param factor 0 for nothing, 1 for all of it
     */
    public void setInheritedVelocity(float factor) {
        inheritedVelocity = factor;
    }

    /**
     * Changes the gravity. As in {@link ParticleEmitter}, a positive y pulls
     * particles down.
     *
     * @param gravity the acceleration, with the opposite sign (copied)
     */
    public void setGravity(Vector3f gravity) {
        this.gravity.set(gravity);
        simulationSettingsChanged = true;
    }

    /**
     * Returns the gravity.
     *
     * @return the acceleration, with the opposite sign (not null, do not
     * modify)
     */
    public Vector3f getGravity() {
        return gravity;
    }

    /**
     * Slows particles down until they move with the wind.
     *
     * @param drag the part of the speed that is lost per second, for example 1
     * for smoke, or 0 for none
     */
    public void setDrag(float drag) {
        this.drag = Math.max(drag, 0f);
        simulationSettingsChanged = true;
    }

    /**
     * Returns the strength of the drag.
     *
     * @return the part of the speed that is lost per second
     */
    public float getDrag() {
        return drag;
    }

    /**
     * Changes the velocity of the air. It only has an effect on particles with
     * drag.
     *
     * @param wind the velocity (copied)
     */
    public void setWind(Vector3f wind) {
        this.wind.set(wind);
        simulationSettingsChanged = true;
    }

    /**
     * Returns the velocity of the air.
     *
     * @return the velocity (not null, do not modify)
     */
    public Vector3f getWind() {
        return wind;
    }

    /**
     * Adds swirling air. It looks best together with drag.
     *
     * @param strength the typical acceleration, or 0 for none
     * @param frequency the number of swirls per world unit
     * @param speed how fast the swirls move, in swirls per second
     */
    public void setTurbulence(float strength, float frequency, float speed) {
        turbulenceStrength = strength;
        turbulenceFrequency = frequency;
        turbulenceSpeed = speed;
    }

    /**
     * Adds a force around a point. The force may be changed later.
     *
     * @param force the force (not null, alias created)
     */
    public void addForce(ParticleForce force) {
        if (forces.size() == MAX_FORCES) {
            throw new IllegalStateException("An emitter can have " + MAX_FORCES + " forces.");
        }
        forces.add(force);
    }

    /**
     * Removes a force.
     *
     * @param force the force
     * @return true if the emitter had this force
     */
    public boolean removeForce(ParticleForce force) {
        return forces.remove(force);
    }

    /**
     * Makes particles collide with the visible surfaces of the scene. Needs a
     * filter that provides the depth of the scene, see the description of this
     * class. Particles pass through surfaces that the camera cannot see.
     *
     * @param enabled true to collide
     */
    public void setCollisionEnabled(boolean enabled) {
        collisionEnabled = enabled;
    }

    /**
     * Tests whether particles collide with the scene.
     *
     * @return true if they collide
     */
    public boolean isCollisionEnabled() {
        return collisionEnabled;
    }

    /**
     * Changes what happens when particles hit something.
     *
     * @param radius the distance that particles keep from surfaces
     * @param bounciness the part of the speed that is kept towards the surface
     * @param friction the part of the speed that is lost along the surface
     * @param lifeLoss the part of the lifetime that is lost, 1 to die
     */
    public void setCollisionResponse(float radius, float bounciness, float friction, float lifeLoss) {
        this.collisionRadius = radius;
        this.bounciness = bounciness;
        this.friction = friction;
        this.collisionLifeLoss = lifeLoss;
        simulationSettingsChanged = true;
    }

    /**
     * Changes how thick things are, since only their front is known. Particles
     * further behind a surface do not collide with it.
     *
     * @param thickness the thickness in world units
     */
    public void setCollisionThickness(float thickness) {
        collisionThickness = thickness;
        simulationSettingsChanged = true;
    }

    // ----------------------------------------------------------- appearance

    /**
     * Changes the picture on the particles. Without one, they are soft round
     * spots. If the texture has no alpha channel, then its brightness is used
     * as alpha, so that black areas are empty.
     *
     * @param texture the texture, with straight alpha (null for none)
     */
    public void setTexture(Texture texture) {
        if (texture == null) {
            getMaterial().clearParam("Texture");
            setFlag("AlphaFromBrightness", false);
        } else {
            getMaterial().setTexture("Texture", texture);
            setFlag("AlphaFromBrightness", !hasAlpha(texture.getImage().getFormat()));
        }
    }

    private static boolean hasAlpha(Image.Format format) {
        switch (format) {
            case Luminance8:
            case Luminance16F:
            case Luminance32F:
            case RGB8:
            case BGR8:
            case RGB565:
            case RGB16F:
            case RGB32F:
            case RGB111110F:
            case RGB9E5:
            case DXT1:
            case ETC1:
            case ETC2:
            case BC6H_SF16:
            case BC6H_UF16:
                return false;
            default:
                return true;
        }
    }

    /**
     * Changes the color over the life of a particle.
     *
     * @param gradient the colors (not null)
     */
    public void setColorOverLife(ParticleGradient gradient) {
        colorOverLife = gradient;
        curvesChanged = true;
    }

    /**
     * Returns the color over the life of a particle.
     *
     * @return the colors (not null)
     */
    public ParticleGradient getColorOverLife() {
        return colorOverLife;
    }

    /**
     * Changes the size over the life of a particle.
     *
     * @param size the radius in world units (not null)
     */
    public void setSizeOverLife(ParticleCurve size) {
        sizeOverLife = size;
        curvesChanged = true;
    }

    /**
     * Returns the size over the life of a particle.
     *
     * @return the radius in world units (not null)
     */
    public ParticleCurve getSizeOverLife() {
        return sizeOverLife;
    }

    /**
     * Changes how particles mix with what is behind them.
     *
     * @param additive 1 to add light like fire, 0 to cover like smoke, or
     * something between
     */
    public void setAdditive(float additive) {
        setAdditiveOverLife(ParticleCurve.constant(additive));
    }

    /**
     * Changes how particles mix with what is behind them over their life, for
     * example from fire (1) to smoke (0).
     *
     * @param additive 1 to add light, 0 to cover (not null)
     */
    public void setAdditiveOverLife(ParticleCurve additive) {
        additiveOverLife = additive;
        curvesChanged = true;
    }

    /**
     * Returns how particles mix with what is behind them.
     *
     * @return 1 to add light, 0 to cover (not null)
     */
    public ParticleCurve getAdditiveOverLife() {
        return additiveOverLife;
    }

    /**
     * Gives particles different sizes.
     *
     * @param variation 0 for equal sizes, 0.5 for sizes from half to one and a
     * half of the normal size
     */
    public void setSizeVariation(float variation) {
        getMaterial().setFloat("SizeVariation", variation);
    }

    /**
     * Turns each particle by a random angle.
     *
     * @param randomAngle true for random angles
     */
    public void setRandomAngle(boolean randomAngle) {
        getMaterial().setBoolean("RandomAngle", randomAngle);
    }

    /**
     * Makes particles turn.
     *
     * @param speed the largest speed in radians per second
     */
    public void setRotateSpeed(float speed) {
        getMaterial().setFloat("RotateSpeed", speed);
    }

    /**
     * Points the top of the picture in the direction of the movement, for
     * example for sparks and rain.
     *
     * @param facingVelocity true to follow the movement
     * @param stretch how much longer particles get, in seconds of movement
     */
    public void setFacingVelocity(boolean facingVelocity, float stretch) {
        getMaterial().setFloat("Stretch", stretch);
        setFlag("FacingVelocity", facingVelocity);
    }

    /**
     * Draws a ribbon along the path of each particle instead of the particle,
     * for example for tracers, magic or falling embers. A texture runs from the
     * particle on its left side to the end of the trail on its right side.
     * Without a texture, trails are soft and have a round tip.
     * Trails grow after the birth of a particle and shrink before its death.
     * Rotation and stretching have no effect on them.
     * <p>
     * The positions take 16 bytes of video memory for each segment of each
     * particle.
     *
     * @param seconds how far back trails reach, or 0 for no trails
     * @param segments the number of straight parts of a trail, from 2 to 64
     * (ignored if there are no trails)
     */
    public void setTrail(float seconds, int segments) {
        if (seconds > 0f) {
            if (segments < 2 || segments > MAX_TRAIL_SEGMENTS) {
                throw new IllegalArgumentException("The number of segments must be between 2 and "
                        + MAX_TRAIL_SEGMENTS + ".");
            }
            if ((long) maxParticles * segments > 1 << 24) {
                throw new IllegalArgumentException("Too many particles for trails with "
                        + segments + " segments.");
            }
        }
        ribbonSeconds = Math.max(seconds, 0f);
        ribbonSegments = seconds > 0f ? segments : 0;
    }

    /**
     * Returns how far back trails reach.
     *
     * @return the time in seconds, or 0 if there are no trails
     */
    public float getTrailSeconds() {
        return ribbonSeconds;
    }

    /**
     * Returns the number of straight parts of each trail.
     *
     * @return the number, or 0 if there are no trails
     */
    public int getTrailSegments() {
        return ribbonSegments;
    }

    /**
     * Changes how trails end. By default they get thinner and fade out.
     *
     * @param width the width at the end, compared to the size of the particle
     * @param opacity the opacity at the end, compared to that of the particle
     */
    public void setTrailEnd(float width, float opacity) {
        getMaterial().setVector2("TrailEnd", new Vector2f(width, opacity));
    }

    /**
     * Makes all particles face the same way instead of the camera.
     *
     * @param normal the direction to face, or null to face the camera
     */
    public void setFaceNormal(Vector3f normal) {
        if (normal == null) {
            getMaterial().clearParam("FaceNormal");
        } else {
            getMaterial().setVector3("FaceNormal", normal.normalize());
        }
    }

    /**
     * Animates particles with a texture that contains several frames, ordered
     * in rows from the top left.
     *
     * @param columns the number of frames next to each other
     * @param rows the number of rows
     * @param cyclesPerLife how often all frames are played during the life
     * @param framesPerSecond additional frames per second, independent of the
     * lifetime
     */
    public void setFlipbook(int columns, int rows, float cyclesPerLife, float framesPerSecond) {
        if (columns < 1 || rows < 1) {
            throw new IllegalArgumentException("There must be at least one frame.");
        }
        getMaterial().setVector4("Flipbook", new Vector4f(columns, rows, cyclesPerLife, framesPerSecond));
        if (getMaterial().getParam("FlipbookBlend") == null) {
            setFlipbookBlending(true);
        }
    }

    /**
     * Starts the animation of each particle at a random frame. Without
     * movement, each particle keeps one random frame.
     *
     * @param randomStart true for random frames
     */
    public void setFlipbookRandomStart(boolean randomStart) {
        setFlag("FlipbookRandomStart", randomStart);
    }

    /**
     * Chooses whether frames of the animation blend into each other, which is
     * the default.
     *
     * @param blending false to switch between frames
     */
    public void setFlipbookBlending(boolean blending) {
        setFlag("FlipbookBlend", blending);
    }

    private void setFlag(String name, boolean value) {
        getMaterial().setBoolean(name, value);
    }

    /**
     * Changes how soft the intersections of particles and the scene are. Needs
     * a filter that provides the depth of the scene, see the description of
     * this class.
     *
     * @param distance the distance behind the particle where it starts to fade,
     * or 0 for hard edges
     */
    public void setSoftness(float distance) {
        softness = distance;
    }

    /**
     * Returns how soft the intersections of particles and the scene are.
     *
     * @return the distance where particles fade
     */
    public float getSoftness() {
        return softness;
    }

    /**
     * Fades particles that are very close to the camera.
     *
     * @param distance the distance where they start to fade, or 0 for no fading
     */
    public void setNearFade(float distance) {
        getMaterial().setFloat("NearFade", distance);
    }

    /**
     * Lights particles with the lights of the scene: ambient light, light
     * probes, and the strongest directional, point and spot lights. Particles
     * receive the shadows of the sun if a frame graph has both
     * {@link com.jme3.renderer.framegraph.technique.CascadedSunShadows} and
     * {@link GpuParticlesTechnique}, and otherwise none from the scene. See
     * {@link #setSelfShadow(float)} for the shadow of particles on each other.
     *
     * @param lit true to use lights, false for particles that glow
     */
    public void setLit(boolean lit) {
        this.lit = lit;
    }

    /**
     * Tests whether lights shine on the particles.
     *
     * @return true if lit
     */
    public boolean isLit() {
        return lit;
    }

    /**
     * Chooses how bright lights are on lit particles. By default they are as
     * bright as on surfaces with PBRLighting.j3md. Turn this off in scenes with
     * Lighting.j3md, where the same light is brighter by a factor of pi. With
     * PBR lighting, ambient lights are only used if there is no light probe.
     *
     * @param pbrLighting true to match PBRLighting.j3md, false to match
     * Lighting.j3md
     */
    public void setPbrLighting(boolean pbrLighting) {
        this.pbrLighting = pbrLighting;
    }

    /**
     * Tests whether lights are as bright as on surfaces with PBRLighting.j3md.
     *
     * @return true for PBRLighting.j3md, false for Lighting.j3md
     */
    public boolean isPbrLighting() {
        return pbrLighting;
    }

    /**
     * Changes how much lit particles of this emitter hide the brightest light
     * from each other, so that dense smoke is dark on the far side. This draws
     * the particles once more into a small texture.
     *
     * @param strength 0 for none (and no cost), 1 for the opacity that the
     * particles have (default), more for darker smoke
     */
    public void setSelfShadow(float strength) {
        if (strength < 0f) {
            throw new IllegalArgumentException("The strength must not be negative.");
        }
        selfShadow = strength;
    }

    /**
     * Returns how much particles hide the brightest light from each other.
     *
     * @return the strength, 0 for none
     */
    public float getSelfShadow() {
        return selfShadow;
    }

    /**
     * Changes how much light shines through lit particles from behind.
     *
     * @param translucency 0 for none
     */
    public void setTranslucency(float translucency) {
        getMaterial().setFloat("Translucency", translucency);
    }

    /**
     * Chooses when particles are drawn from far to near.
     *
     * @param sorting the choice (not null)
     */
    public void setSorting(Sorting sorting) {
        this.sorting = sorting;
    }

    /**
     * Returns when particles are drawn from far to near.
     *
     * @return the choice (not null)
     */
    public Sorting getSorting() {
        return sorting;
    }

    /**
     * Sets a fixed bounding box. The box that is estimated from the settings is
     * often much too large, for example when particles collide.
     *
     * @param bound a box that contains all particles, in world coordinates, or
     * in the coordinates of the emitter if it is not in world space (null to
     * estimate, copied)
     */
    public void setCustomBound(BoundingBox bound) {
        customBound = bound == null ? null : (BoundingBox) bound.clone();
    }

    // --------------------------------------------------------------- update

    private void updateEmitter(float tpf) {
        updateCount = (updateCount + 1) & Integer.MAX_VALUE;
        if (enabled) {
            pendingTime += tpf;
        }
        updateBound(enabled ? tpf : 0f);
    }

    /**
     * Estimates where particles can be. Nothing is known about the real
     * positions, which stay in video memory.
     */
    private void updateBound(float tpf) {
        if (customBound != null) {
            getMesh().setBound(customBound);
            setBoundRefresh();
            return;
        }
        updateShape();

        // where particles were emitted during the longest lifetime
        TempVars vars = TempVars.get();
        Vector3f min = vars.vect1.set(shapeMin);
        Vector3f max = vars.vect2.set(shapeMax);
        if (worldSpace) {
            transformBox(getWorldTransform(), min, max, vars.vect3, vars.vect4);
        }
        float life = highLife;
        // how far they can move, with the solution of the shader for constant acceleration
        float reach = life;
        float fall = 0.5f * life * life;
        if (drag > 1e-3f) {
            reach = (1f - FastMath.exp(-drag * life)) / drag;
            fall = (life - reach) / drag;
        }
        Vector3f carried = vars.vect3.set(0f, 0f, 0f);
        if (worldSpace) {
            if (inheritedVelocity != 0f && tpf > 0f && boundPosition != null) {
                carried.set(getWorldTranslation()).subtractLocal(boundPosition)
                        .multLocal(inheritedVelocity / tpf);
                extend(min, max, vars.vect4.set(carried).multLocal(reach));
            }
            if (boundPosition == null) {
                boundPosition = new Vector3f();
            }
            boundPosition.set(getWorldTranslation());
        }
        trailTime += tpf;
        if (trailTime > highLife / (TRAIL_BOXES - 1f)) {
            trailTime = 0;
            trailIndex = (trailIndex + 1) % TRAIL_BOXES;
            trailMin[trailIndex] = null;
        }
        float carriedSpeed = carried.length();
        if (trailMin[trailIndex] == null) {
            trailMin[trailIndex] = min.clone();
            trailMax[trailIndex] = max.clone();
        } else {
            trailMin[trailIndex].minLocal(min);
            trailMax[trailIndex].maxLocal(max);
        }
        for (int i = 0; i < TRAIL_BOXES; i++) {
            if (trailMin[i] != null) {
                min.minLocal(trailMin[i]);
                max.maxLocal(trailMax[i]);
            }
        }

        float speed = initialVelocity.length() + Math.abs(normalVelocity);
        float force = Math.abs(turbulenceStrength) * 1.5f;
        for (ParticleForce f : forces) {
            force += Math.abs(f.getStrength());
        }
        float any = speed * velocityVariation * reach
                + Math.abs(normalVelocity) * reach + force * fall
                + sizeOverLife.getMax() * 2.5f;
        MatParam stretch = getMaterial().getParam("Stretch");
        if (stretch != null) {
            float fastest = speed + (gravity.length() + force) * life + wind.length() + carriedSpeed;
            any += Math.abs((Float) stretch.getValue()) * fastest;
        }
        Vector3f velocity = vars.vect3.set(initialVelocity);
        if (worldSpace) {
            getWorldTransform().getRotation().mult(velocity, velocity);
        }
        extend(min, max, velocity.multLocal(reach));
        extend(min, max, vars.vect4.set(gravity).multLocal(-fall));
        if (drag > 0f) {
            extend(min, max, vars.vect5.set(wind).multLocal(life));
        }
        min.subtractLocal(any, any, any);
        max.addLocal(any, any, any);
        BoundingVolume bound = getMesh().getBound();
        if (!(bound instanceof BoundingBox) || bound == customBound) {
            bound = new BoundingBox();
        }
        ((BoundingBox) bound).setMinMax(min, max);
        getMesh().setBound(bound);
        vars.release();
        setBoundRefresh();
    }

    private static void extend(Vector3f min, Vector3f max, Vector3f movement) {
        min.addLocal(Math.min(movement.x, 0f), Math.min(movement.y, 0f), Math.min(movement.z, 0f));
        max.addLocal(Math.max(movement.x, 0f), Math.max(movement.y, 0f), Math.max(movement.z, 0f));
    }

    private static void transformBox(Transform transform, Vector3f min, Vector3f max, Vector3f corner,
            Vector3f moved) {
        float x0 = min.x;
        float y0 = min.y;
        float z0 = min.z;
        float x1 = max.x;
        float y1 = max.y;
        float z1 = max.z;
        min.set(Vector3f.POSITIVE_INFINITY);
        max.set(Vector3f.NEGATIVE_INFINITY);
        for (int i = 0; i < 8; i++) {
            corner.set((i & 1) == 0 ? x0 : x1, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? z0 : z1);
            transform.transformVector(corner, moved);
            min.minLocal(moved);
            max.maxLocal(moved);
        }
    }

    private void clearTrail() {
        for (int i = 0; i < TRAIL_BOXES; i++) {
            trailMin[i] = null;
        }
    }

    // --------------------------------------------------------------- render

    private void queueEmitter(RenderManager renderManager, ViewPort viewPort) {
        deferred = false;
        RenderPipeline<?> pipeline = viewPort.getPipeline();
        if (pipeline == null) {
            pipeline = renderManager.getPipeline();
        }
        if (pipeline instanceof FrameGraph) {
            GpuParticlesTechnique technique
                    = ((FrameGraph) pipeline).getTechnique(GpuParticlesTechnique.class);
            if (technique != null && technique.acceptParticles(this)) {
                deferred = true;
                return;
            }
        }
        for (SceneProcessor processor : viewPort.getProcessors()) {
            if (processor instanceof FilterPostProcessor) {
                Iterator<Filter> filters = ((FilterPostProcessor) processor).getFilterIterator();
                while (filters.hasNext()) {
                    Filter filter = filters.next();
                    if (filter instanceof ParticleDepthProvider && filter.isEnabled()
                            && ((ParticleDepthProvider) filter).acceptParticles(this)) {
                        // simulated and drawn later, when the scene depth is known
                        deferred = true;
                        return;
                    }
                }
            }
        }
        prepare(renderManager, viewPort, null, 1);
    }

    /**
     * Returns the bucket of this emitter. While a {@link ParticleDepthProvider}
     * draws it, that is always the translucent bucket.
     */
    @Override
    public RenderQueue.Bucket getQueueBucket() {
        return deferred ? RenderQueue.Bucket.Translucent : super.getQueueBucket();
    }

    /**
     * Moves the particles to the current time and gets them ready to be drawn.
     * The emitter does this by itself, unless a {@link ParticleDepthProvider}
     * has accepted it. Afterwards, the output frame buffer and the camera of the
     * viewport are set.
     *
     * @param renderManager the render manager (not null)
     * @param viewPort the viewport that is being rendered (not null)
     * @param sceneDepth the depth of the opaque scene, with the size of the
     * render target (null if not available)
     * @param depthSamples the number of samples in the depth texture
     */
    public void prepare(RenderManager renderManager, ViewPort viewPort, Texture sceneDepth, int depthSamples) {
        if (prepare(renderManager, viewPort.getCamera(), sceneDepth, depthSamples, false)) {
            GpuParticleSimulation.restore(renderManager, viewPort);
        }
    }

    /**
     * Moves the particles to the current time and gets them ready to be drawn.
     * Changes the frame buffer and the camera.
     *
     * @param hideBehindScene true to compare with the depth of the scene in the
     * shader, for targets without a depth buffer
     * @return false if nothing can be drawn
     */
    boolean prepare(RenderManager renderManager, Camera camera, Texture sceneDepth, int depthSamples,
            boolean hideBehindScene) {
        Renderer renderer = renderManager.getRenderer();
        if (!isSupported(renderer)) {
            if (!unsupportedReported) {
                unsupportedReported = true;
                logger.log(Level.WARNING, "GPU particles are not supported by the video hardware, "
                        + "\"{0}\" is not drawn.", getName());
            }
            ((GpuParticleMesh) getMesh()).setParticleCount(0);
            getMaterial().setInt("Count", 0);
            return false;
        }
        if (simulation == null) {
            simulation = new GpuParticleSimulation(assetManager, maxParticles);
            ring = new EmissionRing(maxParticles);
            warmedUp = false;
            simulationSettingsChanged = true;
            shapeChanged = true;
        }
        simulation.setTrailPoints(ribbonSegments);

        // Views without depth, for example reflections, are often drawn before
        // the main view. They must not use up the time that has passed, or
        // particles would never collide.
        if (sceneDepth != null) {
            depthUpdate = updateCount;
        }
        boolean waitForDepth = collisionEnabled && sceneDepth == null && depthUpdate != NO_UPDATE
                && updateCount - depthUpdate >= 0 && updateCount - depthUpdate <= 1;
        if (!waitForDepth) {
            simulate(renderManager, camera, sceneDepth, depthSamples);
        } else if (simulation.isLost()) {
            ring.clear();
        }

        int count = ring.getCount();
        boolean sorted = count > 1 && (sorting == Sorting.Always
                || (sorting == Sorting.Auto && additiveOverLife.getMin() < 1f));
        if (sorted) {
            simulation.sort(renderManager, camera, simToWorld(), ring.getFirst(), count);
        }
        updateMaterial(renderManager, camera, sorted,
                hideBehindScene || softness > 0f ? sceneDepth : null, depthSamples);
        return true;
    }

    private Matrix4f simToWorld() {
        return worldSpace ? Matrix4f.IDENTITY : getWorldMatrix();
    }

    private void simulate(RenderManager renderManager, Camera camera, Texture sceneDepth, int depthSamples) {
        if (ring.getCount() > 0 && simulation.isLost()) {
            ring.clear();
            simulation.forgetTrail();
            warmedUp = false;
        }
        Matrix4f emitterTo = worldSpace
                ? getWorldTransform().toTransformMatrix() : new Matrix4f();
        if (enabled) {
            double skipped = pendingSkip + (warmedUp ? 0f : warmUp);
            pendingSkip = 0;
            warmedUp = true;
            if (skipped > 0) {
                skip(renderManager, camera, skipped, emitterTo);
            }
        }
        if (pendingTime <= 0 && pendingBurst == 0) {
            // no trail for movement while no time passes
            emitterFrom.set(emitterTo);
            emitterPlaced = true;
            return;
        }
        // After a long time out of sight, everything that lived before is gone
        pendingTime = dropOldTime(pendingTime);
        int steps = (int) Math.max(1, Math.min(Math.ceil(pendingTime / MAX_TIME_STEP - 1e-3), MAX_STEPS));
        float timeStep = (float) (pendingTime / steps);

        if (!emitterPlaced) {
            emitterPlaced = true;
            emitterFrom.set(emitterTo);
        }
        updateSimulationSettings();
        Material material = simulation.getMaterial();
        simulation.setDepth(renderManager, collisionEnabled ? sceneDepth : null, depthSamples, camera, simToWorld());

        Vector3f carried = new Vector3f();
        if (inheritedVelocity != 0f && pendingTime > 0) {
            emitterTo.toTranslationVector(carried);
            carried.subtractLocal(emitterFrom.toTranslationVector());
            carried.multLocal(inheritedVelocity / (float) pendingTime);
        }
        material.setVector3("InheritedVelocity", carried);

        Matrix4f from = new Matrix4f(emitterFrom);
        Matrix4f to = new Matrix4f();
        for (int i = 0; i < steps; i++) {
            interpolate(emitterFrom, emitterTo, (i + 1f) / steps, to);
            material.setMatrix4("EmitterFrom", from);
            material.setMatrix4("EmitterTo", to);
            step(renderManager, material, timeStep, i == steps - 1);
            from.set(to);
        }
        emitterFrom.set(emitterTo);
        pendingTime = 0;
        pendingBurst = 0;
    }

    /**
     * Jumps over the time that no living particle has seen.
     *
     * @return the rest of the time, which has to be simulated
     */
    private double dropOldTime(double seconds) {
        double longest = highLife * LIFE_MARGIN;
        if (seconds <= longest) {
            return seconds;
        }
        time += seconds - longest;
        ring.expire(time);
        return longest;
    }

    private void skip(RenderManager renderManager, Camera camera, double seconds, Matrix4f emitterTo) {
        seconds = dropOldTime(seconds);
        if (!emitterPlaced) {
            emitterPlaced = true;
            emitterFrom.set(emitterTo);
        }
        updateSimulationSettings();
        Material material = simulation.getMaterial();
        simulation.setDepth(renderManager, null, 1, camera, simToWorld());
        material.setVector3("InheritedVelocity", Vector3f.ZERO);
        material.setMatrix4("EmitterFrom", emitterFrom);
        material.setMatrix4("EmitterTo", emitterFrom);

        // trails need their points as close as usual
        double fine = Math.min(seconds, Math.min(ribbonSeconds, MAX_STEPS * MAX_TIME_STEP));
        skipSteps(renderManager, material, seconds - fine, SKIP_TIME_STEP, MAX_SKIP_STEPS);
        skipSteps(renderManager, material, fine, MAX_TIME_STEP, MAX_STEPS);
    }

    private void skipSteps(RenderManager renderManager, Material material, double seconds, float longestStep,
            int maxSteps) {
        if (seconds <= 0) {
            return;
        }
        int steps = (int) Math.max(1, Math.min(Math.ceil(seconds / longestStep - 1e-3), maxSteps));
        for (int i = 0; i < steps; i++) {
            step(renderManager, material, (float) (seconds / steps), false);
        }
    }

    private void step(RenderManager renderManager, Material material, float timeStep, boolean isLast) {
        time += timeStep;
        ring.expire(time);

        float emitted = emissionPhase + particlesPerSec * timeStep;
        int streamed = (int) emitted;
        float interval = particlesPerSec > 0f ? 1f / particlesPerSec : 0f;
        float firstAge = timeStep - (1f - emissionPhase) * interval;
        emissionPhase = emitted - streamed;

        int start = (ring.getFirst() + ring.getCount()) % ring.getCapacity();
        double longest = highLife * LIFE_MARGIN;
        streamed = ring.emit(streamed, time, longest);
        int burst = isLast ? ring.emit(pendingBurst, time, longest) : 0;
        if (ring.getCount() == 0) {
            return;
        }

        material.setFloat("TimeStep", timeStep);
        material.setInt("Seed", randomSeed * 31 + stepCount++);
        material.setInt("SpawnStart", start);
        material.setInt("SpawnCount", streamed + burst);
        material.setInt("SpawnStream", streamed);
        material.setFloat("SpawnFirstAge", firstAge);
        material.setFloat("SpawnInterval", interval);
        if (turbulenceStrength != 0f) {
            // the noise repeats after a long time instead of losing precision
            material.setVector4("Turbulence", new Vector4f(turbulenceStrength, turbulenceFrequency,
                    turbulenceSpeed, (float) (time % 3600.0)));
        } else if (material.getParam("Turbulence") != null) {
            material.clearParam("Turbulence");
        }
        if (!forces.isEmpty()) {
            Vector4f[] values = new Vector4f[forces.size() * 2];
            for (int i = 0; i < forces.size(); i++) {
                values[i * 2] = new Vector4f();
                values[i * 2 + 1] = new Vector4f();
                forces.get(i).toUniform(values[i * 2], values[i * 2 + 1]);
            }
            material.setParam("Forces", values);
            material.setInt("NumForces", forces.size());
        } else if (material.getParam("NumForces") != null) {
            material.clearParam("NumForces");
            material.clearParam("Forces");
        }
        simulation.step(renderManager, ring.getFirst(), ring.getCount());
        if (ribbonSegments > 0) {
            // the oldest point is always at least as old as the end of the trail
            simulation.recordTrail(renderManager, time, ribbonInterval(), ring.getFirst(), ring.getCount());
        }
    }

    private float ribbonInterval() {
        return ribbonSeconds / (ribbonSegments - 1);
    }

    private static void interpolate(Matrix4f from, Matrix4f to, float amount, Matrix4f store) {
        if (amount >= 1f) {
            store.set(to);
            return;
        }
        for (int row = 0; row < 4; row++) {
            for (int column = 0; column < 4; column++) {
                store.set(row, column,
                        FastMath.interpolateLinear(amount, from.get(row, column), to.get(row, column)));
            }
        }
    }

    private void updateSimulationSettings() {
        updateShape();
        if (!simulationSettingsChanged) {
            return;
        }
        simulationSettingsChanged = false;
        Material material = simulation.getMaterial();
        material.setVector2("Lifetime", new Vector2f(lowLife, highLife));
        material.setVector3("Velocity", initialVelocity);
        material.setFloat("VelocityVariation", velocityVariation);
        material.setFloat("NormalVelocity", normalVelocity);
        material.setVector3("Gravity", gravity);
        material.setVector3("Wind", wind);
        material.setFloat("Drag", drag);
        material.setVector4("Collision",
                new Vector4f(collisionRadius, bounciness, friction, collisionThickness));
        material.setFloat("CollisionLifeLoss", collisionLifeLoss);
        material.setTexture("ShapePoints", shapePoints);
        material.setTexture("ShapeNormals", shapeNormals);
    }

    /**
     * Any shape works, because the shader picks from a table of its points.
     */
    private void updateShape() {
        if (!shapeChanged) {
            return;
        }
        shapeChanged = false;
        simulationSettingsChanged = true;
        int size = shape instanceof EmitterPointShape ? 1 : SHAPE_TABLE_SIZE;
        ByteBuffer points = BufferUtils.createByteBuffer(size * size * 16);
        ByteBuffer normals = BufferUtils.createByteBuffer(size * size * 16);
        Vector3f point = new Vector3f();
        Vector3f normal = new Vector3f();
        shapeMin.set(Vector3f.POSITIVE_INFINITY);
        shapeMax.set(Vector3f.NEGATIVE_INFINITY);
        for (int i = 0; i < size * size; i++) {
            normal.set(0f, 0f, 0f);
            shape.getRandomPointAndNormal(point, normal);
            shapeMin.minLocal(point);
            shapeMax.maxLocal(point);
            points.putFloat(point.x).putFloat(point.y).putFloat(point.z).putFloat(1f);
            normals.putFloat(normal.x).putFloat(normal.y).putFloat(normal.z).putFloat(0f);
        }
        points.flip();
        normals.flip();
        shapePoints = createTable(Image.Format.RGBA32F, size, size, points, false);
        shapeNormals = createTable(Image.Format.RGBA32F, size, size, normals, false);
    }

    private void updateCurves() {
        if (!curvesChanged && curveTexture != null) {
            return;
        }
        curvesChanged = false;
        ByteBuffer data = BufferUtils.createByteBuffer(CURVE_SAMPLES * 2 * 8);
        ColorRGBA color = new ColorRGBA();
        for (int i = 0; i < CURVE_SAMPLES; i++) {
            colorOverLife.sample(i / (CURVE_SAMPLES - 1f), color);
            putHalf(data, color.r, color.g, color.b, color.a);
        }
        for (int i = 0; i < CURVE_SAMPLES; i++) {
            float t = i / (CURVE_SAMPLES - 1f);
            putHalf(data, sizeOverLife.sample(t), additiveOverLife.sample(t), 0f, 0f);
        }
        data.flip();
        curveTexture = createTable(Image.Format.RGBA16F, CURVE_SAMPLES, 2, data, true);
    }

    private static void putHalf(ByteBuffer data, float x, float y, float z, float w) {
        data.putShort(FastMath.convertFloatToHalf(x));
        data.putShort(FastMath.convertFloatToHalf(y));
        data.putShort(FastMath.convertFloatToHalf(z));
        data.putShort(FastMath.convertFloatToHalf(w));
    }

    private static Texture2D createTable(Image.Format format, int width, int height, ByteBuffer data,
            boolean smooth) {
        Texture2D texture = new Texture2D(new Image(format, width, height, data, ColorSpace.Linear));
        texture.setMinFilter(smooth
                ? Texture.MinFilter.BilinearNoMipMaps : Texture.MinFilter.NearestNoMipMaps);
        texture.setMagFilter(smooth ? Texture.MagFilter.Bilinear : Texture.MagFilter.Nearest);
        texture.setWrap(Texture.WrapMode.EdgeClamp);
        return texture;
    }

    private void updateMaterial(RenderManager renderManager, Camera camera, boolean sorted, Texture sceneDepth, int depthSamples) {
        updateCurves();
        Material material = getMaterial();
        int count = ring.getCount();
        material.setTexture("StateA", simulation.getStateA());
        material.setTexture("StateB", simulation.getStateB());
        material.setTexture("Curves", curveTexture);
        material.setInt("Capacity", ring.getCapacity());
        material.setInt("First", ring.getFirst());
        material.setInt("Count", count);
        ((GpuParticleMesh) getMesh()).setParticleCount(count * Math.max(1, ribbonSegments));
        if (ribbonSegments > 0) {
            material.setInt("TrailSegments", ribbonSegments);
            material.setTexture("TrailPoints", simulation.getTrailPoints());
            material.setInt("TrailNewest", simulation.getNewestTrailTile());
            material.setVector2("TrailLength", new Vector2f(ribbonSeconds, ribbonInterval()));
            material.setParam("TrailTimes", simulation.getTrailTimes(time));
        } else {
            clearTrailParams(material);
        }
        if (sorted) {
            material.setTexture("Order", simulation.getOrder());
        } else {
            material.clearParam("Order");
        }
        if (sceneDepth != null) {
            material.setTexture("DepthTexture", sceneDepth);
            material.setFloat("Softness", softness);
            if (depthSamples > 1) {
                material.setInt("NumSamplesDepth", depthSamples);
            } else {
                material.clearParam("NumSamplesDepth");
            }
        } else {
            material.clearParam("DepthTexture");
            material.clearParam("NumSamplesDepth");
        }
        updateLights(renderManager, camera, material);
    }

    private static void clearTrailParams(Material material) {
        for (String name : new String[]{"TrailSegments", "TrailPoints", "TrailNewest", "TrailLength",
            "TrailTimes"}) {
            material.clearParam(name);
        }
    }

    /**
     * Hands the lights to the shader directly. The light modes of techniques
     * would draw the particles once more for each light, which is wrong for
     * particles that cover each other.
     */
    private void updateLights(RenderManager renderManager, Camera camera, Material material) {
        ParticleShadow.clear(material);
        if (!lit) {
            material.clearParam("Ambient");
            material.clearParam("NumLights");
            return;
        }
        Vector4f[] ambient = {new Vector4f(), new Vector4f(), new Vector4f(), new Vector4f()};
        List<Light> strongest = new ArrayList<>();
        LightList lights = getWorldLightList();
        Vector3f center = getWorldBound() == null ? getWorldTranslation() : getWorldBound().getCenter();
        LightProbe probe = null;
        for (int i = 0; i < lights.size(); i++) {
            Light light = lights.get(i);
            if (!light.isEnabled()) {
                continue;
            }
            switch (light.getType()) {
                case Ambient:
                    ColorRGBA color = light.getColor();
                    ambient[0].addLocal(color.r, color.g, color.b, 0f);
                    break;
                case Probe:
                    if (probe == null && ((LightProbe) light).isReady()) {
                        probe = (LightProbe) light;
                    }
                    break;
                case Area:
                    // Not supported
                    break;
                default:
                    strongest.add(light);
            }
        }
        if (probe != null) {
            if (pbrLighting) {
                ambient[0].set(0f, 0f, 0f, 0f);
            }
            addProbe(probe, camera, ambient);
        }
        if (strongest.size() > MAX_LIGHTS) {
            strongest.sort((a, b) -> Float.compare(brightness(b, center), brightness(a, center)));
        }
        material.setParam("Ambient", ambient);

        int count = Math.min(strongest.size(), MAX_LIGHTS);
        if (count == 0) {
            material.clearParam("NumLights");
            return;
        }
        Vector4f[] colors = new Vector4f[count];
        Vector4f[] positions = new Vector4f[count];
        Vector4f[] spots = new Vector4f[count];
        Matrix4f view = camera.getViewMatrix();
        for (int i = 0; i < count; i++) {
            Light light = strongest.get(i);
            ColorRGBA color = light.getColor();
            colors[i] = new Vector4f(color.r, color.g, color.b, light.getType().getId());
            spots[i] = new Vector4f();
            Vector3f position;
            if (light instanceof DirectionalLight) {
                position = view.multNormal(((DirectionalLight) light).getDirection(), null);
                positions[i] = new Vector4f(position.x, position.y, position.z, -1f);
            } else if (light instanceof SpotLight) {
                SpotLight spot = (SpotLight) light;
                position = view.mult(spot.getPosition(), null);
                positions[i] = new Vector4f(position.x, position.y, position.z, spot.getInvSpotRange());
                Vector3f direction = view.multNormal(spot.getDirection(), null);
                spots[i].set(direction.x, direction.y, direction.z, spot.getPackedAngleCos());
            } else {
                PointLight point = (PointLight) light;
                position = view.mult(point.getPosition(), null);
                positions[i] = new Vector4f(position.x, position.y, position.z, point.getInvRadius());
            }
        }
        material.setParam("LightColors", colors);
        material.setParam("LightPositions", positions);
        material.setParam("LightSpots", spots);
        material.setInt("NumLights", count);
        material.setFloat("DirectLight", pbrLighting ? FastMath.INV_PI : 1f);
        if (selfShadow > 0f && ring.getCount() > 1 && getWorldBound() instanceof BoundingBox) {
            int brightest = 0;
            for (int i = 1; i < count; i++) {
                if (brightness(strongest.get(i), center) > brightness(strongest.get(brightest), center)) {
                    brightest = i;
                }
            }
            if (shadow == null) {
                shadow = new ParticleShadow();
            }
            shadow.update(renderManager, camera, this, strongest.get(brightest), brightest, simToWorld(),
                    selfShadow, updateCount);
        }
    }

    private static void addProbe(LightProbe probe, Camera camera, Vector4f[] ambient) {
        // the constant and the three linear terms (y, z, x) of the spherical harmonics
        Vector3f[] sh = probe.getShCoeffs();
        Vector3f[] axes = {camera.getLeft().negate(), camera.getUp(), camera.getDirection().negate()};
        ambient[0].addLocal(sh[0].x, sh[0].y, sh[0].z, 0f);
        for (int i = 0; i < 3; i++) {
            Vector3f axis = axes[i];
            ambient[i + 1].addLocal(
                    sh[1].x * axis.y + sh[2].x * axis.z + sh[3].x * axis.x,
                    sh[1].y * axis.y + sh[2].y * axis.z + sh[3].y * axis.x,
                    sh[1].z * axis.y + sh[2].z * axis.z + sh[3].z * axis.x, 0f);
        }
    }

    private static float brightness(Light light, Vector3f center) {
        ColorRGBA color = light.getColor();
        float brightness = Math.max(color.r, Math.max(color.g, color.b));
        if (light instanceof PointLight) {
            return brightness * falloff(((PointLight) light).getPosition(), center,
                    ((PointLight) light).getInvRadius());
        } else if (light instanceof SpotLight) {
            return brightness * falloff(((SpotLight) light).getPosition(), center,
                    ((SpotLight) light).getInvSpotRange());
        }
        return brightness;
    }

    private static float falloff(Vector3f position, Vector3f center, float inverseRadius) {
        return 1f / (1f + position.distance(center) * Math.max(inverseRadius, 0.01f));
    }

    /**
     * Returns the simulation, for tests.
     */
    GpuParticleSimulation getSimulation() {
        return simulation;
    }

    /**
     * Frees the video memory of the particles. It is allocated again when the
     * emitter is drawn. Emitters that are not used anymore are freed by the
     * garbage collector without calling this.
     */
    public void dispose() {
        if (simulation != null) {
            simulation.dispose();
            simulation = null;
            ring = null;
        }
        if (shadow != null) {
            shadow.dispose();
            shadow = null;
        }
    }

    /**
     * Does nothing: rays do not hit particles.
     */
    @Override
    public int collideWith(Collidable other, CollisionResults results) {
        return 0;
    }

    // ------------------------------------------------------ copy, save, load

    @Override
    public void cloneFields(Cloner cloner, Object original) {
        super.cloneFields(cloner, original);
        if (getMaterial() == ((Geometry) original).getMaterial()) {
            // the material refers to the particles of one emitter, so it cannot be shared
            setMaterial(getMaterial().clone());
        }
        setMesh(new GpuParticleMesh());
        getMesh().setBound(new BoundingBox(new Vector3f(), 0f, 0f, 0f));
        shape = cloner.clone(shape);
        initialVelocity = cloner.clone(initialVelocity);
        gravity = cloner.clone(gravity);
        wind = cloner.clone(wind);
        forces = cloner.clone(forces);
        customBound = customBound == null ? null : (BoundingBox) customBound.clone();
        shapeMin = shapeMin.clone();
        shapeMax = shapeMax.clone();
        emitterFrom = new Matrix4f();
        emitterPlaced = false;
        trailMin = new Vector3f[TRAIL_BOXES];
        trailMax = new Vector3f[TRAIL_BOXES];
        boundPosition = null;
        // the copy starts without particles
        simulation = null;
        ring = null;
        shadow = null;
        simulationSettingsChanged = true;
        pendingTime = 0;
        pendingSkip = 0;
        warmedUp = false;
        deferred = false;
        depthUpdate = NO_UPDATE;
        detachState();
    }

    /**
     * Removes the textures of one simulation from the material.
     */
    private void detachState() {
        Material material = getMaterial();
        if (material != null) {
            for (String name : new String[]{"StateA", "StateB", "Order", "Curves", "DepthTexture",
                "NumSamplesDepth", "Ambient", "NumLights", "LightColors", "LightPositions", "LightSpots"}) {
                material.clearParam(name);
            }
            clearTrailParams(material);
            ParticleShadow.clear(material);
            material.setInt("Count", 0);
        }
    }

    @Override
    public void write(JmeExporter ex) throws IOException {
        // the material must not hold the textures of the simulation
        Material drawMaterial = getMaterial();
        List<MatParam> removed = new ArrayList<>(drawMaterial.getParams());
        detachState();
        try {
            super.write(ex);
        } finally {
            for (MatParam param : removed) {
                drawMaterial.setParam(param.getName(), param.getVarType(), param.getValue());
            }
        }
        OutputCapsule oc = ex.getCapsule(this);
        oc.write(maxParticles, "maxParticles", 0);
        oc.write(enabled, "enabled", true);
        oc.write(worldSpace, "worldSpace", true);
        oc.write(shape, "shape", null);
        oc.write(particlesPerSec, "particlesPerSec", 20f);
        oc.write(lowLife, "lowLife", 3f);
        oc.write(highLife, "highLife", 7f);
        oc.write(initialVelocity, "initialVelocity", null);
        oc.write(velocityVariation, "velocityVariation", 0.2f);
        oc.write(normalVelocity, "normalVelocity", 0f);
        oc.write(inheritedVelocity, "inheritedVelocity", 0f);
        oc.write(gravity, "gravity", null);
        oc.write(wind, "wind", null);
        oc.write(drag, "drag", 0f);
        oc.write(turbulenceStrength, "turbulenceStrength", 0f);
        oc.write(turbulenceFrequency, "turbulenceFrequency", 1f);
        oc.write(turbulenceSpeed, "turbulenceSpeed", 0.2f);
        oc.writeSavableArrayList(forces, "forces", null);
        oc.write(collisionEnabled, "collisionEnabled", false);
        oc.write(collisionRadius, "collisionRadius", 0.02f);
        oc.write(bounciness, "bounciness", 0.3f);
        oc.write(friction, "friction", 0.2f);
        oc.write(collisionThickness, "collisionThickness", 0.5f);
        oc.write(collisionLifeLoss, "collisionLifeLoss", 0f);
        oc.write(colorOverLife, "colorOverLife", null);
        oc.write(sizeOverLife, "sizeOverLife", null);
        oc.write(additiveOverLife, "additiveOverLife", null);
        oc.write(softness, "softness", 0.5f);
        oc.write(lit, "lit", false);
        oc.write(pbrLighting, "pbrLighting", true);
        oc.write(selfShadow, "selfShadow", 1f);
        oc.write(sorting, "sorting", Sorting.Auto);
        oc.write(randomSeed, "randomSeed", 1);
        oc.write(warmUp, "warmUp", 0f);
        oc.write(ribbonSeconds, "trailSeconds", 0f);
        oc.write(ribbonSegments, "trailSegments", 0);
        oc.write(customBound, "customBound", null);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void read(JmeImporter im) throws IOException {
        super.read(im);
        InputCapsule ic = im.getCapsule(this);
        assetManager = im.getAssetManager();
        maxParticles = ic.readInt("maxParticles", 1);
        enabled = ic.readBoolean("enabled", true);
        worldSpace = ic.readBoolean("worldSpace", true);
        shape = (EmitterShape) ic.readSavable("shape", shape);
        particlesPerSec = ic.readFloat("particlesPerSec", 20f);
        lowLife = ic.readFloat("lowLife", 3f);
        highLife = ic.readFloat("highLife", 7f);
        initialVelocity = (Vector3f) ic.readSavable("initialVelocity", initialVelocity);
        velocityVariation = ic.readFloat("velocityVariation", 0.2f);
        normalVelocity = ic.readFloat("normalVelocity", 0f);
        inheritedVelocity = ic.readFloat("inheritedVelocity", 0f);
        gravity = (Vector3f) ic.readSavable("gravity", gravity);
        wind = (Vector3f) ic.readSavable("wind", wind);
        drag = ic.readFloat("drag", 0f);
        turbulenceStrength = ic.readFloat("turbulenceStrength", 0f);
        turbulenceFrequency = ic.readFloat("turbulenceFrequency", 1f);
        turbulenceSpeed = ic.readFloat("turbulenceSpeed", 0.2f);
        ArrayList<ParticleForce> savedForces = ic.readSavableArrayList("forces", null);
        if (savedForces != null) {
            forces = savedForces;
        }
        collisionEnabled = ic.readBoolean("collisionEnabled", false);
        collisionRadius = ic.readFloat("collisionRadius", 0.02f);
        bounciness = ic.readFloat("bounciness", 0.3f);
        friction = ic.readFloat("friction", 0.2f);
        collisionThickness = ic.readFloat("collisionThickness", 0.5f);
        collisionLifeLoss = ic.readFloat("collisionLifeLoss", 0f);
        colorOverLife = (ParticleGradient) ic.readSavable("colorOverLife", colorOverLife);
        sizeOverLife = (ParticleCurve) ic.readSavable("sizeOverLife", sizeOverLife);
        additiveOverLife = (ParticleCurve) ic.readSavable("additiveOverLife", additiveOverLife);
        softness = ic.readFloat("softness", 0.5f);
        lit = ic.readBoolean("lit", false);
        pbrLighting = ic.readBoolean("pbrLighting", true);
        selfShadow = ic.readFloat("selfShadow", 1f);
        sorting = ic.readEnum("sorting", Sorting.class, Sorting.Auto);
        randomSeed = ic.readInt("randomSeed", 1);
        warmUp = ic.readFloat("warmUp", 0f);
        ribbonSeconds = ic.readFloat("trailSeconds", 0f);
        ribbonSegments = ic.readInt("trailSegments", 0);
        customBound = (BoundingBox) ic.readSavable("customBound", null);
        setMesh(new GpuParticleMesh());
        getMesh().setBound(new BoundingBox(new Vector3f(), 0f, 0f, 0f));
    }
}
