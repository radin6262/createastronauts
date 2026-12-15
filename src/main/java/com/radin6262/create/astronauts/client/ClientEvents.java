package com.radin6262.create.astronauts.client;

import com.radin6262.create.astronauts.CreateAstronauts;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;

/** Client setup of the sky of deep space. */
@EventBusSubscriber(modid = CreateAstronauts.MODID, value = Dist.CLIENT)
public final class ClientEvents {
    @SubscribeEvent
    public static void registerSky(RegisterDimensionSpecialEffectsEvent event) {
        event.register(ResourceLocation.fromNamespaceAndPath(CreateAstronauts.MODID, "deep_space"),
                new DeepSpaceEffects());
    }

    private ClientEvents() {
    }
}
