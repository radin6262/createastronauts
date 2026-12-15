package com.radin6262.create.astronauts.rocket;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.radin6262.create.astronauts.block.ModBlocks;
import com.radin6262.create.astronauts.blockentity.SableThrusterBlockEntity;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import org.joml.Vector3d;

/**
 * Pushes every thruster of this mod that sits on a Sable sub-level.
 * The game never ticks block entities that sit in a Sable plot, and a plot block
 * can only be found from the level, so this class walks the rigs each tick.
 */
public final class ThrusterForces {
    /** Push of a main thruster, as a multiple of its weight. */
    public static final double THRUST_TO_WEIGHT = 1.8D;

    /** Push of a creative thruster, as a multiple of its weight. */
    public static final double CREATIVE_THRUST_TO_WEIGHT = 3.6D;

    /** Turn speed of an RCS thruster, in radians per second. */
    public static final double RCS_TURN_SPEED = 1.6D;

    /** Top speed of a rig that a thruster pushes, in blocks per second. */
    public static final double MAX_SPEED = 30.0D;

    /** Top speed of a rig that a creative thruster pushes, in blocks per second. */
    public static final double CREATIVE_MAX_SPEED = 60.0D;

    /** A thruster pushes with at least this much gravity, so it also works in space. */
    public static final double MIN_THRUST_GRAVITY = 4.0D;

    /** A thruster does not push a rig above this Y. It stops empty rigs from flying off. */
    public static final double MAX_THRUST_Y = 1000.0D;

    /** How often the thruster positions of a rig are looked up again, in ticks. */
    private static final int RESCAN_TICKS = 20;

    private static final Map<UUID, List<BlockPos>> POSITIONS = new HashMap<>();
    private static final Map<UUID, Long> LAST_SCAN = new HashMap<>();
    private static final Set<BlockPos> REPORTED = new HashSet<>();

