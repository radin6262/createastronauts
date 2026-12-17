package com.radin6262.create.astronauts;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.radin6262.create.astronauts.block.ModBlocks;
import com.radin6262.create.astronauts.blockentity.ModBlockEntities;
import com.radin6262.create.astronauts.item.ModItems;
import com.radin6262.create.astronauts.menu.ModMenus;
import com.radin6262.create.astronauts.rocket.Planet;
import com.radin6262.create.astronauts.rocket.SpaceAscension;
import com.radin6262.create.astronauts.rocket.SpaceLevel;
import com.radin6262.create.astronauts.rocket.ThrusterForces;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

// The value here should match an entry in the META-INF/neoforge.mods.toml file.
@Mod(CreateAstronauts.MODID)
public class CreateAstronauts {
    public static final String MODID = "createastronauts";
    public static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister<CreativeModeTab> CREATIVE_MODE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> MAIN_TAB =
            CREATIVE_MODE_TABS.register("main", () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.createastronauts"))
                    .icon(() -> ModItems.SABLE_THRUSTER.get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.SABLE_THRUSTER.get());
                        output.accept(ModItems.RCS_THRUSTER.get());
                        output.accept(ModItems.CREATIVE_SABLE_THRUSTER.get());
                        output.accept(ModItems.CREATIVE_RCS_THRUSTER.get());
                        output.accept(ModItems.NAVIGATION_COMPUTER.get());
                        output.accept(ModItems.SILICON_OVEN.get());
                        output.accept(ModItems.SILICON_PURIFIER.get());
                        output.accept(ModItems.SILICON_CUTTER.get());
                        output.accept(ModItems.MOON_SAND.get());
                        output.accept(ModItems.SILICON.get());
                        output.accept(ModItems.ADVANCED_SILICON.get());
                        output.accept(ModItems.PURIFIED_SILICON.get());
                        output.accept(ModItems.SILICON_WAFER.get());
                        output.accept(ModItems.ADVANCED_SILICON_WAFER.get());
                        output.accept(ModItems.SPACE_SUIT.get());
                    }).build());

    public CreateAstronauts(IEventBus modEventBus, ModContainer modContainer) {
        ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        ModBlockEntities.BLOCK_ENTITIES.register(modEventBus);
        ModMenus.MENUS.register(modEventBus);
        ModDataComponents.DATA_COMPONENTS.register(modEventBus);
        CREATIVE_MODE_TABS.register(modEventBus);

        // Keeps players out of the void when they walk off a landing pad in space.
        NeoForge.EVENT_BUS.register(this);
        modEventBus.addListener(this::registerCapabilities);

        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    /** Lets pipes and buckets fill the thrusters. */
    private void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK,
                ModBlockEntities.SABLE_THRUSTER.get(),
                (blockEntity, side) -> blockEntity);
    }

    /** Removes the old cube models of the planets, which the sky now draws. */
    @SubscribeEvent
    public void onLevelLoad(LevelEvent.Load event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!level.dimension().equals(com.radin6262.create.astronauts.rocket.DeepSpace.DEEP_SPACE)) {
            return;
        }

        java.util.List<Entity> old = new java.util.ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity.getTags().contains("createastronauts_planet")) {
                old.add(entity);
            }
        }
        for (Entity entity : old) {
            entity.discard();
        }

        // Remove the old stone platform of the entry point.
        BlockPos entry = com.radin6262.create.astronauts.rocket.DeepSpace.ENTRY;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                BlockPos below = entry.offset(dx, -1, dz);
                if (level.getBlockState(below).is(net.minecraft.world.level.block.Blocks.STONE)) {
                    level.setBlockAndUpdate(below,
                            net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    @SubscribeEvent
    public void onLevelUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel) {
            ThrusterForces.clear();
        }
    }

    /** Runs the thrusters of every level. Block entities in Sable plots never tick. */
    @SubscribeEvent
    public void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && ModList.get().isLoaded("sable")) {
            ThrusterForces.tick(level);
        }
    }

    /** Void rescue only; altitude-based ascent is handled by SpaceAscension. */
    @SubscribeEvent
    public void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        ServerLevel level = player.serverLevel();
        boolean inSpace = level.dimension().equals(SpaceLevel.SPACE);
        boolean inDeepSpace = level.dimension().equals(
                com.radin6262.create.astronauts.rocket.DeepSpace.DEEP_SPACE);
        boolean onMoon = level.dimension().equals(SpaceLevel.MOON);
        if (!inSpace && !inDeepSpace && !onMoon) {
            return;
        }

        // There is no air in space. Only a space suit with oxygen lets you breathe.
        com.radin6262.create.astronauts.item.SpaceSuitItem.breathingTick(player);

        // Y=0 can be valid ground in the Moon dimension. Use the world's actual lower
        // build boundary plus a safety margin instead of treating every Y <= 0 as void.
        if (!SpaceAscension.isBelowVoidRescueThreshold(player)) {
            return;
        }

        LOGGER.warn(
                "Player {} fell below the void-rescue threshold in {} (Y={}, minBuildHeight={}); returning to takeoff spot.",
                player.getGameProfile().getName(),
                level.dimension().location(),
                player.getY(),
                level.getMinBuildHeight()
        );
        SpaceAscension.returnHome(player);
    }

    /** Keeps a reference so the planet enum loads with the mod. */
    public static String homePlanet() {
        return Planet.SOURCE_HOME;
    }
}
