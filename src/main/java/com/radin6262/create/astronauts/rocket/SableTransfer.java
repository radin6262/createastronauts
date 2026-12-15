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
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.joml.Vector3d;

import java.util.UUID;

/**
 * Moves the Sable sub-level a player is actually standing on or riding to another dimension.
 *
 * Tracking UUIDs are treated only as hints: every candidate must still be close to the player's
 * bounding box. Player coordinates are converted through the sub-level pose so rotated rigs
 * preserve the player's position relative to the rocket.
 *
 * When returning to the Overworld, inherited physics velocity is cleared after the rig has been
 * moved. Gravity remains enabled, so the rocket can fall naturally from its return altitude.
 * Only load/call this class when Sable and Dimensional Sable are present.
 */
public final class SableTransfer {

    /** Maximum separation between the player's bounding box and the rig bounds. */
    private static final double RIG_SEARCH_RANGE = 6.0D;
    private static final double RIG_SEARCH_RANGE_SQUARED =
            RIG_SEARCH_RANGE * RIG_SEARCH_RANGE;

    /** How close the carried player must be to the calculated destination position. */
    private static final double DESTINATION_POSITION_EPSILON_SQUARED = 0.25D;

    /** True when the entity is currently close enough to a loaded Sable sub-level. */
    public static boolean hasRig(Entity entity) {
        if (entity == null || !(entity.level() instanceof ServerLevel level)) {
            return false;
        }

        try {
            return findSubLevel(entity, level) != null;
        } catch (Throwable throwable) {
            CreateAstronauts.LOGGER.error(
                    "Could not determine which Sable rig the entity is on",
                    throwable
            );
            return false;
        }
    }

