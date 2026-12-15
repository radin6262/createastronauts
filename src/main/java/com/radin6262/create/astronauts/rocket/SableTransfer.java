package com.radin6262.create.astronauts.rocket;

import com.radin6262.create.astronauts.CreateAstronauts;

import dev.egg.dimensionalsable.SubLevelWarper;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.SubLevelAccess;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import org.joml.Vector3d;

import java.util.UUID;

/**
 * Moves the Sable sub-level a player stands on to another dimension.
 * It uses the Dimensional Sable addon, so linked sub-levels, block data,
 * entities and vehicles move together.
 * Only load this class when Sable is present.
 */
public final class SableTransfer {
    /** How far from a sub-level the player may be and still move with it, in blocks. */
    private static final double RIG_SEARCH_RANGE = 6.0D;

    /** True when the player stands on, or rides, a Sable sub-level. */
    public static boolean hasRig(Entity entity) {
        try {
            if (!(entity.level() instanceof ServerLevel level)) {
                return false;
            }
            return findSubLevel(entity, level) != null;
        } catch (Throwable throwable) {
            return false;
        }
    }

    /** True when the player is on a Sable sub-level and the warp worked. */
    public static boolean warpRig(Entity entity, ServerLevel target, double x, double y, double z) {
        try {
            if (!(entity.level() instanceof ServerLevel source)) {
                return false;
            }
            if (source == target) {
                return true;
            }
            ServerSubLevel serverSubLevel = findSubLevel(entity, source);
            if (serverSubLevel == null) {
                CreateAstronauts.LOGGER.info("SABLE WARP DEBUG: no rig found near player");
                return false;
            }
            Vector3d oldOrigin = new Vector3d(serverSubLevel.logicalPose().position());
            Vector3d targetPos = new Vector3d(x, y, z);
            // Keep the player at the same spot on the rig after the move.
            double localX = entity.getX() - oldOrigin.x;
            double localY = entity.getY() - oldOrigin.y;
            double localZ = entity.getZ() - oldOrigin.z;
            UUID vehicleId = entity.getVehicle() != null ? entity.getVehicle().getUUID() : null;
            CreateAstronauts.LOGGER.info(
                    "SABLE WARP DEBUG: ID={}, OldOrigin={}, OldBounds={}, Target={}, PlayerLocal=({}, {}, {})",
                    serverSubLevel.getUniqueId(),
                    oldOrigin,
                    serverSubLevel.boundingBox(),
                    targetPos,
                    localX, localY, localZ);
            if (!warp(serverSubLevel, target, targetPos)) {
                return false;
            }
            ServerSubLevelContainer targetContainer = SubLevelContainer.getContainer(target);
            SubLevel moved = targetContainer != null
                    ? targetContainer.getSubLevel(serverSubLevel.getUniqueId())
                    : null;
            if (!(moved instanceof ServerSubLevel movedRig)) {
                CreateAstronauts.LOGGER.error(
                        "SABLE WARP FAILED: Rocket {} does not exist in destination!",
                        serverSubLevel.getUniqueId());
                return false;
            }
            boolean carried = entity.level() == target;
            if (entity instanceof ServerPlayer player && !carried) {
                // Dimensional Sable did not move the player. Move the player onto the rig.
                player.stopRiding();
                player.teleportTo(target, x + localX, y + localY, z + localZ,
                        player.getYRot(), player.getXRot());
                player.setDeltaMovement(Vec3.ZERO);
                player.resetFallDistance();
                if (vehicleId != null) {
                    Entity vehicle = target.getEntity(vehicleId);
                    if (vehicle != null && player.getVehicle() == null) {
                        player.startRiding(vehicle, true);
                    }
                }
            }
            CreateAstronauts.LOGGER.info(
                    "SABLE WARP SUCCESS: NewOrigin={}, NewBounds={}, PlayerCarried={}, PlayerLanded={}",
                    movedRig.logicalPose().position(),
                    movedRig.boundingBox(),
                    carried,
                    entity.level() == target);
            return true;
        } catch (Throwable throwable) {
            CreateAstronauts.LOGGER.error("Could not warp the rig to another dimension", throwable);
            return false;
        }
    }

    /**
     * Warps the sub-level and all sub-levels linked to it to the target spot.
     * The target spot is the new position of the sub-level origin.
     */
    public static boolean warp(ServerSubLevel subLevel, ServerLevel target, Vector3d position) {
        if (subLevel.getLevel() == target) {
            return true;
        }
        int moved = SubLevelWarper.warpConnectedSubLevels(subLevel, target, position);
        if (moved <= 0) {
            CreateAstronauts.LOGGER.warn("Rig warp moved no sub-levels");
            return false;
        }
        return true;
    }

    /**
     * Finds the rig of a player. It first asks Sable for the rig the player stands on
     * or rides. If that fails, it looks for the closest rig near the player.
     */
    private static ServerSubLevel findSubLevel(Entity entity, ServerLevel source) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(source);
        if (container == null) {
            return null;
        }
        SubLevelAccess tracked = null;
        try {
            tracked = SableCompanion.INSTANCE.getTrackingOrVehicleSubLevel(entity);
            if (tracked == null) {
                tracked = SableCompanion.INSTANCE.getLastTrackingSubLevel(entity);
            }
        } catch (Throwable throwable) {
            tracked = null;
        }
        if (tracked != null) {
            SubLevel subLevel = container.getSubLevel(tracked.getUniqueId());
            if (subLevel instanceof ServerSubLevel serverSubLevel && !serverSubLevel.isRemoved()) {
                return serverSubLevel;
            }
        }
        // Fallback: the rig closest to the player.
        double px = entity.getX();
        double py = entity.getY();
        double pz = entity.getZ();
        ServerSubLevel best = null;
        double bestDistance = RIG_SEARCH_RANGE * RIG_SEARCH_RANGE;
        for (ServerSubLevel candidate : container.getAllSubLevels()) {
            if (candidate.isRemoved()) {
                continue;
            }
            BoundingBox3dc box = candidate.boundingBox();
            double dx = Math.max(box.minX() - px, Math.max(0.0D, px - box.maxX()));
            double dy = Math.max(box.minY() - py, Math.max(0.0D, py - box.maxY()));
            double dz = Math.max(box.minZ() - pz, Math.max(0.0D, pz - box.maxZ()));
            double distance = dx * dx + dy * dy + dz * dz;
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    private SableTransfer() {
    }
}
