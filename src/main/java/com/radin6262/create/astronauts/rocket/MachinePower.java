package com.radin6262.create.astronauts.rocket;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Tells a silicon machine if it is heated and powered. This mod does not link the
 * Create API yet, so it looks at the neighbour blocks by name and by block state.
 */
public final class MachinePower {
    public static final int HEAT_NONE = 0;
    public static final int HEAT_WARM = 1;
    public static final int HEAT_SUPER = 2;

    /** Heat of the block below a machine. */
    public static int heatBelow(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos.below());
        String path = path(state);

        if (path.contains("blaze_burner")) {
            String heat = stringProperty(state, "heat");
            if (heat.equals("kindled") || heat.equals("superheated")) {
                return HEAT_SUPER;
            }
            return HEAT_WARM;
        }
        if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || state.is(Blocks.LAVA)
                || path.contains("magma") || path.contains("lava")) {
            return HEAT_SUPER;
        }
        if (path.contains("campfire") || path.contains("furnace") || path.contains("smoker")
                || path.contains("burner") || path.contains("forge") || path.contains("kiln")) {
            return HEAT_WARM;
        }
        return HEAT_NONE;
    }

    /** True when a block next to the machine turns, such as a Create shaft. */
    public static boolean hasRotation(Level level, BlockPos pos) {
        for (var direction : net.minecraft.core.Direction.values()) {
            String path = path(level.getBlockState(pos.relative(direction)));
            if (path.contains("shaft") || path.contains("cogwheel") || path.contains("gearbox")
                    || path.contains("motor") || path.contains("flywheel") || path.contains("kinetic")
                    || path.contains("bearing")) {
                return true;
            }
        }
        return false;
    }

    private static String path(BlockState state) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id == null ? "" : id.getPath().toLowerCase();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String stringProperty(BlockState state, String name) {
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals(name)) {
                return String.valueOf(state.getValue((Property) property)).toLowerCase();
            }
        }
        return "";
    }

    private MachinePower() {
    }
}
