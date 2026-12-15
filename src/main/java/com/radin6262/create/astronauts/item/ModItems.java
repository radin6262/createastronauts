package com.radin6262.create.astronauts.item;

import com.radin6262.create.astronauts.CreateAstronauts;
import com.radin6262.create.astronauts.block.ModBlocks;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreateAstronauts.MODID);

    public static final DeferredItem<BlockItem> SABLE_THRUSTER = ITEMS.registerSimpleBlockItem(ModBlocks.SABLE_THRUSTER);
    public static final DeferredItem<BlockItem> RCS_THRUSTER = ITEMS.registerSimpleBlockItem(ModBlocks.RCS_THRUSTER);
    public static final DeferredItem<BlockItem> CREATIVE_SABLE_THRUSTER =
            ITEMS.registerSimpleBlockItem(ModBlocks.CREATIVE_SABLE_THRUSTER);
    public static final DeferredItem<BlockItem> CREATIVE_RCS_THRUSTER =
            ITEMS.registerSimpleBlockItem(ModBlocks.CREATIVE_RCS_THRUSTER);
    public static final DeferredItem<BlockItem> NAVIGATION_COMPUTER = ITEMS.registerSimpleBlockItem(ModBlocks.NAVIGATION_COMPUTER);
    public static final DeferredItem<BlockItem> SILICON_OVEN = ITEMS.registerSimpleBlockItem(ModBlocks.SILICON_OVEN);
    public static final DeferredItem<BlockItem> SILICON_PURIFIER = ITEMS.registerSimpleBlockItem(ModBlocks.SILICON_PURIFIER);
    public static final DeferredItem<BlockItem> SILICON_CUTTER = ITEMS.registerSimpleBlockItem(ModBlocks.SILICON_CUTTER);

    public static final DeferredItem<Item> MOON_SAND = ITEMS.registerSimpleItem("moon_sand", new Item.Properties());
    public static final DeferredItem<Item> SILICON = ITEMS.registerSimpleItem("silicon", new Item.Properties());
    public static final DeferredItem<Item> ADVANCED_SILICON = ITEMS.registerSimpleItem("advanced_silicon", new Item.Properties());
    public static final DeferredItem<Item> PURIFIED_SILICON = ITEMS.registerSimpleItem("purified_silicon", new Item.Properties());
    public static final DeferredItem<Item> SILICON_WAFER = ITEMS.registerSimpleItem("silicon_wafer", new Item.Properties());
    public static final DeferredItem<Item> ADVANCED_SILICON_WAFER = ITEMS.registerSimpleItem("advanced_silicon_wafer", new Item.Properties());

    public static final DeferredItem<SpaceSuitItem> SPACE_SUIT = ITEMS.register("space_suit",
            () -> new SpaceSuitItem(new Item.Properties()));

    private ModItems() {
    }
}