    /**
     * Warps the player's nearby Sable rig and places the player at the same local position
     * on the destination rig.
     *
     * Returns false if there is no nearby rig, or if the rig could not be moved. The caller
     * must distinguish those cases with hasRig(): only the no-rig case should fall back to
     * ordinary player-only travel.
     */
    public static boolean warpRig(Entity entity, ServerLevel target, double x, double y, double z) {
        if (!(entity instanceof ServerPlayer player)) {
            return false;
        }
        if (target == null || !(player.level() instanceof ServerLevel source)) {
            return false;
        }
        if (source == target) {
            return true;
        }

        try {
            ServerSubLevel sourceRig = findSubLevel(player, source);
            if (sourceRig == null) {
                CreateAstronauts.LOGGER.info(
                        "SABLE WARP: no rig found within {} blocks of player",
                        RIG_SEARCH_RANGE
                );
                return false;
            }

            UUID rigId = sourceRig.getUniqueId();
            Vector3d oldOrigin = new Vector3d(sourceRig.logicalPose().position());
            Vector3d targetOrigin = new Vector3d(x, y, z);

            // Convert the player's world-space feet position into the source rig's local space.
            // Subtracting logicalPose().position() is incorrect whenever the rig is rotated.
            Vector3d playerLocalPosition = new Vector3d(
                    player.getX(),
                    player.getY(),
                    player.getZ()
            );
            sourceRig.logicalPose().transformPositionInverse(playerLocalPosition);

            // Keep the actual vehicle reference as well as its UUID. If Sable moved the same
            // entity instance into the destination, the direct reference can still be useful
            // even when ServerLevel#getEntity(UUID) has not found it yet.
            Entity previousVehicle = player.getVehicle();
            UUID vehicleId = previousVehicle != null ? previousVehicle.getUUID() : null;

            Entity vehicleBeforeWarp = player.getVehicle();

            if (vehicleBeforeWarp != null) {
                AABB searchBounds = sourceRig.boundingBox()
                        .toMojang()
                        .inflate(1.0D);

                boolean includedInWarpSearch = source.getEntities(
                        null,
                        searchBounds
                ).stream().anyMatch(e ->
                        e.getUUID().equals(vehicleBeforeWarp.getUUID())
                );

                CreateAstronauts.LOGGER.info(
                        "SABLE SEAT DIAGNOSTIC: UUID={}, Type={}, Class={}, " +
                                "Position={}, Bounds={}, WarpSearchBounds={}, " +
                                "IncludedInWarpSearch={}, IsPassenger={}, RootVehicle={}",
                        vehicleBeforeWarp.getUUID(),
                        vehicleBeforeWarp.getType(),
                        vehicleBeforeWarp.getClass().getName(),
                        vehicleBeforeWarp.position(),
                        vehicleBeforeWarp.getBoundingBox(),
                        searchBounds,
                        includedInWarpSearch,
                        vehicleBeforeWarp.isPassenger(),
                        vehicleBeforeWarp.getRootVehicle().getUUID()
                );
            }

            CreateAstronauts.LOGGER.info(
                    "SABLE WARP DEBUG: Rig={}, OldOrigin={}, OldBounds={}, TargetOrigin={}, " +
                            "PlayerWorld={}, PlayerRigLocal={}, Vehicle={}",
                    rigId,
                    oldOrigin,
                    sourceRig.boundingBox(),
                    targetOrigin,
                    player.position(),
                    playerLocalPosition,
                    vehicleId
            );

            if (!warp(sourceRig, target, targetOrigin)) {
                CreateAstronauts.LOGGER.error(
                        "SABLE WARP FAILED: Sub-level warper failed for rig {}",
                        rigId
                );
                return false;
            }

            ServerSubLevelContainer targetContainer = SubLevelContainer.getContainer(target);
            SubLevel movedSubLevel = targetContainer != null
                    ? targetContainer.getSubLevel(rigId)
                    : null;

            if (!(movedSubLevel instanceof ServerSubLevel movedRig) || movedRig.isRemoved()) {
                CreateAstronauts.LOGGER.error(
                        "SABLE WARP FAILED: Rig {} was not found in the destination dimension after warping",
                        rigId
                );
                return false;
            }

            // A rocket returning from Deep Space may still carry its old high-speed ascent or
            // descent velocity. Clear that inherited momentum in the DESTINATION physics
            // pipeline, after Dimensional Sable has registered the moved sub-level there.
            // Do not pause physics or alter gravity: the rocket should still fall naturally.
            if (target.dimension().equals(Level.OVERWORLD)) {
                resetRigVelocity(targetContainer, movedRig);
            }

            // Rebuild the world position through the destination pose. This preserves the
            // player's exact local position even when the rocket has a non-identity rotation.
            Vector3d destinationPlayerPosition = new Vector3d(playerLocalPosition);
            movedRig.logicalPose().transformPosition(destinationPlayerPosition);

            boolean playerWasCarried = player.serverLevel() == target;
            boolean playerAlreadyAtDestination = playerWasCarried
                    && player.position().distanceToSqr(
                            destinationPlayerPosition.x,
                            destinationPlayerPosition.y,
                            destinationPlayerPosition.z
                    ) <= DESTINATION_POSITION_EPSILON_SQUARED;

            // Do not use the whole rig AABB as proof that the carried player is correctly
            // positioned. A large rocket could contain a badly misplaced player and still
            // pass an AABB range check. Compare against the actual transformed player position.
            if (!playerAlreadyAtDestination) {
                player.stopRiding();
                player.teleportTo(
                        target,
                        destinationPlayerPosition.x,
                        destinationPlayerPosition.y,
                        destinationPlayerPosition.z,
                        player.getYRot(),
                        player.getXRot()
                );
                player.setDeltaMovement(Vec3.ZERO);
                player.resetFallDistance();
            }

            // If the player was transferred while still attached to the correct vehicle,
            // leave that attachment alone. Otherwise, try the destination entity lookup first,
            // then the original reference in case Sable moved that same instance.
            if (vehicleId != null) {
                Entity currentVehicle = player.getVehicle();
                boolean currentVehicleIsValid = currentVehicle != null
                        && !currentVehicle.isRemoved()
                        && currentVehicle.level() == target
                        && vehicleId.equals(currentVehicle.getUUID());

                if (!currentVehicleIsValid && currentVehicle != null) {
                    player.stopRiding();
                }

                if (player.getVehicle() == null) {
                    Entity movedVehicle = target.getEntity(vehicleId);

                    if ((movedVehicle == null || movedVehicle.isRemoved())
                            && previousVehicle != null
                            && !previousVehicle.isRemoved()
                            && previousVehicle.level() == target) {
                        movedVehicle = previousVehicle;
                    }

                    if (movedVehicle != null
                            && !movedVehicle.isRemoved()
                            && movedVehicle != player
                            && movedVehicle.level() == target) {
                        player.startRiding(movedVehicle, true);
                        CreateAstronauts.LOGGER.info(
                                "SABLE WARP: Reattached player to vehicle {} ({})",
                                vehicleId,
                                movedVehicle.getClass().getName()
                        );
                    } else {
                        CreateAstronauts.LOGGER.warn(
                                "SABLE WARP: Previous vehicle {} was not available in the destination. " +
                                        "Player remains at the transformed rig-local position.",
                                vehicleId
                        );
                    }
                }
            }

            boolean playerWithinRigRange = player.serverLevel() == target
                    && isWithinRigRange(movedRig, player);

            CreateAstronauts.LOGGER.info(
                    "SABLE WARP SUCCESS: Rig={}, NewOrigin={}, NewBounds={}, " +
                            "PlayerWasCarried={}, PlayerWasRepositioned={}, PlayerWithinRigRange={}, " +
                            "DestinationPlayer={}, RigLocalPlayer={}",
                    rigId,
                    movedRig.logicalPose().position(),
                    movedRig.boundingBox(),
                    playerWasCarried,
                    !playerAlreadyAtDestination,
                    playerWithinRigRange,
                    player.position(),
                    playerLocalPosition
            );

            if (!playerWithinRigRange) {
                CreateAstronauts.LOGGER.warn(
                        "SABLE WARP: Rig {} moved, but the player is not within {} blocks of its bounds " +
                                "after placement",
                        rigId,
                        RIG_SEARCH_RANGE
                );
            }

            return true;
        } catch (Throwable throwable) {
            CreateAstronauts.LOGGER.error("Could not warp the Sable rig to another dimension", throwable);
            return false;
        }
    }

