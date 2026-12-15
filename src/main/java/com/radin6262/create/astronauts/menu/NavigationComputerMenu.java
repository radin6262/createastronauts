package com.radin6262.create.astronauts.menu;

import com.radin6262.create.astronauts.ModTags;
import com.radin6262.create.astronauts.blockentity.NavigationComputerBlockEntity;
import com.radin6262.create.astronauts.rocket.Planet;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class NavigationComputerMenu extends AbstractContainerMenu {
    public static final int BUTTON_CALCULATE = 1;
    public static final int BUTTON_TARGET_OFFSET = 100;
    public static final int COMPUTER_SLOTS = 2;
    public static final int PLAYER_Y = 160;

    private final Container container;
    private final ContainerData data;

    public NavigationComputerMenu(int id, Inventory inventory, BlockPos pos) {
        this(id, inventory, blockEntityAt(inventory, pos));
    }

    private NavigationComputerMenu(int id, Inventory inventory, NavigationComputerBlockEntity computer) {
        super(com.radin6262.create.astronauts.menu.ModMenus.NAVIGATION_COMPUTER.get(), id);
        this.container = computer == null ? new SimpleContainer(COMPUTER_SLOTS) : computer;
        this.data = computer == null ? new SimpleContainerData(3) : computer;

        addSlot(new Slot(this.container, 0, 24, 30) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(ModTags.STURDY_SHEETS);
            }
        });
        addSlot(new Slot(this.container, 1, 24, 56) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(Items.AMETHYST_SHARD);
            }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, PLAYER_Y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18, PLAYER_Y + 58));
        }
        addDataSlots(this.data);
    }

    private static NavigationComputerBlockEntity blockEntityAt(Inventory inventory, BlockPos pos) {
        return inventory.player.level().getBlockEntity(pos) instanceof NavigationComputerBlockEntity computer
                ? computer
                : null;
    }

    public int getState() {
        return this.data.get(0);
    }

    public int getTarget() {
        return this.data.get(1);
    }

    public int getProgress() {
        return this.data.get(2);
    }

    public Planet getTargetPlanet() {
        return Planet.byIndex(getTarget());
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (!(this.container instanceof NavigationComputerBlockEntity computer)) {
            return false;
        }
        if (id == BUTTON_CALCULATE) {
            return computer.startCalculation(player) == NavigationComputerBlockEntity.START_OK;
        }
        int index = id - BUTTON_TARGET_OFFSET;
        if (index >= 0 && index < Planet.values().length) {
            computer.selectTarget(index);
            return true;
        }
        return false;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack result = stack.copy();

        if (index < COMPUTER_SLOTS) {
            if (!this.moveItemStackTo(stack, COMPUTER_SLOTS, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            boolean moved = this.moveItemStackTo(stack, 0, COMPUTER_SLOTS, false);
            if (!moved) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        slot.onTake(player, stack);
        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        return this.container.stillValid(player);
    }
}
