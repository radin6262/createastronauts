package com.radin6262.create.astronauts.blockentity;

import com.radin6262.create.astronauts.block.SiliconMachineBlock;
import com.radin6262.create.astronauts.item.ModItems;
import com.radin6262.create.astronauts.rocket.MachinePower;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Works the silicon machines: oven, purifier and cutter.
 * Slot 0 is the input, slot 1 is the output.
 */
public class SiliconMachineBlockEntity extends BlockEntity implements Container, ContainerData {
    public static final int SLOT_INPUT = 0;
    public static final int SLOT_OUTPUT = 1;

    public static final int STATUS_IDLE = 0;
    public static final int STATUS_NO_HEAT = 1;
    public static final int STATUS_NO_SUPER_HEAT = 2;
    public static final int STATUS_NO_POWER = 3;
    public static final int STATUS_WORKING = 4;
    public static final int STATUS_OUTPUT_FULL = 5;

    private final NonNullList<ItemStack> items = NonNullList.withSize(2, ItemStack.EMPTY);
    private int progress;
    private int status;

    public SiliconMachineBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SILICON_MACHINE.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, SiliconMachineBlockEntity machine) {
        if (!level.isClientSide) {
            machine.serverTick();
        }
    }

    private void serverTick() {
        if (this.level == null) {
            return;
        }
        SiliconMachineBlock block = (SiliconMachineBlock) getBlockState().getBlock();

        if (!hasPower(block)) {
            this.progress = 0;
            this.status = switch (block.getKind()) {
                case OVEN -> MachinePower.heatBelow(this.level, this.worldPosition) == MachinePower.HEAT_NONE
                        ? STATUS_NO_HEAT : STATUS_IDLE;
                case PURIFIER -> MachinePower.heatBelow(this.level, this.worldPosition) == MachinePower.HEAT_NONE
                        ? STATUS_NO_HEAT
                        : (MachinePower.heatBelow(this.level, this.worldPosition) < MachinePower.HEAT_SUPER
                                ? STATUS_NO_SUPER_HEAT : STATUS_IDLE);
                default -> STATUS_NO_POWER;
            };
            return;
        }

        ItemStack result = resultFor(block.getKind());
        if (result.isEmpty()) {
            this.progress = 0;
            this.status = STATUS_IDLE;
            return;
        }
        ItemStack output = this.items.get(SLOT_OUTPUT);
        if (!output.isEmpty() && (output.getCount() >= output.getMaxStackSize() || !ItemStack.isSameItemSameComponents(output, result))) {
            this.progress = 0;
            this.status = STATUS_OUTPUT_FULL;
            return;
        }

        this.status = STATUS_WORKING;
        this.progress++;
        if (this.progress >= block.getKind().workTicks()) {
            finish(result);
            this.progress = 0;
        }
        setChanged();
    }

    private boolean hasPower(SiliconMachineBlock block) {
        return switch (block.getKind()) {
            case OVEN -> MachinePower.heatBelow(this.level, this.worldPosition) != MachinePower.HEAT_NONE;
            case PURIFIER -> MachinePower.heatBelow(this.level, this.worldPosition) >= MachinePower.HEAT_SUPER;
            case CUTTER -> MachinePower.hasRotation(this.level, this.worldPosition);
        };
    }

    private void finish(ItemStack result) {
        ItemStack output = this.items.get(SLOT_OUTPUT);
        if (output.isEmpty()) {
            this.items.set(SLOT_OUTPUT, result.copy());
        } else {
            output.grow(result.getCount());
        }
        this.items.get(SLOT_INPUT).shrink(1);
        setChanged();
    }

    /** What this machine makes from its input right now, or EMPTY. */
    public ItemStack resultFor(SiliconMachineBlock.Kind kind) {
        ItemStack input = this.items.get(SLOT_INPUT);
        if (input.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return switch (kind) {
            case OVEN -> {
                if (input.is(Items.SAND) || input.is(Items.RED_SAND)) {
                    yield new ItemStack(ModItems.SILICON.get());
                }
                if (input.is(ModItems.MOON_SAND.get())) {
                    yield new ItemStack(ModItems.ADVANCED_SILICON.get());
                }
                yield ItemStack.EMPTY;
            }
            case PURIFIER -> input.is(ModItems.ADVANCED_SILICON.get())
                    ? new ItemStack(ModItems.PURIFIED_SILICON.get())
                    : ItemStack.EMPTY;
            case CUTTER -> {
                if (input.is(ModItems.SILICON.get())) {
                    yield new ItemStack(ModItems.SILICON_WAFER.get());
                }
                if (input.is(ModItems.ADVANCED_SILICON.get()) || input.is(ModItems.PURIFIED_SILICON.get())) {
                    yield new ItemStack(ModItems.ADVANCED_SILICON_WAFER.get());
                }
                yield ItemStack.EMPTY;
            }
        };
    }

    public int getProgress() {
        return this.progress;
    }

    public int getStatus() {
        return this.status;
    }

    public Component statusText() {
        return switch (this.status) {
            case STATUS_NO_HEAT -> Component.translatable("createastronauts.machine.no_heat");
            case STATUS_NO_SUPER_HEAT -> Component.translatable("createastronauts.machine.no_super_heat");
            case STATUS_NO_POWER -> Component.translatable("createastronauts.machine.no_power");
            case STATUS_WORKING -> Component.translatable("createastronauts.machine.working", this.progress);
            case STATUS_OUTPUT_FULL -> Component.translatable("createastronauts.machine.output_full");
            default -> Component.translatable("createastronauts.machine.idle");
        };
    }

    // --- Container ---

    @Override
    public int getContainerSize() {
        return 2;
    }

    @Override
    public boolean isEmpty() {
        return this.items.stream().allMatch(ItemStack::isEmpty);
    }

    @Override
    public ItemStack getItem(int slot) {
        return this.items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack stack = this.items.get(slot);
        ItemStack taken = stack.split(amount);
        if (!taken.isEmpty()) {
            setChanged();
        }
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack stack = this.items.get(slot);
        this.items.set(slot, ItemStack.EMPTY);
        return stack;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        // Old saves can have a third item in the removed dye slot.
        if (slot < 0 || slot >= this.items.size()) {
            return;
        }
        this.items.set(slot, stack);
        setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        this.items.clear();
        setChanged();
    }

    // --- ContainerData ---

    @Override
    public int getCount() {
        return 2;
    }

    @Override
    public int get(int index) {
        return index == 0 ? this.progress : this.status;
    }

    @Override
    public void set(int index, int value) {
        if (index == 0) {
            this.progress = value;
        } else {
            this.status = value;
        }
    }

    // --- data ---

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("progress", this.progress);
        tag.putInt("status", this.status);
        ContainerHelper.saveAllItems(tag, this.items, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.progress = tag.getInt("progress");
        this.status = tag.getInt("status");
        ContainerHelper.loadAllItems(tag, this.items, registries);
    }

    public void dropContents() {
        if (this.level != null) {
            Containers.dropContents(this.level, this.worldPosition, this);
            clearContent();
        }
    }
}
