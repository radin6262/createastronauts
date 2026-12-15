package com.radin6262.create.astronauts.menu;

import com.radin6262.create.astronauts.block.SiliconMachineBlock;
import com.radin6262.create.astronauts.blockentity.SiliconMachineBlockEntity;
import com.radin6262.create.astronauts.item.ModItems;

import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** The two machine slots plus the player inventory, so items go in and out. */
public class SiliconMachineMenu extends AbstractContainerMenu {
    public static final int MACHINE_SLOTS = 2;
    public static final int PLAYER_Y = 102;

    private final Container container;
    private final ContainerData data;
    private final SiliconMachineBlock.Kind kind;

    public SiliconMachineMenu(int id, Inventory inventory, net.minecraft.core.BlockPos pos) {
        this(id, inventory, inventory.player.level().getBlockEntity(pos) instanceof SiliconMachineBlockEntity machine
                ? machine
                : null);
    }

    public SiliconMachineMenu(int id, Inventory inventory, SiliconMachineBlockEntity machine) {
        super(ModMenus.SILICON_MACHINE.get(), id);
        this.container = machine == null ? new SimpleContainer(MACHINE_SLOTS) : machine;
        this.data = machine == null ? new SimpleContainerData(2) : machine;
        this.kind = machine == null || !(machine.getBlockState().getBlock() instanceof SiliconMachineBlock block)
                ? SiliconMachineBlock.Kind.OVEN
                : block.getKind();

        addSlot(new Slot(this.container, SiliconMachineBlockEntity.SLOT_INPUT, 44, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return acceptsInput(stack);
            }
        });
        addSlot(new Slot(this.container, SiliconMachineBlockEntity.SLOT_OUTPUT, 116, 45) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });
        addPlayerSlots(inventory, PLAYER_Y);
        addDataSlots(this.data);
    }

    private void addPlayerSlots(Inventory inventory, int y) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inventory, col + row * 9 + 9, 8 + col * 18, y + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inventory, col, 8 + col * 18, y + 58));
        }
    }

    private boolean acceptsInput(ItemStack stack) {
        return switch (this.kind) {
            case OVEN -> stack.is(ModItems.MOON_SAND.get()) || stack.is(net.minecraft.world.item.Items.SAND)
                    || stack.is(net.minecraft.world.item.Items.RED_SAND);
            case PURIFIER -> stack.is(ModItems.ADVANCED_SILICON.get());
            case CUTTER -> stack.is(ModItems.SILICON.get()) || stack.is(ModItems.ADVANCED_SILICON.get())
                    || stack.is(ModItems.PURIFIED_SILICON.get());
        };
    }

    public int getProgress() {
        return this.data.get(0);
    }

    public int getStatus() {
        return this.data.get(1);
    }

    public int getWorkTicks() {
        return this.kind.workTicks();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack result = stack.copy();

        if (index < MACHINE_SLOTS) {
            if (!this.moveItemStackTo(stack, MACHINE_SLOTS, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            boolean moved = this.moveItemStackTo(stack, SiliconMachineBlockEntity.SLOT_INPUT,
                    SiliconMachineBlockEntity.SLOT_INPUT + 1, false);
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
