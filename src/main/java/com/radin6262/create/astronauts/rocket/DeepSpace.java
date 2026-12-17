package com.radin6262.create.astronauts.rocket;

import com.radin6262.create.astronauts.CreateAstronauts;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * The deep space dimension. You fly here after you go above a certain height.
 * It holds a small solar system: the Sun in the middle, the planets on orbits
 * around it, and the Moon close to Earth. Hit a planet to land on it.
 * The bodies are drawn in the sky as cubes, so you see them from far away.
 */
public final class DeepSpace {
    public static final ResourceKey<Level> DEEP_SPACE = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(CreateAstronauts.MODID, "deep_space"));

    /** The Y height of the solar system plane. */
    public static final int PLANE_Y = 500;

    /** The Sun at the center of the solar system. */
    public static final BlockPos SUN_CENTER = new BlockPos(0, PLANE_Y, 0);

    /** The visual radius of the Sun, in blocks. */
    public static final double SUN_RADIUS = 110.0D;

    /** The orbit of Earth around the Sun, in blocks. */
    public static final double EARTH_ORBIT = 1400.0D;

    /** Half the side of the Earth cube, in blocks. */
    public static final double EARTH_RADIUS = 105.0D;

    /** The orbit of the Moon around Earth, in blocks. */
    public static final double MOON_ORBIT = 300.0D;

    private static final double MOON_ANGLE = 90.0D;

    /** How far above a body a rig comes into deep space, in blocks. */
    private static final double ARRIVAL_HEIGHT = 50.0D;

    /** Where a rig arrives in deep space after it leaves Earth. */
    public static final BlockPos ENTRY = arrivalAbove(earthCenter(), EARTH_RADIUS);

    /** The center of Earth in deep space. */
    public static BlockPos earthCenter() {
        return new BlockPos((int) Math.round(EARTH_ORBIT), PLANE_Y, 0);
    }

    /** The center of a planet model in deep space. */
    public static BlockPos planetCenter(Planet planet) {
        if (planet == Planet.MOON) {
            double angle = Math.toRadians(MOON_ANGLE);
            double x = earthCenter().getX() + Math.cos(angle) * MOON_ORBIT;
            double z = earthCenter().getZ() + Math.sin(angle) * MOON_ORBIT;
            return new BlockPos((int) Math.round(x), PLANE_Y, (int) Math.round(z));
        }
        double angle = Math.toRadians(planetAngle(planet));
        double distance = planetOrbitRadius(planet);
        int x = (int) Math.round(Math.cos(angle) * distance);
        int z = (int) Math.round(Math.sin(angle) * distance);
        return new BlockPos(x, PLANE_Y, z);
    }

    /** Half the side of the cube of a planet, in blocks. */
    public static double planetRadius(Planet planet) {
        return switch (planet) {
            case MOON -> 32.0D;
            case MERCURY -> 22.0D;
            case VENUS -> 34.0D;
            case MARS -> 28.0D;
            case JUPITER -> 72.0D;
            case SATURN -> 60.0D;
        };
    }

    /** The radius of a planet orbit around the Sun, in blocks. */
    public static double planetOrbitRadius(Planet planet) {
        return switch (planet) {
            case MOON -> MOON_ORBIT;
            case MERCURY -> 600.0D;
            case VENUS -> 950.0D;
            case MARS -> 1900.0D;
            case JUPITER -> 2600.0D;
            case SATURN -> 3300.0D;
        };
    }

    private static double planetAngle(Planet planet) {
        return switch (planet) {
            case MOON -> MOON_ANGLE;
            case MERCURY -> 210.0D;
            case VENUS -> 300.0D;
            case MARS -> 140.0D;
            case JUPITER -> 250.0D;
            case SATURN -> 335.0D;
        };
    }

    /** Where a rig arrives in deep space after it leaves a planet. */
    public static BlockPos arrivalPoint(Planet planet) {
        return arrivalAbove(planetCenter(planet), planetRadius(planet));
    }

    private static BlockPos arrivalAbove(BlockPos center, double radius) {
        int y = (int) Math.round(PLANE_Y + radius + ARRIVAL_HEIGHT);
        return new BlockPos(center.getX(), y, center.getZ());
    }

    /** The cube hitbox of a body. Its side length is 2 * radius. */
    public static AABB bodyBox(BlockPos center, double radius) {
        double x = center.getX() + 0.5D;
        double y = center.getY() + 0.5D;
        double z = center.getZ() + 0.5D;
        return new AABB(x - radius, y - radius, z - radius, x + radius, y + radius, z + radius);
    }

    /** True when the entity touches or enters the cube hitbox of a body. */
    public static boolean hitsBody(Entity entity, BlockPos center, double radius) {
        return bodyBox(center, radius).intersects(entity.getBoundingBox());
    }

    private DeepSpace() {
    }
}
