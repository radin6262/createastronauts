package com.radin6262.create.astronauts;

import net.neoforged.neoforge.common.ModConfigSpec;

public class Config {
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue ASCENSION_Y = BUILDER
            .comment("Fly above this Y level in a normal world to enter deep space.")
            .defineInRange("ascensionY", 1000, 100, 1000);

    static final ModConfigSpec SPEC = BUILDER.build();

    private Config() {
    }
}
