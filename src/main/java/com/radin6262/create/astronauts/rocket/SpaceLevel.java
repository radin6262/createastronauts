package com.radin6262.create.astronauts.rocket;

import com.radin6262.create.astronauts.CreateAstronauts;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

public final class SpaceLevel {
    public static final ResourceKey<Level> SPACE = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(CreateAstronauts.MODID, "space"));

    /** The Moon. You fly here from deep space. */
    public static final ResourceKey<Level> MOON = ResourceKey.create(Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(CreateAstronauts.MODID, "moon"));

    /** Where a rocket puts down when it arrives in space. */
    public static final BlockPos LANDING_PAD = new BlockPos(0, 100, 0);

    /** Each planet has its own landing spot in the space dimension. */
    public static BlockPos landingPadFor(Planet planet) {
        return LANDING_PAD.offset(planet.ordinal() * 400, 0, 0);
    }

    private SpaceLevel() {
    }
}
