package com.radin6262.create.astronauts.blockentity;

import com.radin6262.create.astronauts.block.ModBlocks;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, com.radin6262.create.astronauts.CreateAstronauts.MODID);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<NavigationComputerBlockEntity>> NAVIGATION_COMPUTER =
            BLOCK_ENTITIES.register("navigation_computer", () -> BlockEntityType.Builder
                    .of(NavigationComputerBlockEntity::new, ModBlocks.NAVIGATION_COMPUTER.get())
                    .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SableThrusterBlockEntity>> SABLE_THRUSTER =
            BLOCK_ENTITIES.register("sable_thruster", () -> BlockEntityType.Builder
                    .of(SableThrusterBlockEntity::new, ModBlocks.SABLE_THRUSTER.get(), ModBlocks.RCS_THRUSTER.get(),
                            ModBlocks.CREATIVE_SABLE_THRUSTER.get(), ModBlocks.CREATIVE_RCS_THRUSTER.get())
                    .build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SiliconMachineBlockEntity>> SILICON_MACHINE =
            BLOCK_ENTITIES.register("silicon_machine", () -> BlockEntityType.Builder
                    .of(SiliconMachineBlockEntity::new,
                            ModBlocks.SILICON_OVEN.get(), ModBlocks.SILICON_PURIFIER.get(),
                            ModBlocks.SILICON_CUTTER.get())
                    .build(null));

    private ModBlockEntities() {
    }
}
