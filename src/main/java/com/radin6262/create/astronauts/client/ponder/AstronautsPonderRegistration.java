package com.radin6262.create.astronauts.client.ponder;

import net.createmod.ponder.foundation.PonderIndex;

/** Adds the mod's Ponder plugin. Only called when Ponder is installed. */
public final class AstronautsPonderRegistration {
    public static void register() {
        PonderIndex.addPlugin(new AstronautsPonderPlugin());
    }

    private AstronautsPonderRegistration() {
    }
}