    /** Runs every thruster of this level for one server tick. */
    public static void tick(ServerLevel level) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(level);
        if (container == null) {
            return;
        }
        for (ServerSubLevel subLevel : container.getAllSubLevels()) {
            for (BlockPos pos : thrustersOf(level, container, subLevel)) {
                if (level.getBlockEntity(pos) instanceof SableThrusterBlockEntity thruster) {
                    push(level, pos, thruster, subLevel);
                }
            }
        }
    }

    /** The thruster blocks of one rig. The list is cached for a short time. */
    private static List<BlockPos> thrustersOf(ServerLevel level, ServerSubLevelContainer container,
            ServerSubLevel subLevel) {
        UUID id = subLevel.getUniqueId();
        long now = level.getGameTime();
        Long last = LAST_SCAN.get(id);
        List<BlockPos> cached = POSITIONS.get(id);
        if (cached != null && last != null && now - last < RESCAN_TICKS) {
            return cached;
        }
        List<BlockPos> found = new java.util.ArrayList<>();
        try {
            BlockPos.betweenClosedStream(subLevel.getPlot().getBoundingBox().toMojang()).forEach(pos -> {
                BlockState state = level.getBlockState(pos);
                if (isThruster(state)) {
                    found.add(pos.immutable());
                }
            });
        } catch (Throwable ignored) {
            // A rig that goes away during the scan is fine.
        }
        POSITIONS.put(id, found);
        LAST_SCAN.put(id, now);
        return found;
    }

    private static boolean isThruster(BlockState state) {
        return state.getBlock() == ModBlocks.SABLE_THRUSTER.get()
                || state.getBlock() == ModBlocks.RCS_THRUSTER.get()
                || state.getBlock() == ModBlocks.CREATIVE_SABLE_THRUSTER.get()
                || state.getBlock() == ModBlocks.CREATIVE_RCS_THRUSTER.get();
    }

    private static void push(ServerLevel level, BlockPos pos, SableThrusterBlockEntity thruster,
            ServerSubLevel subLevel) {
        try {
            if (!thruster.isPoweredNow()) {
                return;
            }
            if (thruster.isCreative()) {
                if (REPORTED.add(pos)) {
                    com.radin6262.create.astronauts.CreateAstronauts.LOGGER.info(
                            "Creative thruster at {} runs without fuel.", pos);
                }
            } else if (!thruster.consumeFuel()) {
                if (REPORTED.add(pos)) {
                    com.radin6262.create.astronauts.CreateAstronauts.LOGGER.info(
                            "Thruster at {} needs fuel.", pos);
                }
                return;
            }
            SubLevelPhysicsSystem physicsSystem = SubLevelPhysicsSystem.get(level);
            if (physicsSystem == null) {
                return;
            }
            RigidBodyHandle handle = physicsSystem.getPhysicsHandle(subLevel);
            if (handle == null || !handle.isValid()) {
                return;
            }

            var pose = subLevel.logicalPose();
            if (pose.position().y > MAX_THRUST_Y) {
                return;
            }
            Vector3d up = pose.transformNormal(new Vector3d(0.0D, 1.0D, 0.0D), new Vector3d());
            double tick = 1.0D / 20.0D;

            if (thruster.isRcs()) {
                // Turn only up to the turn speed, so the rig does not spin faster and faster.
                double spin = Math.abs(handle.getAngularVelocity(new Vector3d()).dot(up));
                if (spin < RCS_TURN_SPEED) {
                    double step = Math.min(RCS_TURN_SPEED - spin, RCS_TURN_SPEED * tick);
                    handle.addLinearAndAngularVelocity(new Vector3d(), up.mul(step, new Vector3d()));
                }
            } else {
                double gravity = Math.max(MIN_THRUST_GRAVITY,
                        Math.abs(DimensionPhysicsData.getGravity(level, pose.position()).y));
                double ratio = thruster.isCreative() ? CREATIVE_THRUST_TO_WEIGHT : THRUST_TO_WEIGHT;
                double top = thruster.isCreative() ? CREATIVE_MAX_SPEED : MAX_SPEED;
                // Push only up to the top speed, so the rig does not fly off the world.
                double rise = handle.getLinearVelocity(new Vector3d()).dot(up);
                if (rise < top) {
                    double step = Math.min(top - rise, gravity * ratio * tick);
                    handle.addLinearAndAngularVelocity(up.mul(step, new Vector3d()), new Vector3d());
                }
            }
            if (REPORTED.add(pos)) {
                com.radin6262.create.astronauts.CreateAstronauts.LOGGER.info(
                        "Thruster at {} is pushing sub-level {}.", pos, subLevel.getUniqueId());
            }
            spawnExhaust(level, pos, pose);
        } catch (Throwable ignored) {
            // Sable must never crash because of this block.
        }
    }

    /** Draws the exhaust below the thruster, in the world position of the rig. */
    private static void spawnExhaust(ServerLevel level, BlockPos pos,
            dev.ryanhcode.sable.companion.math.Pose3dc pose) {
        Vector3d nozzle = new Vector3d(pos.getX() + 0.5D, pos.getY() + 0.45D, pos.getZ() + 0.5D);
        Vector3d base = pose.transformPosition(nozzle, new Vector3d());
        Vector3d down = pose.transformNormal(new Vector3d(0.0D, -1.0D, 0.0D), new Vector3d());
        for (int i = 0; i < 3; i++) {
            Vector3d point = new Vector3d(base).fma(i * 0.4D, down);
            level.sendParticles(ParticleTypes.FLAME, point.x, point.y, point.z, 2, 0.12D, 0.12D, 0.12D, 0.01D);
            level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, point.x, point.y, point.z, 1, 0.15D, 0.15D,
                    0.15D, 0.01D);
        }
    }

    /** Forgets the cached rigs of a level that unloads. */
    public static void clear() {
        POSITIONS.clear();
        LAST_SCAN.clear();
        REPORTED.clear();
    }

    private ThrusterForces() {
    }
}
