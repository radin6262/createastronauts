package com.radin6262.create.astronauts.rocket;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * Decides which fluids a rocket thruster can burn. Any fluid in the
 * createastronauts:rocket_fuels tag counts. So do fluids whose name says they
 * are a fuel, such as Mekanism hydrogen.
 */
public final class ModFuels {
    public static final TagKey<Fluid> ROCKET_FUELS = FluidTags.create(
            ResourceLocation.fromNamespaceAndPath("createastronauts", "rocket_fuels"));

    public static boolean isFuel(FluidStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Fluid fluid = stack.getFluid();
        if (fluid.is(ROCKET_FUELS)) {
            return true;
        }
        ResourceLocation id = BuiltInRegistries.FLUID.getKey(fluid);
        String path = id == null ? "" : id.getPath().toLowerCase();
        return path.contains("hydrogen") || path.contains("fuel") || path.contains("kerosene")
                || path.contains("biofuel") || path.contains("ethanol") || path.contains("lava");
    }

    private ModFuels() {
    }
}