    /**
     * Clears inherited linear and angular velocity from a rig in its destination physics system.
     * Gravity is not changed. The body is woken so destination-world physics continues normally.
     */
    private static void resetRigVelocity(
            ServerSubLevelContainer destinationContainer,
            ServerSubLevel movedRig
    ) {
        if (destinationContainer == null || movedRig == null || movedRig.isRemoved()) {
            return;
        }

        try {
            var physicsSystem = destinationContainer.physicsSystem();
            if (physicsSystem == null) {
                CreateAstronauts.LOGGER.warn(
                        "SABLE WARP: Destination physics system was unavailable; could not reset velocity for {}",
                        movedRig.getUniqueId()
                );
                return;
            }

            var pipeline = physicsSystem.getPipeline();
            Vector3d linearBefore = pipeline.getLinearVelocity(movedRig, new Vector3d());
            Vector3d angularBefore = pipeline.getAngularVelocity(movedRig, new Vector3d());

            // ServerSubLevel implements PhysicsPipelineBody, which is the body type accepted
            // by PhysicsPipeline#resetVelocity and #wakeUp.
            pipeline.resetVelocity(movedRig);
            pipeline.wakeUp(movedRig);

            Vector3d linearAfter = pipeline.getLinearVelocity(movedRig, new Vector3d());
            Vector3d angularAfter = pipeline.getAngularVelocity(movedRig, new Vector3d());

            CreateAstronauts.LOGGER.info(
                    "SABLE WARP: Reset inherited Overworld velocity for rig {}. " +
                            "Linear {} -> {}, Angular {} -> {}",
                    movedRig.getUniqueId(),
                    linearBefore,
                    linearAfter,
                    angularBefore,
                    angularAfter
            );
        } catch (Throwable throwable) {
            // Do not report the entire successful dimension warp as failed just because the
            // optional velocity cleanup could not run. The before/after diagnostic will make
            // this failure visible in the log.
            CreateAstronauts.LOGGER.error(
                    "SABLE WARP: Could not reset destination physics velocity for rig {}",
                    movedRig.getUniqueId(),
                    throwable
            );
        }
    }

    /**
     * Warps the supplied sub-level and all sub-levels linked to it. The position is the
     * destination position of the root sub-level's logical pose.
     */
    public static boolean warp(ServerSubLevel subLevel, ServerLevel target, Vector3d position) {
        if (subLevel == null || target == null || position == null || subLevel.isRemoved()) {
            return false;
        }
        if (subLevel.getLevel() == target) {
            return true;
        }

        try {
            int movedCount = SubLevelWarper.warpConnectedSubLevels(subLevel, target, position);
            if (movedCount <= 0) {
                CreateAstronauts.LOGGER.warn(
                        "SABLE WARP: Connected-sub-level warper reported {} moved sub-levels",
                        movedCount
                );
                return false;
            }

            CreateAstronauts.LOGGER.info(
                    "SABLE WARP: Dimensional Sable moved {} connected sub-level(s)",
                    movedCount
            );
            return true;
        } catch (Throwable throwable) {
            CreateAstronauts.LOGGER.error("Dimensional Sable failed while moving connected sub-levels", throwable);
            return false;
        }
    }

