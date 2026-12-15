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
 * Moves a player (and the contraption they ride) into deep space when they fly
 * high enough. In deep space they steer to a planet model to land on it.
 * The spot where the flight started on Earth is kept, so the Moon landing and
 * the flight home use the same X and Z.
 */
@EventBusSubscriber(modid = CreateAstronauts.MODID)
public final class SpaceAscension {
    /** How high above the target spot a rig comes in. It then falls down. */
    public static final int RETURN_HEIGHT = 80;

    /** The height a rig comes back to the takeoff spot at. */
    public static final double RETURN_Y = 800.0D;

    /** How long the sky check waits after a warp, in ticks. It stops the warp loop. */
    public static final int ASCEND_LOCK_TICKS = 400;

    private static final String TAG_X = "createastronauts:takeoff_x";
    private static final String TAG_Y = "createastronauts:takeoff_y";
    private static final String TAG_Z = "createastronauts:takeoff_z";
    private static final String TAG_LOCK = "createastronauts:ascend_lock";

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = (ServerLevel) player.level();

        if (level.dimension().equals(DeepSpace.DEEP_SPACE)) {
            checkArrival(player, level);
            return;
        }
        if (player.getY() < Config.ASCENSION_Y.get()) {
            return;
        }
        // A rig that just came back comes in high and falls. Do not send it up again.
        if (player.getPersistentData().getLong(TAG_LOCK) > level.getGameTime()) {
            return;
        }

        ServerLevel deep = player.server.getLevel(DeepSpace.DEEP_SPACE);
        if (deep == null) {
            return;
        }
        // Keep the Earth spot as the start of the flight. Only the Earth sets it.
        if (level.dimension().equals(Level.OVERWORLD)) {
            rememberTakeoff(player, level);
        }
        BlockPos entry = deepSpaceArrival(level, player);
        moveWithRig(player, deep, entry.getX() + 0.5D, entry.getY() + 1.0D, entry.getZ() + 0.5D);
        player.displayClientMessage(Component.translatable("createastronauts.space.ascended"), false);
    }

    /** The spot in deep space near the planet the rig left. */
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
            if (planet == Planet.MOON) {
                landOnMoon(player);
            } else {
                landOnPlanetPad(player, planet);
            }
            player.displayClientMessage(Component.translatable("createastronauts.space.planet_arrived",
                    planet.displayName()), false);
            return;
        }
    }

    private static Vec3 centerOf(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D);
    }

    /** Lands on the Moon at the same X and Z as the takeoff spot on Earth. */
    private static void landOnMoon(ServerPlayer player) {
        ServerLevel moon = player.server.getLevel(SpaceLevel.MOON);
        if (moon == null) {
            return;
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
        lockSky(player);
        moveWithRig(player, moon, x, arrivalY(moon, x, z), z);
    }

    /** The other planets still use their landing pad in the space dimension. */
    private static void landOnPlanetPad(ServerPlayer player, Planet planet) {
        ServerLevel space = player.server.getLevel(SpaceLevel.SPACE);
        if (space == null) {
            return;
        }
        BlockPos pad = SpaceLevel.landingPadFor(planet);
        buildPad(space, pad);
        moveWithRig(player, space, pad.getX() + 0.5D, pad.getY() + 1.0D, pad.getZ() + 0.5D);
    }

    /** Brings the player and the rig back to the Earth takeoff spot. */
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
        // Always come back high above the takeoff spot.
        double y = RETURN_Y;
        lockSky(player);

        if (ModList.get().isLoaded("sable")) {
            if (SableTransfer.warpRig(player, overworld, x, y, z)) {
                player.displayClientMessage(Component.translatable("createastronauts.space.returned"), false);
                return;
            }
            if (SableTransfer.hasRig(player)) {
                // The contraption stays behind, so tell the player.
                player.displayClientMessage(Component.translatable("createastronauts.space.warp_failed"), false);
            }
        }
        teleport(player, overworld, x, y, z);
        player.displayClientMessage(Component.translatable("createastronauts.space.returned"), false);
    }

    /**
     * Saves the Earth spot where the flight started. Only the first flight sets it,
     * so a later pass above the line never moves the spot up into the sky.
     */
    private static void rememberTakeoff(ServerPlayer player, ServerLevel level) {
        CompoundTag tag = player.getPersistentData();
        if (tag.contains(TAG_X)) {
            return;
        }
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                Mth.floor(player.getX()), Mth.floor(player.getZ()));
        tag.putDouble(TAG_X, player.getX());
        tag.putDouble(TAG_Y, ground);
        tag.putDouble(TAG_Z, player.getZ());
    }

    /** How high a rig comes in above the ground of a level. Always below the sky line. */
    private static double arrivalY(ServerLevel level, double x, double z) {
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(x), Mth.floor(z));
        double y = ground + RETURN_HEIGHT;
        double highest = Config.ASCENSION_Y.get() - 40;
        return Math.max(ground + 2, Math.min(y, highest));
    }

    /** Stops the sky check for a short time, so a rig that comes back can land. */
    private static void lockSky(ServerPlayer player) {
        player.getPersistentData().putLong(TAG_LOCK, player.level().getGameTime() + ASCEND_LOCK_TICKS);
    }

    private static Spot takeoff(ServerPlayer player) {
        CompoundTag tag = player.getPersistentData();
        if (!tag.contains(TAG_X)) {
            return null;
        }
        return new Spot(tag.getDouble(TAG_X), tag.getDouble(TAG_Y), tag.getDouble(TAG_Z));
    }

    /** A small stone platform so the player does not fall into the void. */
    private static void buildPad(ServerLevel level, BlockPos pad) {
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                level.setBlockAndUpdate(pad.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
            }
        }
    }

    /**
     * Moves the player and the Sable contraption to a spot in another dimension.
     * When Sable is absent, or the player is not on a contraption, only the player moves.
     */
    public static void moveWithRig(ServerPlayer player, ServerLevel target, double x, double y, double z) {
        if (ModList.get().isLoaded("sable")) {
            if (SableTransfer.warpRig(player, target, x, y, z)) {
                return;
            }
            if (SableTransfer.hasRig(player)) {
                player.displayClientMessage(Component.translatable("createastronauts.space.warp_failed"), false);
            }
        }
        teleport(player, target, x, y, z);
    }

    private static void teleport(ServerPlayer player, ServerLevel target, double x, double y, double z) {
        Entity vehicle = player.getVehicle();
        player.stopRiding();
        player.teleportTo(target, x, y, z, player.getYRot(), player.getXRot());
        if (vehicle != null) {
            // Move the contraption with the player when the game can do it.
            DimensionTransition move = new DimensionTransition(target, new Vec3(x, y, z), Vec3.ZERO,
                    player.getYRot(), player.getXRot(), DimensionTransition.DO_NOTHING);
            Entity moved = vehicle.changeDimension(move);
            if (moved != null) {
                moved.moveTo(x, y, z, player.getYRot(), player.getXRot());
                player.startRiding(moved, true);
            }
        }
    }

    private record Spot(double x, double y, double z) {
    }

    private SpaceAscension() {
    }
}
