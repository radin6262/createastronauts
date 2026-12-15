package com.radin6262.create.astronauts.client.ponder;

import com.radin6262.create.astronauts.CreateAstronauts;
import com.radin6262.create.astronauts.item.ModItems;

import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ItemLike;

/** Tells Ponder which scene belongs to which item of this mod. */
public class AstronautsPonderPlugin implements PonderPlugin {
    @Override
    public String getModId() {
        return CreateAstronauts.MODID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        PonderSceneRegistrationHelper<ItemLike> items =
                helper.withKeyFunction(item -> BuiltInRegistries.ITEM.getKey(item.asItem()));

        items.forComponents(ModItems.NAVIGATION_COMPUTER.get())
                .addStoryBoard("base", AstronautsPonderScenes::navigationComputer);

        items.forComponents(ModItems.SILICON_OVEN.get(), ModItems.SILICON_PURIFIER.get(),
                ModItems.SILICON_CUTTER.get(),
                ModItems.SILICON.get(), ModItems.MOON_SAND.get())
                .addStoryBoard("base", AstronautsPonderScenes::siliconChain);
    }
}
