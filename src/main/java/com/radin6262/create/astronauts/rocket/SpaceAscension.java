package com.radin6262.create.astronauts.rocket;

import com.radin6262.create.astronauts.Config;
import com.radin6262.create.astronauts.CreateAstronauts;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Handles ascent into deep space, planetary arrival, and returning to the takeoff location.
 *
 * Automatic ascent requires both:
 *  - the player is at or above Config.ASCENSION_Y; and
 *  - the player has been moving upward for several consecutive server ticks.
 *
 * This prevents a Moon arrival at a high Y coordinate from immediately launching the player
 * back into Deep Space merely because the Moon landing altitude is above the launch threshold.
 *
 * When a nearby Sable rig exists, the rig and player are moved together. The coordinates passed
 * to SableTransfer are destination rig-origin coordinates. SableTransfer itself is responsible
 * for translating internal plot section indices when dimensions have different build heights;
 * this class must not apply an additional plot-Y offset.
 *
 * Only load/call SableTransfer when Sable is present.
 */
@EventBusSubscriber(modid = CreateAstronauts.MODID)
public final class SpaceAscension {

    /** Fixed destination rig-origin Y used for planetary arrivals and returns to Earth. */
    public static final double PLANET_LANDING_Y = 1000.0D;

    /** Return to Earth at exactly the same destination rig-origin altitude as other arrivals. */
    public static final double RETURN_Y = PLANET_LANDING_Y;

    /** Prevents immediate re-ascending after arriving in a non-space dimension. */
    public static final int ASCEND_LOCK_TICKS = 400;

    /** Delay before retrying a failed rig transfer, preventing one failed warp per tick. */
    private static final int TRANSFER_RETRY_TICKS = 20;

    /** Extra distance below a world's minimum build height before void rescue is triggered. */
    private static final double VOID_RESCUE_MARGIN = 16.0D;

    /** Minimum upward player/rig movement per tick counted as genuine ascent. */
    private static final double ASCENSION_RISE_EPSILON = 0.025D;

    /** Number of consecutive upward-moving ticks required before launching. */
    private static final int ASCENSION_CONFIRM_TICKS = 4;

    private static final String TAG_X = "createastronauts:takeoff_x";
    private static final String TAG_Y = "createastronauts:takeoff_y";
    private static final String TAG_Z = "createastronauts:takeoff_z";
    private static final String TAG_LOCK = "createastronauts:ascend_lock";
    private static final String TAG_TRANSFER_RETRY = "createastronauts:transfer_retry";
    private static final String TAG_LAST_ASCENSION_Y = "createastronauts:last_ascension_y";
    private static final String TAG_ASCENSION_RISING_TICKS = "createastronauts:ascension_rising_ticks";

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        ServerLevel level = player.serverLevel();

        // Planetary arrival and the normal return-to-Earth route only run in Deep Space.
        if (level.dimension().equals(DeepSpace.DEEP_SPACE)) {
            checkArrival(player, level);
            return;
        }

        // Only the Overworld, Moon, and Space dimensions are valid launch locations.
        if (!isLaunchDimension(level)) {
            resetAscentTracking(player, player.getY());
            return;
        }

        CompoundTag data = player.getPersistentData();
        double currentY = player.getY();
        double previousY;

        // Establish a baseline after login or first entering this code. Do not interpret an
        // unknown previous position as upward motion.
        if (!data.contains(TAG_LAST_ASCENSION_Y)) {
            data.putDouble(TAG_LAST_ASCENSION_Y, currentY);
            data.putInt(TAG_ASCENSION_RISING_TICKS, 0);
            return;
        }

        previousY = data.getDouble(TAG_LAST_ASCENSION_Y);
        // Update every tick, including while locked or below the threshold. This avoids a large
        // stale position delta when the lock expires or the player crosses the threshold.
        data.putDouble(TAG_LAST_ASCENSION_Y, currentY);

        // Arrival locks suppress ascent detection and clear any movement accumulated before or
        // during the dimension transfer.
        if (data.getLong(TAG_LOCK) > level.getGameTime()) {
            data.putInt(TAG_ASCENSION_RISING_TICKS, 0);
            return;
        }

        if (isTransferRetryActive(player, level)) {
            data.putInt(TAG_ASCENSION_RISING_TICKS, 0);
            return;
        }

        double ascentThreshold = Config.ASCENSION_Y.get();
        if (currentY < ascentThreshold) {
            data.putInt(TAG_ASCENSION_RISING_TICKS, 0);
            return;
        }

