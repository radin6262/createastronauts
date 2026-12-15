package com.radin6262.create.astronauts;

import com.radin6262.create.astronauts.client.NavigationComputerScreen;
import com.radin6262.create.astronauts.client.SiliconMachineScreen;
import com.radin6262.create.astronauts.menu.ModMenus;

import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = CreateAstronauts.MODID, dist = Dist.CLIENT)
@EventBusSubscriber(modid = CreateAstronauts.MODID, value = Dist.CLIENT)
public class CreateAstronautsClient {
    public CreateAstronautsClient(ModContainer container) {
        // Lets NeoForge build a config screen for this mod's config
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    @SubscribeEvent
    static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(ModMenus.NAVIGATION_COMPUTER.get(), NavigationComputerScreen::new);
        event.register(ModMenus.SILICON_MACHINE.get(), SiliconMachineScreen::new);
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        CreateAstronauts.LOGGER.info("{} loaded for {}", CreateAstronauts.MODID, Minecraft.getInstance().getUser().getName());
        // Ponders come from the Ponder library that ships inside Create.
        if (ModList.get().isLoaded("ponder")) {
            com.radin6262.create.astronauts.client.ponder.AstronautsPonderRegistration.register();
        }
    }
}
