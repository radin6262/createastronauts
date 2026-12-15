package com.radin6262.create.astronauts;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;

public final class ModTags {
    /** Plates the Navigation Computer takes. Create adds create:sturdy_sheet here. */
    public static final TagKey<Item> STURDY_SHEETS = ItemTags.create(
            ResourceLocation.fromNamespaceAndPath(CreateAstronauts.MODID, "sturdy_sheets"));

    private ModTags() {
    }

    public static TagKey<Item> itemTag(String path) {
        return ItemTags.create(ResourceLocation.fromNamespaceAndPath(CreateAstronauts.MODID, path));
    }
}