        // Being above the threshold is not sufficient. The player (or the Sable rig carrying
        // them) must actually be travelling upward for several consecutive ticks.
        double riseThisTick = currentY - previousY;
        if (riseThisTick >= ASCENSION_RISE_EPSILON) {
            int risingTicks = data.getInt(TAG_ASCENSION_RISING_TICKS) + 1;
            data.putInt(TAG_ASCENSION_RISING_TICKS, risingTicks);
            if (risingTicks < ASCENSION_CONFIRM_TICKS) {
                return;
            }
        } else {
            data.putInt(TAG_ASCENSION_RISING_TICKS, 0);
            return;
        }

        ServerLevel deep = player.server.getLevel(DeepSpace.DEEP_SPACE);
        if (deep == null) {
            CreateAstronauts.LOGGER.error(
                    "Deep-space dimension {} is not loaded",
                    DeepSpace.DEEP_SPACE.location()
            );
            data.putInt(TAG_ASCENSION_RISING_TICKS, 0);
            return;
        }

        // Save the original Overworld location once; later ascents must not overwrite it.
        if (level.dimension().equals(Level.OVERWORLD)) {
            rememberTakeoff(player, level);
        }

        CreateAstronauts.LOGGER.info(
                "SPACE ASCENSION: confirmed upward travel in {} at Y={} (threshold={}, riseTicks={})",
                level.dimension().location(),
                currentY,
                ascentThreshold,
                data.getInt(TAG_ASCENSION_RISING_TICKS)
        );

        BlockPos entry = deepSpaceArrival(level, player);
        boolean transferred = moveWithRig(
                player,
                deep,
                entry.getX() + 0.5D,
                entry.getY() + 1.0D,
                entry.getZ() + 0.5D
        );

