package com.radin6262.create.astronauts.rocket;

import com.radin6262.create.astronauts.CreateAstronauts;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.entity.EntitySubLevelUtil;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3dc;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelData;
import dev.ryanhcode.sable.sublevel.storage.serialization.SubLevelSerializer;
import dev.ryanhcode.sable.util.SableNBTUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Moves the Sable sub-level a player is actually standing on or riding to another dimension.
 *
 * This class contains its own cross-dimension transfer implementation. It uses Sable's
 * serializer/loader, transforms block-entity
 * position NBT, moves connected sub-levels, and transfers entities found in both coordinate
 * spaces used by Sable:
 *
 *  - the transformed Minecraft world-space sub-level bounds; and
 *  - the internal plot-space bounds, where retained entities such as Create SeatEntity live.
 *
 * Only load/call this class when Sable is present.
 */
public final class SableTransfer {

    /** Maximum separation between the player's bounding box and the rig bounds. */
    private static final double RIG_SEARCH_RANGE = 6.0D;
    private static final double RIG_SEARCH_RANGE_SQUARED = RIG_SEARCH_RANGE * RIG_SEARCH_RANGE;
    private static final double DESTINATION_POSITION_EPSILON_SQUARED = 0.25D;

    /**
     * True when the entity is currently close enough to a loaded Sable sub-level.
     */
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
            Vector3d playerRigLocal = new Vector3d(player.getX(), player.getY(), player.getZ());
            sourceRig.logicalPose().transformPositionInverse(playerRigLocal);

            Entity previousVehicle = player.getVehicle();
            UUID vehicleId = previousVehicle != null ? previousVehicle.getUUID() : null;

