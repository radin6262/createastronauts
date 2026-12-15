package com.radin6262.create.astronauts.rocket;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Targets the Navigation Computer can calculate a route to. */
public enum Planet {
    MOON(5),
    MERCURY(6),
    MARS(8),
    VENUS(12),
    JUPITER(16),
    SATURN(20);

    /** The planet you start from before you fly anywhere. */
    public static final String SOURCE_HOME = "overworld";

    private final int minutes;

    Planet(int minutes) {
        this.minutes = minutes;
    }

    /** How long a route to this target takes to calculate, in ticks. */
    public int durationTicks() {
        return this.minutes * 20 * 60;
    }

    public int minutes() {
        return this.minutes;
    }

    public String key() {
        return "createastronauts.planet." + name().toLowerCase();
    }

    public Component displayName() {
        return Component.translatable(key());
    }

    /** The short id of this planet. */
    public String id() {
        return name().toLowerCase();
    }

    /** Fuel a rocket needs for this planet, in mB. */
    public int fuelCost() {
        return 1000 + 600 * ordinal();
    }

    /** Fuel tanks the rocket needs for this planet. */
    public int tankCount() {
        return 1 + ordinal() / 2;
    }

    public static Planet byIndex(int index) {
        Planet[] values = values();
        return index >= 0 && index < values.length ? values[index] : MOON;
    }

    public static Planet byId(String id) {
        if (id == null) {
            return null;
        }
        for (Planet planet : values()) {
            if (planet.id().equalsIgnoreCase(id)) {
                return planet;
            }
        }
        return null;
    }

    /** The planet you are standing on. Space has one landing pad per planet. */
    public static String sourceIdAt(net.minecraft.world.level.Level level, BlockPos pos) {
        if (level == null || !level.dimension().equals(SpaceLevel.SPACE)) {
            return SOURCE_HOME;
        }
        int index = (int) Math.round(pos.getX() / 400.0D);
        if (index < 0) {
            index = 0;
        }
        if (index >= values().length) {
            index = values().length - 1;
        }
        return values()[index].id();
    }

    public static Component nameOf(String id) {
        Planet planet = byId(id);
        if (planet != null) {
            return planet.displayName();
        }
        return Component.translatable("createastronauts.planet.overworld");
    }
}
