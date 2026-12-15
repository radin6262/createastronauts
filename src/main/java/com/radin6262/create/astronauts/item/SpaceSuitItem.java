package com.radin6262.create.astronauts.item;

import java.util.EnumMap;
import java.util.List;

import com.radin6262.create.astronauts.CreateAstronauts;
import com.radin6262.create.astronauts.ModDataComponents;
import com.radin6262.create.astronauts.rocket.SpaceLevel;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;

/**
 * The space suit. It is a chestplate that holds oxygen.
 * In space the suit uses one tick of oxygen for each tick of time.
 * On the Overworld it fills itself with air again.
 */
public class SpaceSuitItem extends ArmorItem {
    /** Ticks of air a full suit holds. 6000 ticks are five minutes. */
    public static final int CAPACITY = 6000;

    private static final int REFILL_PER_STEP = 40;
    private static final int REFILL_EVERY_TICKS = 4;

    /** Iron protection, with the Northstar space suit model textures. */
    private static final Holder<ArmorMaterial> MATERIAL = Holder.direct(new ArmorMaterial(
            Util.make(new EnumMap<>(ArmorItem.Type.class), map -> {
                map.put(ArmorItem.Type.BOOTS, 2);
                map.put(ArmorItem.Type.LEGGINGS, 5);
                map.put(ArmorItem.Type.CHESTPLATE, 6);
                map.put(ArmorItem.Type.HELMET, 2);
                map.put(ArmorItem.Type.BODY, 5);
            }),
            9, SoundEvents.ARMOR_EQUIP_IRON, () -> Ingredient.of(Items.IRON_INGOT),
            List.of(new ArmorMaterial.Layer(
                    ResourceLocation.fromNamespaceAndPath(CreateAstronauts.MODID, "space_suit"))),
            0.0F, 0.0F));

    public SpaceSuitItem(Properties properties) {
        super(MATERIAL, ArmorItem.Type.CHESTPLATE,
                properties.durability(ArmorItem.Type.CHESTPLATE.getDurability(25)));
    }

    public static int oxygen(ItemStack stack) {
        return stack.getOrDefault(ModDataComponents.OXYGEN.get(), CAPACITY);
    }

    public static void setOxygen(ItemStack stack, int value) {
        stack.set(ModDataComponents.OXYGEN.get(), Math.max(0, Math.min(CAPACITY, value)));
    }

    /** True when the player wears a suit that still has air. */
    public static boolean hasAir(Player player) {
        ItemStack chest = player.getItemBySlot(EquipmentSlot.CHEST);
        return chest.getItem() instanceof SpaceSuitItem && oxygen(chest) > 0;
    }

    public static boolean isWorn(Player player) {
        return player.getItemBySlot(EquipmentSlot.CHEST).getItem() instanceof SpaceSuitItem;
    }

    /** Runs on the server each tick a player is in space. */
    public static void breathingTick(ServerPlayer player) {
        if (hasAir(player) || player.isCreative() || player.isSpectator()) {
            return;
        }
        if (player.tickCount % 20 == 0) {
            player.hurt(player.damageSources().drown(), 1.0F);
        }
        if (player.tickCount % 100 == 0) {
            player.displayClientMessage(Component.translatable(isWorn(player)
                    ? "createastronauts.suit.empty"
                    : "createastronauts.suit.missing"), true);
        }
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (level.isClientSide || !(entity instanceof Player player)) {
            return;
        }
        int oxygen = oxygen(stack);
        if (level.dimension().equals(SpaceLevel.SPACE)) {
            boolean worn = player.getItemBySlot(EquipmentSlot.CHEST) == stack;
            if (worn && oxygen > 0 && player.tickCount % 4 == 0) {
                setOxygen(stack, oxygen - 4);
            }
            return;
        }
        if (oxygen < CAPACITY && player.tickCount % REFILL_EVERY_TICKS == 0) {
            setOxygen(stack, oxygen + REFILL_PER_STEP);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        int oxygen = oxygen(stack);
        tooltip.add(Component.translatable("createastronauts.suit.oxygen", time(oxygen), time(CAPACITY))
                .withStyle(oxygen > 0 ? ChatFormatting.AQUA : ChatFormatting.RED));
        tooltip.add(Component.translatable("createastronauts.suit.desc").withStyle(ChatFormatting.GRAY));
    }

    private static String time(int ticks) {
        int seconds = ticks / 20;
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }
}
