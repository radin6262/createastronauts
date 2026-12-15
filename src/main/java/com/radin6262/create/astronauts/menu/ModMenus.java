package com.radin6262.create.astronauts.menu;

import com.radin6262.create.astronauts.CreateAstronauts;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, CreateAstronauts.MODID);

    public static final DeferredHolder<MenuType<?>, MenuType<NavigationComputerMenu>> NAVIGATION_COMPUTER =
            MENUS.register("navigation_computer", () -> IMenuTypeExtension.create(
                    (id, inventory, buffer) -> new NavigationComputerMenu(id, inventory, buffer.readBlockPos())));

    public static final DeferredHolder<MenuType<?>, MenuType<SiliconMachineMenu>> SILICON_MACHINE =
            MENUS.register("silicon_machine", () -> IMenuTypeExtension.create(
                    (id, inventory, buffer) -> new SiliconMachineMenu(id, inventory, buffer.readBlockPos())));

    private ModMenus() {
    }
}
