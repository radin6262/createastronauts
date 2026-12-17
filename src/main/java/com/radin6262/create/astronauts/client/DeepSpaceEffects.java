package com.radin6262.create.astronauts.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import javax.annotation.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.radin6262.create.astronauts.CreateAstronauts;
import com.radin6262.create.astronauts.rocket.DeepSpace;
import com.radin6262.create.astronauts.rocket.Planet;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * The sky of deep space. It draws the star field, the orbit rings and the Sun
 * and planets of the solar system, so you see them from far away.
 */
public class DeepSpaceEffects extends DimensionSpecialEffects {
    private static final ResourceLocation STARS =
            ResourceLocation.withDefaultNamespace("textures/environment/end_sky.png");
    private static final ResourceLocation SUN_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(CreateAstronauts.MODID, "textures/environment/planet_sun.png");
    private static final ResourceLocation EARTH_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(CreateAstronauts.MODID, "textures/environment/planet_earth.png");

    /** How far the sky is drawn from the camera, in blocks. Same as the sun. */
    private static final float SKY_DISTANCE = 100.0F;

    /** The color of the star field. */
    private static final int STAR_COLOR = 0xFF35354A;

    /** The color of the orbit rings. */
    private static final float ORBIT_RED = 0.55F;
    private static final float ORBIT_GREEN = 0.68F;
    private static final float ORBIT_BLUE = 0.95F;
    private static final float ORBIT_ALPHA = 0.28F;

    /** The outward normal of each cube face. */
    private static final float[][] FACE_NORMALS = {
            { 1.0F, 0.0F, 0.0F }, { -1.0F, 0.0F, 0.0F },
            { 0.0F, 1.0F, 0.0F }, { 0.0F, -1.0F, 0.0F },
            { 0.0F, 0.0F, 1.0F }, { 0.0F, 0.0F, -1.0F }
    };

    /** The brightness of each cube face, so the cube shape is clear. */
    private static final float[] FACE_SHADE = { 0.8F, 0.8F, 1.0F, 0.55F, 0.7F, 0.7F };

    public DeepSpaceEffects() {
        super(Float.NaN, false, SkyType.END, true, false);
    }

    @Override
    public Vec3 getBrightnessDependentFogColor(Vec3 color, float brightness) {
        return color.scale(0.15D);
    }

    @Override
    public boolean isFoggyAt(int x, int y) {
        return false;
    }

    @Nullable
    @Override
    public float[] getSunriseColor(float timeOfDay, float partialTick) {
        return null;
    }

    @Override
    public boolean renderSky(ClientLevel level, int ticks, float partialTick, Matrix4f modelViewMatrix,
            Camera camera, Matrix4f projectionMatrix, boolean isFoggy, Runnable setupFog) {
        if (isFoggy) {
            return false;
        }
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

        drawStars(modelViewMatrix);
        drawOrbits(camera, modelViewMatrix);
        drawPlanets(camera, modelViewMatrix);

        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        return true;
    }