            if (previousVehicle != null) {
                CreateAstronauts.LOGGER.info(
                        "SABLE VEHICLE BEFORE WARP: UUID={}, Type={}, Class={}, Position={}, " +
                                "EntityId={}, Dimension={}, IsPassenger={}, RootVehicle={}",
                        previousVehicle.getUUID(),
                        previousVehicle.getType(),
                        previousVehicle.getClass().getName(),
                        previousVehicle.position(),
                        previousVehicle.getId(),
                        previousVehicle.level().dimension().location(),
                        previousVehicle.isPassenger(),
                        previousVehicle.getRootVehicle().getUUID()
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
                    playerRigLocal,
                    vehicleId
            );

            WarpResult warpResult = warpConnectedSubLevels(sourceRig, target, targetOrigin);
            if (!warpResult.success()) {
                CreateAstronauts.LOGGER.error(
                        "SABLE WARP FAILED: Could not move rig {} from {} to {}",
                        rigId,
                        source.dimension().location(),
                        target.dimension().location()
                );
                return false;
            }

            ServerSubLevelContainer targetContainer = SubLevelContainer.getContainer(target);
            SubLevel movedSubLevel = targetContainer != null
                    ? targetContainer.getSubLevel(rigId)
                    : null;

            if (!(movedSubLevel instanceof ServerSubLevel movedRig) || movedRig.isRemoved()) {
                CreateAstronauts.LOGGER.error(
                        "SABLE WARP FAILED: Rig {} was not found in the destination dimension after loading",
                        rigId
                );
                return false;
            }

            // The old high-speed velocity is already written as zero into the serialized
            // destination data for Overworld returns.
            // Gravity remains enabled, so the rocket can fall naturally from its arrival height.
            if (target.dimension().equals(Level.OVERWORLD)) {
                CreateAstronauts.LOGGER.info(
                        "SABLE WARP: Return-to-Overworld momentum reset was applied to {} moved sub-level(s)",
                        warpResult.movedSubLevels()
                );
            }

            // If the destination dimension has a shorter build-height range, the plot was
            // rebased vertically before loading. Apply the same offset to the player's local
            // coordinate so the destination pose still maps them to the correct place.
            Vector3d destinationRigLocal = new Vector3d(playerRigLocal)
                    .add(0.0D, warpResult.plotYOffsetBlocks(), 0.0D);
            Vector3d destinationPlayerPosition = new Vector3d(destinationRigLocal);
            movedRig.logicalPose().transformPosition(destinationPlayerPosition);

            // Resolve the seat/vehicle from the entities actually transferred by this routine.
            Entity movedVehicle = vehicleId != null ? warpResult.movedEntities().get(vehicleId) : null;
            if ((movedVehicle == null || movedVehicle.isRemoved() || movedVehicle.level() != target)
                    && vehicleId != null) {
                movedVehicle = target.getEntity(vehicleId);
            }

            boolean playerWasCarried = player.serverLevel() == target;
            boolean ridingExpectedVehicle = vehicleId != null
                    && player.getVehicle() != null
                    && vehicleId.equals(player.getVehicle().getUUID())
                    && player.getVehicle().level() == target;
            boolean playerAtCalculatedPosition = playerWasCarried
                    && player.position().distanceToSqr(
                            destinationPlayerPosition.x,
                            destinationPlayerPosition.y,
                            destinationPlayerPosition.z
                    ) <= DESTINATION_POSITION_EPSILON_SQUARED;

            // If the player's seat moved with the plot and the riding relation survived, preserve
            // it. Otherwise place the player using the transformed rig-local coordinates.
            boolean playerWasRepositioned = false;
            if (!playerWasCarried || (!ridingExpectedVehicle && !playerAtCalculatedPosition)) {
                if (player.getVehicle() != null) {
                    player.stopRiding();
                }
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
                playerWasRepositioned = true;
            }

            // Reattach after all entity teleports. The transfer map keeps direct references to
            // entities moved from plot-space, where ordinary world-AABB lookup cannot find them.
            if (vehicleId != null && player.getVehicle() == null) {
                if (movedVehicle != null
                        && !movedVehicle.isRemoved()
                        && movedVehicle != player
                        && movedVehicle.level() == target) {
                    player.startRiding(movedVehicle, true);
                    CreateAstronauts.LOGGER.info(
                            "SABLE WARP: Reattached player to transferred vehicle {} ({})",
                            vehicleId,
                            movedVehicle.getClass().getName()
                    );
                } else {
                    CreateAstronauts.LOGGER.warn(
                            "SABLE WARP: Vehicle {} was not transferred; player could only be placed " +
                                    "at the transformed rig-local position",
                            vehicleId
                    );
                }
            }

            boolean playerWithinRigRange = player.serverLevel() == target
                    && isWithinRigRange(movedRig, player);
            boolean playerRidingTransferredVehicle = vehicleId != null
                    && player.getVehicle() != null
                    && vehicleId.equals(player.getVehicle().getUUID())
                    && player.getVehicle().level() == target;

            CreateAstronauts.LOGGER.info(
                    "SABLE WARP SUCCESS: Rig={}, NewOrigin={}, NewBounds={}, MovedSubLevels={}, " +
                            "PlayerWasCarried={}, PlayerWasRepositioned={}, PlayerWithinRigRange={}, " +
                            "PlayerRidingTransferredVehicle={}, DestinationPlayer={}, RigLocalPlayer={}",
                    rigId,
                    movedRig.logicalPose().position(),
                    movedRig.boundingBox(),
                    warpResult.movedSubLevels(),
                    playerWasCarried,
                    playerWasRepositioned,
                    playerWithinRigRange,
                    playerRidingTransferredVehicle,
                    player.position(),
                    destinationRigLocal
            );

            if (!playerWithinRigRange) {
                CreateAstronauts.LOGGER.warn(
                        "SABLE WARP: Rig {} moved, but the player is not within {} blocks of its bounds",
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
     * Serializes, transforms, and loads the root sub-level and all connected/intersecting
     * sub-levels into the destination dimension. Entity collection checks both the world-space
     * bounds and the internal Sable plot bounds; that second search is what finds retained entities
     * such as Create SeatEntity instances.
     */
    private static WarpResult warpConnectedSubLevels(
            ServerSubLevel root,
            ServerLevel destination,
            Vector3d destinationRootPosition
    ) {
        if (root == null || destination == null || destinationRootPosition == null || root.isRemoved()) {
            return WarpResult.failure();
        }
        if (root.getLevel() == destination) {
            return new WarpResult(true, 0, 0, Map.of());
        }

        ServerLevel source = root.getLevel();
        ServerSubLevelContainer sourceContainer = SubLevelContainer.getContainer(source);
        ServerSubLevelContainer destinationContainer = SubLevelContainer.getContainer(destination);
        if (sourceContainer == null || destinationContainer == null) {
            CreateAstronauts.LOGGER.error("SABLE WARP: Source or destination Sable container is unavailable");
            return WarpResult.failure();
        }

        List<ServerSubLevel> group = getConnectedSubLevels(root);
        if (group.isEmpty()) {
            return WarpResult.failure();
        }

        // Every dependent must still belong to the source container before any destination
        // copies are created. This also prevents accidentally mixing levels from another world.
        for (ServerSubLevel subLevel : group) {
            if (subLevel == null || subLevel.isRemoved() || subLevel.getLevel() != source) {
                CreateAstronauts.LOGGER.error(
                        "SABLE WARP: Connected group contained an invalid or foreign sub-level: {}",
                        subLevel
                );
                return WarpResult.failure();
            }
        }

        // Serialize first and inspect the exact section keys Sable will load. Do not infer
        // the section range from the cached plot bounding box: it can lag behind chunk data,
        // and even one missed section can still make ServerLevelPlot.load index past the array.
        Map<UUID, CompoundTag> serializedSubLevelTags = new LinkedHashMap<>();
        int minSourceAbsoluteSectionY = Integer.MAX_VALUE;
        int maxSourceAbsoluteSectionY = Integer.MIN_VALUE;

        for (ServerSubLevel subLevel : group) {
            SubLevelData serializedData = SubLevelSerializer.toData(subLevel, List.of());
            CompoundTag serializedFullTag = serializedData.fullTag();
            serializedSubLevelTags.put(subLevel.getUniqueId(), serializedFullTag);

            CompoundTag serializedChunks = serializedFullTag.getCompound("plot").getCompound("chunks");
            for (String chunkKey : serializedChunks.getAllKeys()) {
                CompoundTag sections = serializedChunks.getCompound(chunkKey).getCompound("sections");
                for (String sectionKey : sections.getAllKeys()) {
                    final int sourceIndex;
                    try {
                        sourceIndex = Integer.parseInt(sectionKey);
                    } catch (NumberFormatException exception) {
                        throw new IllegalStateException("Invalid Sable plot section index: " + sectionKey, exception);
                    }

                    int absoluteSectionY = source.getMinSection() + sourceIndex;
                    minSourceAbsoluteSectionY = Math.min(minSourceAbsoluteSectionY, absoluteSectionY);
                    maxSourceAbsoluteSectionY = Math.max(maxSourceAbsoluteSectionY, absoluteSectionY);
                }
            }
        }

        int plotYOffsetSections = calculatePlotYOffsetSections(
                minSourceAbsoluteSectionY,
                maxSourceAbsoluteSectionY,
                destination
        );
        int plotYOffsetBlocks = Math.multiplyExact(plotYOffsetSections, 16);

        if (minSourceAbsoluteSectionY != Integer.MAX_VALUE) {
            CreateAstronauts.LOGGER.info(
                    "SABLE WARP: Serialized plot sections [{}..{}], source range [{}..{}], " +
                            "destination range [{}..{}], applying internal offset {} blocks",
                    minSourceAbsoluteSectionY,
                    maxSourceAbsoluteSectionY,
                    source.getMinSection(),
                    source.getMinSection() + source.getSectionsCount() - 1,
                    destination.getMinSection(),
                    destination.getMinSection() + destination.getSectionsCount() - 1,
                    plotYOffsetBlocks
            );
        }

        if (plotYOffsetSections != 0) {
            CreateAstronauts.LOGGER.info(
                    "SABLE WARP: Rebasing internal plot Y by {} blocks ({} sections) for {} -> {}",
                    plotYOffsetBlocks,
                    plotYOffsetSections,
                    source.dimension().location(),
                    destination.dimension().location()
            );
        }

        Quaterniond rotation = new Quaterniond().identity();
        Vector3d oldRootPosition = new Vector3d(root.logicalPose().position());
        boolean resetMomentum = destination.dimension().equals(Level.OVERWORLD);

        List<ServerSubLevel> loadedDestinationSubLevels = new ArrayList<>();
        UUID currentlyLoading = null;

        try {
            // Phase 1: create all destination sub-level copies before deleting anything in source.
            for (ServerSubLevel subLevel : group) {
                RigidBodyHandle sourcePhysicsHandle = sourceContainer.physicsSystem().getPhysicsHandle(subLevel);

                Vector3d newPosition = new Vector3d(subLevel.logicalPose().position())
                        .sub(oldRootPosition);
                rotation.transform(newPosition);
                newPosition.add(destinationRootPosition);

                Quaterniond newOrientation = rotation.mul(
                        subLevel.logicalPose().orientation(),
                        new Quaterniond()
                );
                Pose3d newPose = new Pose3d(
                        newPosition,
                        newOrientation,
                        new Vector3d(subLevel.logicalPose().rotationPoint())
                                .add(0.0D, plotYOffsetBlocks, 0.0D),
                        subLevel.logicalPose().scale()
                );

                Vector3d newLinearVelocity = sourcePhysicsHandle.getLinearVelocity(new Vector3d());
                Vector3d newAngularVelocity = sourcePhysicsHandle.getAngularVelocity(new Vector3d());
                rotation.transform(newLinearVelocity);
                rotation.transform(newAngularVelocity);

                // A return to the Overworld starts the rocket at rest. Gravity is still supplied
                // by the destination physics system on its next normal tick.
                if (resetMomentum) {
                    newLinearVelocity.zero();
                    newAngularVelocity.zero();
                }

                CompoundTag serializedFullTag = serializedSubLevelTags.get(subLevel.getUniqueId());
                if (serializedFullTag == null) {
                    throw new IllegalStateException(
                            "Missing pre-serialized Sable data for sub-level " + subLevel.getUniqueId()
                    );
                }
                CompoundTag fullTag = serializedFullTag.copy();
                fullTag.put("pose", SableNBTUtils.writePose3d(newPose));
                fullTag.put("linear_velocity", SableNBTUtils.writeVector3d(newLinearVelocity));
                fullTag.put("angular_velocity", SableNBTUtils.writeVector3d(newAngularVelocity));

                // First transform any world-space vectors stored by block entities. Plot-space
                // vectors are recognized by Sable and deliberately left alone at this stage.
                CompoundTag plotTag = fullTag.getCompound("plot");
                transformPlotBlockEntityData(
                        plotTag,
                        source,
                        oldRootPosition,
                        destinationRootPosition,
                        rotation
                );

                // Then rebase the plot's section indices and plot-local block/entity metadata
                // into the destination dimension's legal section range. Without this, Sable's
                // ServerLevelPlot.load writes source indices (e.g. 35) into a smaller destination
                // array (e.g. length 24), causing ArrayIndexOutOfBoundsException.
                rebasePlotVerticalCoordinates(
                        plotTag,
                        source,
                        destination,
                        plotYOffsetSections,
                        plotYOffsetBlocks
                );
                fullTag.put("plot", plotTag);

                SubLevelData transformedData = SubLevelSerializer.fromData(fullTag);
                if (transformedData == null) {
                    throw new IllegalStateException("Sable could not decode serialized sub-level " + subLevel.getUniqueId());
                }

                currentlyLoading = subLevel.getUniqueId();
                ServerSubLevel loaded = SubLevelSerializer.fullyLoad(destination, transformedData);
                if (loaded == null || loaded.isRemoved()) {
                    throw new IllegalStateException(
                            "Sable failed to load sub-level " + subLevel.getUniqueId() + " into " +
                                    destination.dimension().location() +
                                    ". Check for a destination plot collision or dimension build-height mismatch."
                    );
                }
                loadedDestinationSubLevels.add(loaded);
                currentlyLoading = null;
            }

            // Phase 2: collect and transfer entities only after all destination plots exist.
            // Each entity is keyed by UUID so the world-space and plot-space queries cannot
            // duplicate it.
            Set<Entity> roots = new LinkedHashSet<>();
            Set<UUID> rootEntityIds = new HashSet<>();
            for (ServerSubLevel subLevel : group) {
                EntitySearchResult found = collectEntitiesForSubLevel(source, subLevel);
                CreateAstronauts.LOGGER.info(
                        "SABLE ENTITY SEARCH: Rig={}, WorldBoundsMatches={}, PlotBoundsMatches={}, " +
                                "UniqueEntities={}, RetainedPlotEntities={}",
                        subLevel.getUniqueId(),
                        found.worldMatches(),
                        found.plotMatches(),
                        found.entities().size(),
                        found.retainedPlotEntityCount()
                );

                for (Entity candidate : found.entities().values()) {
                    if (!candidate.isPassenger() && rootEntityIds.add(candidate.getUUID())) {
                        roots.add(candidate);
                    }
                }
            }

            Map<UUID, Entity> movedEntities = teleportEntityTrees(
                    roots,
                    source,
                    destination,
                    rotation,
                    oldRootPosition,
                    destinationRootPosition,
                    plotYOffsetBlocks
            );

            // Phase 3: remove the old sub-levels after destination copies and entity moves succeed.
            for (ServerSubLevel subLevel : group) {
                if (sourceContainer.getSubLevel(subLevel.getUniqueId()) == subLevel) {
                    sourceContainer.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
                }
            }

            CreateAstronauts.LOGGER.info(
                    "SABLE WARP: Standalone transfer moved {} connected sub-level(s), " +
                            "collected {} root entities and transferred {} entities",
                    loadedDestinationSubLevels.size(),
                    roots.size(),
                    movedEntities.size()
            );

            return new WarpResult(true, loadedDestinationSubLevels.size(), plotYOffsetBlocks, movedEntities);
        } catch (Throwable throwable) {
            // Do not delete the source side if destination loading failed. Roll back every
            // destination copy that was created, including a partially loaded current copy.
            rollbackDestinationCopies(destinationContainer, loadedDestinationSubLevels, currentlyLoading);
            CreateAstronauts.LOGGER.error(
                    "SABLE WARP: Standalone transfer failed; source sub-levels were retained",
                    throwable
            );
            return WarpResult.failure();
        }
    }

    /**
     * Computes a common section-aligned Y offset from the exact non-air section keys in the
     * serialized plots. The returned offset moves plot-local data only; the matching rotationPoint
     * adjustment preserves the sub-level's world-space transform.
     */
    private static int calculatePlotYOffsetSections(
            int minSourceAbsoluteSectionY,
            int maxSourceAbsoluteSectionY,
            ServerLevel destination
    ) {
        if (minSourceAbsoluteSectionY == Integer.MAX_VALUE
                || maxSourceAbsoluteSectionY == Integer.MIN_VALUE) {
            return 0;
        }

        int destinationMinSectionY = destination.getMinSection();
        int destinationMaxSectionYExclusive = destinationMinSectionY + destination.getSectionsCount();

        int minimumShift = destinationMinSectionY - minSourceAbsoluteSectionY;
        int maximumShift = (destinationMaxSectionYExclusive - 1) - maxSourceAbsoluteSectionY;

        if (minimumShift > maximumShift) {
            throw new IllegalStateException(
                    "Serialized connected Sable plots are taller than destination build height. " +
                            "Serialized section range [" + minSourceAbsoluteSectionY + ", " +
                            maxSourceAbsoluteSectionY + "], destination section range [" +
                            destinationMinSectionY + ", " + (destinationMaxSectionYExclusive - 1) + "]"
            );
        }

        // Keep the original local Y whenever it already fits. Otherwise move only as far as
        // required to fit the full serialized section range.
        return Math.max(minimumShift, Math.min(0, maximumShift));
    }

    /**
     * Reindexes serialized plot sections for the destination level and shifts plot-local block
     * entity/tick coordinates by the same section-aligned offset. Cached heightmaps are discarded
     * because their packed size is dimension-height dependent and Sable will regenerate them.
     */
    private static void rebasePlotVerticalCoordinates(
            CompoundTag plotTag,
            ServerLevel source,
            ServerLevel destination,
            int yOffsetSections,
            int yOffsetBlocks
    ) {
        CompoundTag chunks = plotTag.getCompound("chunks");
        for (String chunkKey : List.copyOf(chunks.getAllKeys())) {
            CompoundTag chunkTag = chunks.getCompound(chunkKey);
            CompoundTag sourceSections = chunkTag.getCompound("sections");
            CompoundTag destinationSections = new CompoundTag();

            for (String sourceIndexKey : sourceSections.getAllKeys()) {
                final int sourceIndex;
                try {
                    sourceIndex = Integer.parseInt(sourceIndexKey);
                } catch (NumberFormatException exception) {
                    throw new IllegalStateException("Invalid Sable plot section index: " + sourceIndexKey, exception);
                }

                int absoluteSectionY = source.getMinSection() + sourceIndex + yOffsetSections;
                int destinationIndex = absoluteSectionY - destination.getMinSection();
                if (destinationIndex < 0 || destinationIndex >= destination.getSectionsCount()) {
                    throw new IllegalStateException(
                            "Sable plot section " + sourceIndexKey + " maps to destination index " +
                                    destinationIndex + " (destination section count=" +
                                    destination.getSectionsCount() + ")"
                    );
                }

                destinationSections.put(
                        Integer.toString(destinationIndex),
                        sourceSections.getCompound(sourceIndexKey).copy()
                );
            }

            chunkTag.put("sections", destinationSections);

            // Heightmap packed length depends on the destination dimension's height. Let
            // ServerLevelPlot.load prime fresh heightmaps instead of loading stale source arrays.
            chunkTag.remove("heightmaps");
            chunkTag.putBoolean("isLightOn", false);

            if (yOffsetBlocks != 0) {
                // Block entities store x/y/z directly. Scheduled ticks store their BlockPos as
                // a packed long named "pos", so they must be shifted separately.
                shiftCoordinateList(chunkTag.getList("block_entities", Tag.TAG_COMPOUND), source, yOffsetBlocks);
                shiftScheduledTickPositions(chunkTag.getList("block_ticks", Tag.TAG_COMPOUND), yOffsetBlocks);
                shiftScheduledTickPositions(chunkTag.getList("fluid_ticks", Tag.TAG_COMPOUND), yOffsetBlocks);
            }

            chunks.put(chunkKey, chunkTag);
        }
        plotTag.put("chunks", chunks);
    }

    private static void shiftScheduledTickPositions(ListTag ticks, int yOffsetBlocks) {
        for (int i = 0; i < ticks.size(); i++) {
            Tag child = ticks.get(i);
            if (!(child instanceof CompoundTag tick)) {
                continue;
            }

            if (tick.contains("pos", Tag.TAG_LONG)) {
                long packedPosition = tick.getLong("pos");
                tick.putLong("pos", BlockPos.offset(packedPosition, 0, yOffsetBlocks, 0));
            } else if (isNumericTag(tick.get("x"))
                    && isNumericTag(tick.get("y"))
                    && isNumericTag(tick.get("z"))) {
                putNumeric(tick, "y", tick.getDouble("y") + yOffsetBlocks);
            }

            ticks.set(i, tick);
        }
    }

    private static void shiftCoordinateList(ListTag list, ServerLevel source, int yOffsetBlocks) {
        for (int i = 0; i < list.size(); i++) {
            Tag child = list.get(i);
            shiftPlotLocalCoordinateData(child, source, yOffsetBlocks);
            list.set(i, child);
        }
    }

    /**
     * Shifts only coordinate triplets that Sable identifies as belonging to its internal plot
     * grid. This avoids changing unrelated vectors such as velocities or forces in block-entity NBT.
     */
    private static void shiftPlotLocalCoordinateData(Tag current, ServerLevel source, int yOffsetBlocks) {
        if (current instanceof CompoundTag compound) {
            shiftNumericPosition(compound, source, "x", "y", "z", yOffsetBlocks);
            shiftNumericPosition(compound, source, "X", "Y", "Z", yOffsetBlocks);

            for (String key : List.copyOf(compound.getAllKeys())) {
                Tag child = compound.get(key);
                if (child instanceof CompoundTag || child instanceof ListTag) {
                    shiftPlotLocalCoordinateData(child, source, yOffsetBlocks);
                    compound.put(key, child);
                }
            }
            return;
        }

        if (!(current instanceof ListTag list)) {
            return;
        }

        if (list.size() == 3 && (list.getElementType() == Tag.TAG_DOUBLE || list.getElementType() == Tag.TAG_INT)) {
            Vector3d position = list.getElementType() == Tag.TAG_DOUBLE
                    ? new Vector3d(list.getDouble(0), list.getDouble(1), list.getDouble(2))
                    : new Vector3d(list.getInt(0), list.getInt(1), list.getInt(2));

            if (Sable.HELPER.isInPlotGrid(source, position)) {
                position.y += yOffsetBlocks;
                if (list.getElementType() == Tag.TAG_DOUBLE) {
                    list.set(1, DoubleTag.valueOf(position.y));
                } else {
                    list.set(1, IntTag.valueOf((int) position.y));
                }
            }
            return;
        }

        for (int i = 0; i < list.size(); i++) {
            Tag child = list.get(i);
            if (child instanceof CompoundTag || child instanceof ListTag) {
                shiftPlotLocalCoordinateData(child, source, yOffsetBlocks);
                list.set(i, child);
            }
        }
    }

    private static void shiftNumericPosition(
            CompoundTag tag,
            ServerLevel source,
            String xKey,
            String yKey,
            String zKey,
            int yOffsetBlocks
    ) {
        if (!isNumericTag(tag.get(xKey)) || !isNumericTag(tag.get(yKey)) || !isNumericTag(tag.get(zKey))) {
            return;
        }

        Vector3d position = new Vector3d(
                tag.getDouble(xKey),
                tag.getDouble(yKey),
                tag.getDouble(zKey)
        );
        if (!Sable.HELPER.isInPlotGrid(source, position)) {
            return;
        }

        putNumeric(tag, yKey, position.y + yOffsetBlocks);
    }

    private static boolean isNumericTag(Tag tag) {
        if (tag == null) {
            return false;
        }
        byte type = tag.getId();
        return type >= Tag.TAG_BYTE && type <= Tag.TAG_DOUBLE;
    }

    private static void putNumeric(CompoundTag tag, String key, double value) {
        Tag old = tag.get(key);
        if (old == null) {
            return;
        }
        switch (old.getId()) {
            case Tag.TAG_BYTE -> tag.putByte(key, (byte) value);
            case Tag.TAG_SHORT -> tag.putShort(key, (short) value);
            case Tag.TAG_INT -> tag.putInt(key, (int) value);
            case Tag.TAG_LONG -> tag.putLong(key, (long) value);
            case Tag.TAG_FLOAT -> tag.putFloat(key, (float) value);
            case Tag.TAG_DOUBLE -> tag.putDouble(key, value);
            default -> { }
        }
    }

    private static void rollbackDestinationCopies(
            ServerSubLevelContainer destinationContainer,
            List<ServerSubLevel> loaded,
            UUID currentlyLoading
    ) {
        if (currentlyLoading != null) {
            SubLevel partial = destinationContainer.getSubLevel(currentlyLoading);
            if (partial instanceof ServerSubLevel serverSubLevel && !serverSubLevel.isRemoved()) {
                destinationContainer.removeSubLevel(serverSubLevel, SubLevelRemovalReason.REMOVED);
            }
        }

        for (int i = loaded.size() - 1; i >= 0; i--) {
            ServerSubLevel subLevel = loaded.get(i);
            if (!subLevel.isRemoved()
                    && destinationContainer.getSubLevel(subLevel.getUniqueId()) == subLevel) {
                destinationContainer.removeSubLevel(subLevel, SubLevelRemovalReason.REMOVED);
            }
        }
    }

    /**
     * Finds all sub-levels connected by world-bound intersection or Sable block-entity actor
     * dependencies (ropes, springs, docking connectors, and similar actors).
     */
    private static List<ServerSubLevel> getConnectedSubLevels(ServerSubLevel root) {
        LinkedHashSet<ServerSubLevel> visited = new LinkedHashSet<>();
        Deque<ServerSubLevel> frontier = new ArrayDeque<>();
        frontier.add(root);

        while (!frontier.isEmpty()) {
            ServerSubLevel current = frontier.removeFirst();
            if (current == null || current.isRemoved() || !visited.add(current)) {
                continue;
            }

            Iterable<SubLevel> intersecting = Sable.HELPER.getAllIntersecting(
                    current.getLevel(),
                    new BoundingBox3d(current.boundingBox())
            );
            for (SubLevel neighbor : intersecting) {
                if (neighbor instanceof ServerSubLevel serverNeighbor
                        && !serverNeighbor.isRemoved()
                        && !visited.contains(serverNeighbor)) {
                    frontier.addLast(serverNeighbor);
                }
            }

            for (BlockEntitySubLevelActor actor : current.getPlot().getBlockEntityActors()) {
                Iterable<SubLevel> dependencies = actor.sable$getConnectionDependencies();
                if (dependencies == null) {
                    continue;
                }

                for (SubLevel dependency : dependencies) {
                    if (dependency instanceof ServerSubLevel serverDependency
                            && !serverDependency.isRemoved()
                            && !visited.contains(serverDependency)) {
                        frontier.addLast(serverDependency);
                    }
                }
            }
        }

        return new ArrayList<>(visited);
    }

    /**
     * Collects entities in both the transformed sub-level's world-space AABB and its underlying
     * plot-space AABB. Retained entities such as Create seats live in the latter coordinate space.
     */
    private static EntitySearchResult collectEntitiesForSubLevel(ServerLevel source, ServerSubLevel subLevel) {
        Map<UUID, Entity> entities = new LinkedHashMap<>();
        int worldMatches = 0;
        int plotMatches = 0;
        int retainedPlotEntityCount = 0;

        AABB worldBounds = subLevel.boundingBox().toMojang().inflate(1.0D);
        for (Entity candidate : source.getEntities(null, worldBounds)) {
            worldMatches++;
            entities.putIfAbsent(candidate.getUUID(), candidate);
        }

        var localBounds = subLevel.getPlot().getBoundingBox();
        if (localBounds != null
                && localBounds.minX() <= localBounds.maxX()
                && localBounds.minY() <= localBounds.maxY()
                && localBounds.minZ() <= localBounds.maxZ()) {
            // LevelPlot bounds are inclusive block coordinates. Add one to the maximum edges
            // when converting them to Minecraft's exclusive-maximum AABB representation.
            AABB plotSpaceBounds = new AABB(
                    localBounds.minX() - 1.0D,
                    localBounds.minY() - 1.0D,
                    localBounds.minZ() - 1.0D,
                    localBounds.maxX() + 2.0D,
                    localBounds.maxY() + 2.0D,
                    localBounds.maxZ() + 2.0D
            );

            for (Entity candidate : source.getEntities(null, plotSpaceBounds)) {
                plotMatches++;
                if (!EntitySubLevelUtil.shouldKick(candidate)) {
                    retainedPlotEntityCount++;
                }
                entities.putIfAbsent(candidate.getUUID(), candidate);
            }
        }

        return new EntitySearchResult(entities, worldMatches, plotMatches, retainedPlotEntityCount);
    }

    /**
     * Transfers every root entity and its complete passenger tree. Direct entity references are
     * retained in the result so sub-level entities at internal plot coordinates can be found and
     * reattached even when a normal world lookup is delayed.
     */
    private static Map<UUID, Entity> teleportEntityTrees(
            Set<Entity> roots,
            ServerLevel source,
            ServerLevel destination,
            Quaterniond rotation,
            Vector3d rootOldPosition,
            Vector3d rootNewPosition,
            int plotYOffsetBlocks
    ) {
        LinkedHashSet<Entity> allEntities = new LinkedHashSet<>(roots);
        Set<UUID> seen = new HashSet<>();
        for (Entity root : roots) {
            seen.add(root.getUUID());
        }

        Map<UUID, List<UUID>> vehiclePassengers = new LinkedHashMap<>();
        Set<UUID> passengerIds = new HashSet<>();
        Deque<Entity> frontier = new ArrayDeque<>(roots);

        while (!frontier.isEmpty()) {
            Entity vehicle = frontier.removeFirst();
            List<Entity> passengers = List.copyOf(vehicle.getPassengers());
            if (passengers.isEmpty()) {
                continue;
            }

            List<UUID> passengerUuids = new ArrayList<>(passengers.size());
            for (Entity passenger : passengers) {
                passengerUuids.add(passenger.getUUID());
                passengerIds.add(passenger.getUUID());
                allEntities.add(passenger);
                if (seen.add(passenger.getUUID())) {
                    frontier.addLast(passenger);
                }
            }
            vehiclePassengers.put(vehicle.getUUID(), passengerUuids);
        }

        Map<UUID, Entity> movedEntities = new LinkedHashMap<>();
        for (Entity entity : allEntities) {
            boolean wasPassenger = passengerIds.contains(entity.getUUID());
            try {
                teleportEntity(
                        entity,
                        wasPassenger,
                        source,
                        destination,
                        rotation,
                        rootOldPosition,
                        rootNewPosition,
                        plotYOffsetBlocks
                );
                if (entity.level() == destination && !entity.isRemoved()) {
                    movedEntities.put(entity.getUUID(), entity);
                } else {
                    CreateAstronauts.LOGGER.warn(
                            "SABLE ENTITY TRANSFER: Entity {} ({}) did not enter destination {}; actual level={}, removed={}",
                            entity.getUUID(),
                            entity.getType(),
                            destination.dimension().location(),
                            entity.level().dimension().location(),
                            entity.isRemoved()
                    );
                }
            } catch (Throwable throwable) {
                CreateAstronauts.LOGGER.error(
                        "SABLE ENTITY TRANSFER: Failed to move entity {} ({})",
                        entity.getUUID(),
                        entity.getType(),
                        throwable
                );
            }
        }

        // Rebuild passenger relationships only after all members have been moved.
        for (Map.Entry<UUID, List<UUID>> entry : vehiclePassengers.entrySet()) {
            Entity vehicle = movedEntities.get(entry.getKey());
            if (vehicle == null) {
                vehicle = destination.getEntity(entry.getKey());
            }
            if (vehicle == null || vehicle.isRemoved() || vehicle.level() != destination) {
                CreateAstronauts.LOGGER.warn(
                        "SABLE ENTITY TRANSFER: Vehicle {} could not be resolved after transfer",
                        entry.getKey()
                );
                continue;
            }

            for (UUID passengerId : entry.getValue()) {
                Entity passenger = movedEntities.get(passengerId);
                if (passenger == null) {
                    passenger = destination.getEntity(passengerId);
                }
                if (passenger == null || passenger.isRemoved() || passenger.level() != destination) {
                    CreateAstronauts.LOGGER.warn(
                            "SABLE ENTITY TRANSFER: Passenger {} for vehicle {} could not be resolved",
                            passengerId,
                            entry.getKey()
                    );
                    continue;
                }

                if (passenger.getVehicle() != vehicle) {
                    if (passenger.getVehicle() != null) {
                        passenger.stopRiding();
                    }
                    passenger.startRiding(vehicle, true);
                }
            }
        }

        return movedEntities;
    }

    private static void teleportEntity(
            Entity entity,
            boolean wasPassenger,
            ServerLevel source,
            ServerLevel destination,
            Quaterniond rotation,
            Vector3d rootOldPosition,
            Vector3d rootNewPosition,
            int plotYOffsetBlocks
    ) {
        Vec3 newPosition;
        if (!EntitySubLevelUtil.shouldKick(entity) && !wasPassenger) {
            // Retained entities (for example Create SeatEntity) stay in internal plot space,
            // but their Y coordinate must follow the plot rebase for shorter destination levels.
            newPosition = entity.trackingPosition().add(0.0D, plotYOffsetBlocks, 0.0D);
        } else {
            Vec3 projectedPosition = Sable.HELPER.projectOutOfSubLevel(source, entity.position());
            Vector3d transformed = new Vector3d(
                    projectedPosition.x,
                    projectedPosition.y,
                    projectedPosition.z
            ).sub(rootOldPosition);
            rotation.transform(transformed);
            transformed.add(rootNewPosition);
            newPosition = new Vec3(transformed.x, transformed.y, transformed.z);
        }

        entity.teleportTo(
                destination,
                newPosition.x,
                newPosition.y,
                newPosition.z,
                Set.of(),
                entity.getYRot(),
                entity.getXRot()
        );
    }

    /**
     * Applies the position-vector transform directly to serialized block-entity NBT before
     * Sable loads the destination plot.
     */
    private static void transformPlotBlockEntityData(
            CompoundTag plotTag,
            ServerLevel source,
            Vector3d oldPosition,
            Vector3d newPosition,
            Quaterniond rotation
    ) {
        CompoundTag chunks = plotTag.getCompound("chunks");
        for (String chunkKey : chunks.getAllKeys()) {
            CompoundTag chunkTag = chunks.getCompound(chunkKey);
            ListTag blockEntities = chunkTag.getList("block_entities", Tag.TAG_COMPOUND);

            for (int i = 0; i < blockEntities.size(); i++) {
                CompoundTag blockEntityTag = blockEntities.getCompound(i);
                transformBlockEntityNbtRecursive(
                        blockEntityTag,
                        source,
                        oldPosition,
                        newPosition,
                        rotation
                );
                blockEntities.set(i, blockEntityTag);
            }
            chunkTag.put("block_entities", blockEntities);
            chunks.put(chunkKey, chunkTag);
        }
        plotTag.put("chunks", chunks);
    }

    private static void transformBlockEntityNbtRecursive(
            Tag current,
            ServerLevel source,
            Vector3d oldPosition,
            Vector3d newPosition,
            Quaterniond rotation
    ) {
        if (current instanceof CompoundTag compoundTag) {
            // Copy the key names to avoid modifying a compound while iterating its live key set.
            for (String key : List.copyOf(compoundTag.getAllKeys())) {
                Tag child = compoundTag.get(key);
                if (child instanceof CompoundTag || child instanceof ListTag) {
                    transformBlockEntityNbtRecursive(child, source, oldPosition, newPosition, rotation);
                    compoundTag.put(key, child);
                }
            }
            return;
        }

        if (!(current instanceof ListTag listTag)) {
            return;
        }

        if (listTag.size() == 3 && listTag.getElementType() == Tag.TAG_DOUBLE) {
            Vector3d vector = new Vector3d(
                    listTag.getDouble(0),
                    listTag.getDouble(1),
                    listTag.getDouble(2)
            );

            // Coordinates inside Sable's internal plot grid must remain untouched.
            if (Sable.HELPER.isInPlotGrid(source, vector)) {
                return;
            }

            vector.sub(oldPosition);
            rotation.transform(vector);
            vector.add(newPosition);

            listTag.set(0, DoubleTag.valueOf(vector.x));
            listTag.set(1, DoubleTag.valueOf(vector.y));
            listTag.set(2, DoubleTag.valueOf(vector.z));
            return;
        }

        if (listTag.getElementType() == Tag.TAG_COMPOUND || listTag.getElementType() == Tag.TAG_LIST) {
            for (int i = 0; i < listTag.size(); i++) {
                Tag child = listTag.get(i);
                transformBlockEntityNbtRecursive(child, source, oldPosition, newPosition, rotation);
                listTag.set(i, child);
            }
        }
    }

    private static ServerSubLevel findSubLevel(Entity entity, ServerLevel source) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(source);
        if (container == null) {
            return null;
        }

        // First preference: active tracking or the sub-level containing the player's vehicle.
        SubLevelAccessResult tracked = getTrackingAssociation(entity, false);
        ServerSubLevel resolved = resolveNearbyTrackedSubLevel(tracked.subLevel(), container, entity, source);
        if (resolved != null) {
            return resolved;
        }

        // Last-tracking UUID is historical state, so accept it only if it is still nearby.
        SubLevelAccessResult lastTracked = getTrackingAssociation(entity, true);
        resolved = resolveNearbyTrackedSubLevel(lastTracked.subLevel(), container, entity, source);
        if (resolved != null) {
            return resolved;
        }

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

    private static SubLevelAccessResult getTrackingAssociation(Entity entity, boolean last) {
        try {
            dev.ryanhcode.sable.companion.SubLevelAccess access = last
                    ? SableCompanion.INSTANCE.getLastTrackingSubLevel(entity)
                    : SableCompanion.INSTANCE.getTrackingOrVehicleSubLevel(entity);
            return new SubLevelAccessResult(access);
        } catch (Throwable throwable) {
            CreateAstronauts.LOGGER.debug(
                    "Could not read Sable {}tracking association",
                    last ? "last-" : "active ",
                    throwable
            );
            return new SubLevelAccessResult(null);
        }
    }

    private static ServerSubLevel resolveNearbyTrackedSubLevel(
            dev.ryanhcode.sable.companion.SubLevelAccess tracked,
            ServerSubLevelContainer container,
            Entity entity,
            ServerLevel source
    ) {
        if (tracked == null) {
            return null;
        }

        SubLevel subLevel = container.getSubLevel(tracked.getUniqueId());
        if (!(subLevel instanceof ServerSubLevel candidate) || !isValidCandidate(candidate, source)) {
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

    private static boolean isWithinRigRange(ServerSubLevel rig, Entity entity) {
        return rig != null
                && !rig.isRemoved()
                && distanceSquaredToRig(rig, entity) <= RIG_SEARCH_RANGE_SQUARED;
    }

    private static double distanceSquaredToRig(ServerSubLevel rig, Entity entity) {
        BoundingBox3dc rigBounds = rig.boundingBox();
        AABB entityBounds = entity.getBoundingBox();

        double dx = intervalGap(entityBounds.minX, entityBounds.maxX, rigBounds.minX(), rigBounds.maxX());
        double dy = intervalGap(entityBounds.minY, entityBounds.maxY, rigBounds.minY(), rigBounds.maxY());
        double dz = intervalGap(entityBounds.minZ, entityBounds.maxZ, rigBounds.minZ(), rigBounds.maxZ());
        return dx * dx + dy * dy + dz * dz;
    }

    private static double intervalGap(double firstMin, double firstMax, double secondMin, double secondMax) {
        if (firstMax < secondMin) {
            return secondMin - firstMax;
        }
        if (secondMax < firstMin) {
            return firstMin - secondMax;
        }
        return 0.0D;
    }

    private record EntitySearchResult(
            Map<UUID, Entity> entities,
            int worldMatches,
            int plotMatches,
            int retainedPlotEntityCount
    ) {
    }

    private record WarpResult(
            boolean success,
            int movedSubLevels,
            int plotYOffsetBlocks,
            Map<UUID, Entity> movedEntities
    ) {
        private static WarpResult failure() {
            return new WarpResult(false, 0, 0, Map.of());
        }
    }

    private record SubLevelAccessResult(dev.ryanhcode.sable.companion.SubLevelAccess subLevel) {
    }

    private SableTransfer() {
    }
}
