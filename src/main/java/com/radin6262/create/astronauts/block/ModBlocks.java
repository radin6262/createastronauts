package com.radin6262.create.astronauts.block;

import com.radin6262.create.astronauts.CreateAstronauts;

import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateAstronauts.MODID);

    public static final DeferredBlock<SableThrusterBlock> SABLE_THRUSTER = BLOCKS.register("sable_thruster",
            () -> new SableThrusterBlock(metal(3.0F, 6.0F)));

    public static final DeferredBlock<SableThrusterBlock> RCS_THRUSTER = BLOCKS.register("rcs_thruster",
            () -> new SableThrusterBlock(metal(2.0F, 4.0F)));

    public static final DeferredBlock<SableThrusterBlock> CREATIVE_SABLE_THRUSTER =
            BLOCKS.register("creative_sable_thruster", () -> new SableThrusterBlock(metal(3.0F, 6.0F), true));

    public static final DeferredBlock<SableThrusterBlock> CREATIVE_RCS_THRUSTER =
            BLOCKS.register("creative_rcs_thruster", () -> new SableThrusterBlock(metal(2.0F, 4.0F), true));

    public static final DeferredBlock<NavigationComputerBlock> NAVIGATION_COMPUTER = BLOCKS.register("navigation_computer",
            () -> new NavigationComputerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .strength(3.5F, 7.0F)
                    .sound(SoundType.METAL)
                    .requiresCorrectToolForDrops()));

    public static final DeferredBlock<SiliconMachineBlock> SILICON_OVEN = BLOCKS.register("silicon_oven",
            () -> new SiliconMachineBlock(SiliconMachineBlock.Kind.OVEN, stone(3.0F, 6.0F)));

    public static final DeferredBlock<SiliconMachineBlock> SILICON_PURIFIER = BLOCKS.register("silicon_purifier",
            () -> new SiliconMachineBlock(SiliconMachineBlock.Kind.PURIFIER, stone(3.0F, 6.0F)));

    public static final DeferredBlock<SiliconMachineBlock> SILICON_CUTTER = BLOCKS.register("silicon_cutter",
            () -> new SiliconMachineBlock(SiliconMachineBlock.Kind.CUTTER, metal(3.0F, 6.0F)));

    private static BlockBehaviour.Properties metal(float hardness, float resistance) {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.COLOR_LIGHT_GRAY)
                .strength(hardness, resistance)
                .sound(SoundType.METAL)
                .requiresCorrectToolForDrops();
    }

    private static BlockBehaviour.Properties stone(float hardness, float resistance) {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.STONE)
                .strength(hardness, resistance)
                .sound(SoundType.STONE)
                .requiresCorrectToolForDrops();
    }

    private ModBlocks() {
    }
}