    /**
     * Finds the sub-level the player is actually near. Sable's last-tracking UUID is only
     * historical state; it is not proof that the player is still beside that sub-level.
     */
    private static ServerSubLevel findSubLevel(Entity entity, ServerLevel source) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(source);
        if (container == null) {
            return null;
        }

        // First preference: active tracking or the sub-level containing the player's vehicle.
        SubLevelAccess tracked = null;
        try {
            tracked = SableCompanion.INSTANCE.getTrackingOrVehicleSubLevel(entity);
        } catch (Throwable throwable) {
            CreateAstronauts.LOGGER.debug("Could not read Sable's active tracking association", throwable);
        }

        ServerSubLevel resolved = resolveNearbyTrackedSubLevel(tracked, container, entity);
        if (resolved != null) {
            return resolved;
        }

        // Second preference: last-tracked UUID, but accept it only if it is still nearby.
        SubLevelAccess lastTracked = null;
        try {
            lastTracked = SableCompanion.INSTANCE.getLastTrackingSubLevel(entity);
        } catch (Throwable throwable) {
            CreateAstronauts.LOGGER.debug("Could not read Sable's last tracking association", throwable);
        }

        resolved = resolveNearbyTrackedSubLevel(lastTracked, container, entity);
        if (resolved != null) {
            return resolved;
        }

        // Final fallback: choose the nearest loaded sub-level whose global bounds are close
        // to the player's full bounding box. This uses exactly the same distance rule above.
        ServerSubLevel best = null;
        double bestDistanceSquared = RIG_SEARCH_RANGE_SQUARED;

        for (ServerSubLevel candidate : container.getAllSubLevels()) {
            if (!isValidCandidate(candidate, source)) {
                continue;
            }

            double distanceSquared = distanceSquaredToRig(candidate, entity);
            if (distanceSquared <= bestDistanceSquared) {
                bestDistanceSquared = distanceSquared;
                best = candidate;
            }
        }

        return best;
    }

    private static ServerSubLevel resolveNearbyTrackedSubLevel(
            SubLevelAccess tracked,
            ServerSubLevelContainer container,
            Entity entity
    ) {
        if (tracked == null) {
            return null;
        }

        SubLevel subLevel = container.getSubLevel(tracked.getUniqueId());
        if (!(subLevel instanceof ServerSubLevel candidate)
                || !isValidCandidate(candidate, (ServerLevel) entity.level())) {
            return null;
        }

        return distanceSquaredToRig(candidate, entity) <= RIG_SEARCH_RANGE_SQUARED
                ? candidate
                : null;
    }

    private static boolean isValidCandidate(ServerSubLevel candidate, ServerLevel expectedLevel) {
        return candidate != null
                && !candidate.isRemoved()
                && candidate.getLevel() == expectedLevel;
    }

    /** Returns true when the entity's AABB is no more than RIG_SEARCH_RANGE from the rig AABB. */
    private static boolean isWithinRigRange(ServerSubLevel rig, Entity entity) {
        return rig != null
                && !rig.isRemoved()
                && distanceSquaredToRig(rig, entity) <= RIG_SEARCH_RANGE_SQUARED;
    }

    private static double distanceSquaredToRig(ServerSubLevel rig, Entity entity) {
        BoundingBox3dc rigBounds = rig.boundingBox();
        AABB entityBounds = entity.getBoundingBox();

        double dx = intervalGap(
                entityBounds.minX,
                entityBounds.maxX,
                rigBounds.minX(),
                rigBounds.maxX()
        );
        double dy = intervalGap(
                entityBounds.minY,
                entityBounds.maxY,
                rigBounds.minY(),
                rigBounds.maxY()
        );
        double dz = intervalGap(
                entityBounds.minZ,
                entityBounds.maxZ,
                rigBounds.minZ(),
                rigBounds.maxZ()
        );

        return dx * dx + dy * dy + dz * dz;
    }

    /** Distance between two one-dimensional intervals; zero when they overlap. */
    private static double intervalGap(
            double firstMin,
            double firstMax,
            double secondMin,
            double secondMax
    ) {
        if (firstMax < secondMin) {
            return secondMin - firstMax;
        }
        if (secondMax < firstMin) {
            return firstMin - secondMax;
        }
        return 0.0D;
    }

    private SableTransfer() {
    }
}
