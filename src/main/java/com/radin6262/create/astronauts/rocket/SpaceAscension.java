package com.radin6262.create.astronauts.rocket;

import com.radin6262.create.astronauts.Config;
import com.radin6262.create.astronauts.CreateAstronauts;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
 * When a nearby Sable rig exists, the rig and player are moved together. If a rig exists but
 * its warp fails, the player is deliberately not teleported away from it.
 */
@EventBusSubscriber(modid = CreateAstronauts.MODID)
public final class SpaceAscension {

    /** Height above the terrain used as the initial planetary arrival height. */
    public static final int RETURN_HEIGHT = 80;

    /** Height at which a return trip arrives above the original takeoff position. */
    public static final double RETURN_Y = 800.0D;

    /** Prevents immediate re-ascending after arriving in a non-space dimension. */
    public static final int ASCEND_LOCK_TICKS = 400;

    /** Delay before retrying a failed rig transfer, preventing one failed warp per tick. */
    private static final int TRANSFER_RETRY_TICKS = 20;

    private static final String TAG_X = "createastronauts:takeoff_x";
    private static final String TAG_Y = "createastronauts:takeoff_y";
    private static final String TAG_Z = "createastronauts:takeoff_z";
    private static final String TAG_LOCK = "createastronauts:ascend_lock";
    private static final String TAG_TRANSFER_RETRY = "createastronauts:transfer_retry";

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        ServerLevel level = player.serverLevel();

        if (level.dimension().equals(DeepSpace.DEEP_SPACE)) {
            checkArrival(player, level);
            return;
        }

        if (player.getY() < Config.ASCENSION_Y.get()) {
            return;
        }

        CompoundTag data = player.getPersistentData();
        if (data.getLong(TAG_LOCK) > level.getGameTime()) {
            return;
        }
        if (isTransferRetryActive(player, level)) {
            return;
        }

        ServerLevel deep = player.server.getLevel(DeepSpace.DEEP_SPACE);
        if (deep == null) {
            return;
        }

        // Save the original Overworld location once; later ascents must not overwrite it.
        if (level.dimension().equals(Level.OVERWORLD)) {
            rememberTakeoff(player, level);
        }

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
        if (isTransferRetryActive(player, level)) {
            return;
        }

        if (player.position().distanceTo(centerOf(DeepSpace.earthCenter()))
                <= DeepSpace.EARTH_RADIUS + DeepSpace.LANDING_GAP) {
            returnHome(player);
            return;
        }

        for (Planet planet : Planet.values()) {
            BlockPos center = DeepSpace.planetCenter(planet);
            if (player.position().distanceTo(centerOf(center))
                    > DeepSpace.planetRadius(planet) + DeepSpace.LANDING_GAP) {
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

    private static Vec3 centerOf(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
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

        return moveWithRig(player, moon, x, arrivalY(moon, x, z), z);
    }

    /** Other planets use their landing pads in the space dimension. */
    private static boolean landOnPlanetPad(ServerPlayer player, Planet planet) {
        ServerLevel space = player.server.getLevel(SpaceLevel.SPACE);
        if (space == null) {
            return false;
        }

        BlockPos pad = SpaceLevel.landingPadFor(planet);
        buildPad(space, pad);
        return moveWithRig(
                player,
                space,
                pad.getX() + 0.5D,
                pad.getY() + 1.0D,
                pad.getZ() + 0.5D
        );
    }

    /** Returns the player (and a nearby Sable rig, when present) to the original takeoff spot. */
    public static void returnHome(ServerPlayer player) {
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

        // The rig's new origin is placed high above the takeoff spot so it can descend safely.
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

    /** Computes a safe arrival height above the terrain and below the configured sky threshold. */
    private static double arrivalY(ServerLevel level, double x, double z) {
        int ground = level.getHeight(
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(x),
                Mth.floor(z)
        );
        double requestedY = ground + RETURN_HEIGHT;
        double highestAllowed = Config.ASCENSION_Y.get() - 40.0D;
        return Math.max(ground + 2.0D, Math.min(requestedY, highestAllowed));
    }

    /**
     * Moves the player and, when one is actually nearby, the Sable rig they are using.
     *
     * Important: a failed rig warp is not followed by a player-only teleport. If no rig is
     * nearby, ordinary player travel is used as before.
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

        // Apply the lock using the destination world's game time, not the source world's time.
        // It prevents an arrival at a high Y from immediately triggering another ascent.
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