        if (transferred) {
            player.displayClientMessage(Component.translatable("createastronauts.space.ascended"), false);
        }
    }

    private static boolean isLaunchDimension(ServerLevel level) {
        return level.dimension().equals(Level.OVERWORLD)
                || level.dimension().equals(SpaceLevel.MOON)
                || level.dimension().equals(SpaceLevel.SPACE);
    }

    /** Selects the deep-space entry point associated with the world the player left. */
    private static BlockPos deepSpaceArrival(ServerLevel level, ServerPlayer player) {
        if (level.dimension().equals(SpaceLevel.MOON)) {
            return DeepSpace.arrivalPoint(Planet.MOON);
        }

        if (level.dimension().equals(SpaceLevel.SPACE)) {
            Planet source = Planet.byId(Planet.sourceIdAt(level, player.blockPosition()));
            if (source != null) {
                return DeepSpace.arrivalPoint(source);
            }
        }

        return DeepSpace.ENTRY;
    }

    private static void checkArrival(ServerPlayer player, ServerLevel level) {
        // Defensive validation: never run arrival logic against a stale level reference or a
        // player who has already changed dimensions during another transfer.
        if (player.serverLevel() != level || !level.dimension().equals(DeepSpace.DEEP_SPACE)) {
            return;
        }

        if (isTransferRetryActive(player, level)) {
            return;
        }

        // DeepSpace defines bodies as cube hitboxes and exposes hitsBody() for the exact
        // collision test. Use that shared implementation instead of a separate distance check.
        if (DeepSpace.hitsBody(player, DeepSpace.earthCenter(), DeepSpace.EARTH_RADIUS)) {
            returnHome(player);
            return;
        }

        for (Planet planet : Planet.values()) {
            BlockPos center = DeepSpace.planetCenter(planet);
            if (!DeepSpace.hitsBody(player, center, DeepSpace.planetRadius(planet))) {
                continue;
            }

            boolean landed = planet == Planet.MOON
                    ? landOnMoon(player)
                    : landOnPlanetPad(player, planet);

            if (landed) {
                player.displayClientMessage(
                        Component.translatable("createastronauts.space.planet_arrived", planet.displayName()),
                        false
                );
            }
            return;
        }
    }

    /** Lands on the Moon at the takeoff X/Z, or at the Moon spawn if no takeoff was saved. */
    private static boolean landOnMoon(ServerPlayer player) {
        ServerLevel moon = player.server.getLevel(SpaceLevel.MOON);
        if (moon == null) {
            return false;
        }

        Spot spot = takeoff(player);
        double x;
        double z;
        if (spot == null) {
            BlockPos spawn = moon.getSharedSpawnPos();
            x = spawn.getX() + 0.5D;
            z = spawn.getZ() + 0.5D;
        } else {
            x = spot.x();
            z = spot.z();
        }

        return moveWithRig(player, moon, x, PLANET_LANDING_Y, z);
    }

    /** Other planets use their landing pads in the Space dimension. */
    private static boolean landOnPlanetPad(ServerPlayer player, Planet planet) {
        ServerLevel space = player.server.getLevel(SpaceLevel.SPACE);
        if (space == null) {
            return false;
        }

        BlockPos pad = SpaceLevel.landingPadFor(planet);

        // Keep the planet's configured X/Z landing location, but place the landing platform
        // directly beneath the fixed Y=1000 arrival position. buildPad() places its blocks one
        // block below the supplied anchor, so the platform surface is at Y=999.
        BlockPos landingAnchor = new BlockPos(
                pad.getX(),
                Mth.floor(PLANET_LANDING_Y),
                pad.getZ()
        );
        buildPad(space, landingAnchor);

        return moveWithRig(
                player,
                space,
                pad.getX() + 0.5D,
                PLANET_LANDING_Y,
                pad.getZ() + 0.5D
        );
    }

    /**
     * True only after the player has fallen below the world's minimum build height by a safety
     * margin. A player standing at or just below Y=0 is not automatically considered in the void.
     */
    public static boolean isBelowVoidRescueThreshold(ServerPlayer player) {
        if (player == null) {
            return false;
        }

        ServerLevel level = player.serverLevel();
        double threshold = level.getMinBuildHeight() - VOID_RESCUE_MARGIN;
        return player.getY() < threshold;
    }

    /**
     * Returns the player (and a nearby Sable rig, when present) to the original takeoff spot.
     * This is permitted from Deep Space for normal Earth arrival, or from Moon/Space only for a
     * genuine fall below that dimension's build-height safety threshold.
     */
    public static void returnHome(ServerPlayer player) {
        if (player == null) {
            return;
        }

        ServerLevel currentLevel = player.serverLevel();
        boolean inDeepSpace = currentLevel.dimension().equals(DeepSpace.DEEP_SPACE);
        boolean validVoidRescueDimension = currentLevel.dimension().equals(SpaceLevel.MOON)
                || currentLevel.dimension().equals(SpaceLevel.SPACE);
        boolean genuineVoidFall = validVoidRescueDimension && isBelowVoidRescueThreshold(player);

        if (!inDeepSpace && !genuineVoidFall) {
            CreateAstronauts.LOGGER.error(
                    "Blocked returnHome() outside Deep Space without a genuine void fall: " +
                            "dimension={}, position={}, voidThreshold={}. Caller stack:",
                    currentLevel.dimension().location(),
                    player.position(),
                    currentLevel.getMinBuildHeight() - VOID_RESCUE_MARGIN,
                    new IllegalStateException("Unexpected returnHome caller")
            );
            return;
        }

        ServerLevel overworld = player.server.overworld();
        Spot spot = takeoff(player);

        double x;
        double z;
        if (spot == null) {
            BlockPos spawn = overworld.getSharedSpawnPos();
            x = spawn.getX() + 0.5D;
            z = spawn.getZ() + 0.5D;
        } else {
            x = spot.x();
            z = spot.z();
        }

        // SableTransfer treats this as the destination rig origin. Use the same Y as planetary
        // arrivals; do not apply the internal plot-section rebase here.
        if (moveWithRig(player, overworld, x, RETURN_Y, z)) {
            player.displayClientMessage(Component.translatable("createastronauts.space.returned"), false);
        }
    }

    /** Saves the original Overworld takeoff position once per player. */
    private static void rememberTakeoff(ServerPlayer player, ServerLevel level) {
        CompoundTag tag = player.getPersistentData();
        if (tag.contains(TAG_X)) {
            return;
        }

        int ground = level.getHeight(
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(player.getX()),
                Mth.floor(player.getZ())
        );

        tag.putDouble(TAG_X, player.getX());
        tag.putDouble(TAG_Y, ground);
        tag.putDouble(TAG_Z, player.getZ());
    }

    /**
     * Moves the player and, when one is actually nearby, the Sable rig they are using.
     * A failed rig warp is not followed by a player-only teleport.
     *
     * The supplied x/y/z are the exact destination origin requested from SableTransfer. The
     * transfer implementation alone handles internal plot-coordinate rebasing for build-height
     * compatibility, keeping that implementation detail out of arrival/ascension logic.
     */
    public static boolean moveWithRig(ServerPlayer player, ServerLevel target, double x, double y, double z) {
        if (player == null || target == null) {
            return false;
        }

        Entity vehicleBeforeWarp = player.getVehicle();
        if (vehicleBeforeWarp != null) {
            CreateAstronauts.LOGGER.info(
                    "SABLE VEHICLE BEFORE: UUID={}, Type={}, Class={}, EntityID={}, Dimension={}",
                    vehicleBeforeWarp.getUUID(),
                    vehicleBeforeWarp.getType(),
                    vehicleBeforeWarp.getClass().getName(),
                    vehicleBeforeWarp.getId(),
                    vehicleBeforeWarp.level().dimension().location()
            );
        }

        if (ModList.get().isLoaded("sable") && SableTransfer.hasRig(player)) {
            if (!SableTransfer.warpRig(player, target, x, y, z)) {
                scheduleTransferRetry(player);
                player.displayClientMessage(
                        Component.translatable("createastronauts.space.warp_failed"),
                        false
                );
                return false;
            }
        } else {
            // No nearby Sable rig exists: moving the player alone is intentional.
            teleport(player, target, x, y, z);
        }

        clearTransferRetry(player);
        resetAscentTracking(player, player.getY());

        // Apply the lock using the destination world's game time, not the source world's time.
        // It prevents high-altitude arrivals from immediately triggering another ascent.
        if (!target.dimension().equals(DeepSpace.DEEP_SPACE)) {
            lockSky(player, target);
        }

        return true;
    }

    /** Ordinary dimension travel for the no-nearby-rig case. */
    private static void teleport(ServerPlayer player, ServerLevel target, double x, double y, double z) {
        Entity vehicle = player.getVehicle();
        player.stopRiding();
        player.teleportTo(target, x, y, z, player.getYRot(), player.getXRot());

        if (vehicle != null) {
            DimensionTransition transition = new DimensionTransition(
                    target,
                    new Vec3(x, y, z),
                    Vec3.ZERO,
                    player.getYRot(),
                    player.getXRot(),
                    DimensionTransition.DO_NOTHING
            );
            Entity movedVehicle = vehicle.changeDimension(transition);
            if (movedVehicle != null) {
                movedVehicle.moveTo(x, y, z, player.getYRot(), player.getXRot());
                player.startRiding(movedVehicle, true);
            }
        }
    }

    private static void lockSky(ServerPlayer player, ServerLevel destination) {
        player.getPersistentData().putLong(
                TAG_LOCK,
                destination.getGameTime() + ASCEND_LOCK_TICKS
        );
    }

    private static boolean isTransferRetryActive(ServerPlayer player, ServerLevel level) {
        return player.getPersistentData().getLong(TAG_TRANSFER_RETRY) > level.getGameTime();
    }

    private static void scheduleTransferRetry(ServerPlayer player) {
        ServerLevel currentLevel = player.serverLevel();
        player.getPersistentData().putLong(
                TAG_TRANSFER_RETRY,
                currentLevel.getGameTime() + TRANSFER_RETRY_TICKS
        );
    }

    private static void clearTransferRetry(ServerPlayer player) {
        player.getPersistentData().remove(TAG_TRANSFER_RETRY);
    }

    private static void resetAscentTracking(ServerPlayer player, double currentY) {
        CompoundTag data = player.getPersistentData();
        data.putDouble(TAG_LAST_ASCENSION_Y, currentY);
        data.putInt(TAG_ASCENSION_RISING_TICKS, 0);
    }

    private static Spot takeoff(ServerPlayer player) {
        CompoundTag tag = player.getPersistentData();
        if (!tag.contains(TAG_X)) {
            return null;
        }
        return new Spot(
                tag.getDouble(TAG_X),
                tag.getDouble(TAG_Y),
                tag.getDouble(TAG_Z)
        );
    }

    /** Builds a small stone platform at a planetary landing pad. */
    private static void buildPad(ServerLevel level, BlockPos pad) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setBlockAndUpdate(
                        pad.offset(dx, -1, dz),
                        Blocks.STONE.defaultBlockState()
                );
            }
        }
    }

    private record Spot(double x, double y, double z) {
    }

    private SpaceAscension() {
    }
}