    /** Draws the starry sky, the same way the End does. */
    private static void drawStars(Matrix4f modelViewMatrix) {
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, STARS);
        PoseStack poseStack = new PoseStack();
        poseStack.mulPose(modelViewMatrix);
        Tesselator tesselator = Tesselator.getInstance();
        for (int face = 0; face < 6; face++) {
            poseStack.pushPose();
            if (face == 1) {
                poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
            }
            if (face == 2) {
                poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
            }
            if (face == 3) {
                poseStack.mulPose(Axis.XP.rotationDegrees(180.0F));
            }
            if (face == 4) {
                poseStack.mulPose(Axis.ZP.rotationDegrees(90.0F));
            }
            if (face == 5) {
                poseStack.mulPose(Axis.ZP.rotationDegrees(-90.0F));
            }
            Matrix4f matrix = poseStack.last().pose();
            BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            buffer.addVertex(matrix, -100.0F, -100.0F, -100.0F).setUv(0.0F, 0.0F).setColor(STAR_COLOR);
            buffer.addVertex(matrix, -100.0F, -100.0F, 100.0F).setUv(0.0F, 16.0F).setColor(STAR_COLOR);
            buffer.addVertex(matrix, 100.0F, -100.0F, 100.0F).setUv(16.0F, 16.0F).setColor(STAR_COLOR);
            buffer.addVertex(matrix, 100.0F, -100.0F, -100.0F).setUv(16.0F, 0.0F).setColor(STAR_COLOR);
            BufferUploader.drawWithShader(buffer.buildOrThrow());
            poseStack.popPose();
        }
    }

    /** Draws the orbit rings of the planets around the Sun, and of the Moon around Earth. */
    private static void drawOrbits(Camera camera, Matrix4f modelViewMatrix) {
        Vec3 eye = camera.getPosition();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        drawOrbit(eye, modelViewMatrix, DeepSpace.SUN_CENTER, DeepSpace.EARTH_ORBIT);
        for (Planet planet : Planet.values()) {
            if (planet != Planet.MOON) {
                drawOrbit(eye, modelViewMatrix, DeepSpace.SUN_CENTER, DeepSpace.planetOrbitRadius(planet));
            }
        }
        drawOrbit(eye, modelViewMatrix, DeepSpace.earthCenter(), DeepSpace.MOON_ORBIT);
    }

    /** Draws one orbit ring at the sky distance, as seen from the camera. */
    private static void drawOrbit(Vec3 eye, Matrix4f modelViewMatrix, BlockPos center, double radius) {
        int segments = 180;
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder buffer = tesselator.begin(VertexFormat.Mode.DEBUG_LINES,
                DefaultVertexFormat.POSITION_COLOR);
        double centerX = center.getX() + 0.5D;
        double centerY = center.getY() + 0.5D;
        double centerZ = center.getZ() + 0.5D;
        float lastX = 0.0F;
        float lastY = 0.0F;
        float lastZ = 0.0F;
        boolean hasLast = false;
        for (int i = 0; i <= segments; i++) {
            double angle = Math.PI * 2.0D * i / segments;
            double dx = centerX + Math.cos(angle) * radius - eye.x;
            double dy = centerY - eye.y;
            double dz = centerZ + Math.sin(angle) * radius - eye.z;
            double length = Math.sqrt((dx * dx) + (dy * dy) + (dz * dz));
            if (length < 1.0E-6D) {
                continue;
            }
            float x = (float) (dx / length * SKY_DISTANCE);
            float y = (float) (dy / length * SKY_DISTANCE);
            float z = (float) (dz / length * SKY_DISTANCE);
            if (hasLast) {
                buffer.addVertex(modelViewMatrix, lastX, lastY, lastZ)
                        .setColor(ORBIT_RED, ORBIT_GREEN, ORBIT_BLUE, ORBIT_ALPHA);
                buffer.addVertex(modelViewMatrix, x, y, z)
                        .setColor(ORBIT_RED, ORBIT_GREEN, ORBIT_BLUE, ORBIT_ALPHA);
            }
            lastX = x;
            lastY = y;
            lastZ = z;
            hasLast = true;
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    /** Draws the Sun and each planet as a cube at its true direction and size. */
    private static void drawPlanets(Camera camera, Matrix4f modelViewMatrix) {
        Vec3 eye = camera.getPosition();
        List<SkyBody> bodies = new ArrayList<>();
        bodies.add(new SkyBody(DeepSpace.SUN_CENTER, SUN_TEXTURE, DeepSpace.SUN_RADIUS));
        bodies.add(new SkyBody(DeepSpace.earthCenter(), EARTH_TEXTURE, DeepSpace.EARTH_RADIUS));
        for (Planet planet : Planet.values()) {
            bodies.add(new SkyBody(DeepSpace.planetCenter(planet), textureFor(planet),
                    DeepSpace.planetRadius(planet)));
        }
        bodies.sort(Comparator.comparingDouble((SkyBody body) -> distanceTo(eye, body.center())).reversed());
        for (SkyBody body : bodies) {
            BlockPos center = body.center();
            double dx = center.getX() + 0.5D - eye.x;
            double dy = center.getY() + 0.5D - eye.y;
            double dz = center.getZ() + 0.5D - eye.z;
            double distance = Math.sqrt((dx * dx) + (dy * dy) + (dz * dz));
            if (distance < body.radius()) {
                continue;
            }
            Vector3f direction = new Vector3f((float) (dx / distance), (float) (dy / distance),
                    (float) (dz / distance));
            float half = (float) (SKY_DISTANCE * body.radius() / distance);
            Vector3f middle = new Vector3f(direction).mul(SKY_DISTANCE);
            drawCube(modelViewMatrix, middle, half, direction, body.texture());
        }
    }

    private record SkyBody(BlockPos center, ResourceLocation texture, double radius) {
    }

    /** Draws a cube with the planet texture on each face, far faces first. */
    private static void drawCube(Matrix4f modelViewMatrix, Vector3f center, float half,
            Vector3f direction, ResourceLocation texture) {
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, texture);
        int[] visible = new int[6];
        int count = 0;
        for (int face = 0; face < 6; face++) {
            // Only faces that point toward the camera can be seen.
            if (faceDepth(face, direction) < 0.0F) {
                visible[count++] = face;
            }
        }
        // Sort from the farthest face to the nearest face.
        for (int a = 0; a < count; a++) {
            for (int b = a + 1; b < count; b++) {
                if (faceDepth(visible[a], direction) < faceDepth(visible[b], direction)) {
                    int swap = visible[a];
                    visible[a] = visible[b];
                    visible[b] = swap;
                }
            }
        }
        for (int i = 0; i < count; i++) {
            int face = visible[i];
            float shade = FACE_SHADE[face];
            RenderSystem.setShaderColor(shade, shade, shade, 1.0F);
            drawCubeFace(modelViewMatrix, center, half, face);
        }
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static float faceDepth(int face, Vector3f direction) {
        float[] normal = FACE_NORMALS[face];
        return (normal[0] * direction.x) + (normal[1] * direction.y) + (normal[2] * direction.z);
    }

    /** Draws one face of a cube as a textured square. */
    private static void drawCubeFace(Matrix4f matrix, Vector3f center, float half, int face) {
        float[] normal = FACE_NORMALS[face];
        float cx = center.x + (normal[0] * half);
        float cy = center.y + (normal[1] * half);
        float cz = center.z + (normal[2] * half);
        // Two axes along the face plane.
        float[] axisU;
        float[] axisV;
        if (Math.abs(normal[0]) > 0.5F) {
            axisU = new float[] { 0.0F, 0.0F, 1.0F };
            axisV = new float[] { 0.0F, 1.0F, 0.0F };
        } else if (Math.abs(normal[1]) > 0.5F) {
            axisU = new float[] { 1.0F, 0.0F, 0.0F };
            axisV = new float[] { 0.0F, 0.0F, 1.0F };
        } else {
            axisU = new float[] { 1.0F, 0.0F, 0.0F };
            axisV = new float[] { 0.0F, 1.0F, 0.0F };
        }
        float[] xs = new float[4];
        float[] ys = new float[4];
        float[] zs = new float[4];
        float[] us = { 0.0F, 1.0F, 1.0F, 0.0F };
        float[] vs = { 1.0F, 1.0F, 0.0F, 0.0F };
        float[] sideU = { -1.0F, 1.0F, 1.0F, -1.0F };
        float[] sideV = { -1.0F, -1.0F, 1.0F, 1.0F };
        for (int i = 0; i < 4; i++) {
            float u = sideU[i] * half;
            float v = sideV[i] * half;
            xs[i] = cx + (axisU[0] * u) + (axisV[0] * v);
            ys[i] = cy + (axisU[1] * u) + (axisV[1] * v);
            zs[i] = cz + (axisU[2] * u) + (axisV[2] * v);
        }
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_TEX);
        for (int i = 0; i < 4; i++) {
            buffer.addVertex(matrix, xs[i], ys[i], zs[i]).setUv(us[i], vs[i]);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
    }

    private static double distanceTo(Vec3 eye, BlockPos center) {
        double dx = center.getX() + 0.5D - eye.x;
        double dy = center.getY() + 0.5D - eye.y;
        double dz = center.getZ() + 0.5D - eye.z;
        return Math.sqrt((dx * dx) + (dy * dy) + (dz * dz));
    }

    private static ResourceLocation textureFor(Planet planet) {
        return ResourceLocation.fromNamespaceAndPath(CreateAstronauts.MODID,
                "textures/environment/planet_" + planet.id() + ".png");
    }
}
