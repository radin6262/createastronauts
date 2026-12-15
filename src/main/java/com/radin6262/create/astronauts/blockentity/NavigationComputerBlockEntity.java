package com.radin6262.create.astronauts.blockentity;

import com.radin6262.create.astronauts.ModTags;
import com.radin6262.create.astronauts.menu.NavigationComputerMenu;
import com.radin6262.create.astronauts.rocket.Planet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Calculates a route to a planet. It first needs a Sturdy Sheet and an Amethyst Shard.
 * A calculation takes 5 to 20 minutes of game time, depending on the target.
 * When the calculation is done, the computer keeps the route to the target.
 */
public class NavigationComputerBlockEntity extends BlockEntity implements Container, ContainerData, MenuProvider {
    public static final int STATE_NEEDS_MATERIALS = 0;
    public static final int STATE_READY = 1;
    public static final int STATE_CALCULATING = 2;
    public static final int STATE_DONE = 3;

    public static final int START_OK = 0;
    public static final int START_NO_MATERIALS = 1;

    private static final int SLOT_SHEET = 0;
    private static final int SLOT_AMETHYST = 1;

    private final NonNullList<ItemStack> items = NonNullList.withSize(2, ItemStack.EMPTY);
    private int state = STATE_NEEDS_MATERIALS;
    private int target = 0;
    private long startGameTime;
    private int durationTicks;
    private int progress;

    public NavigationComputerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.NAVIGATION_COMPUTER.get(), pos, state);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, NavigationComputerBlockEntity computer) {
        if (level.isClientSide) {
            return;
        }
        computer.serverTick();
    }

    private void serverTick() {
        if (this.state == STATE_CALCULATING) {
            if (this.level == null) {
                return;
            }
            long elapsed = this.level.getGameTime() - this.startGameTime;
            this.progress = (int) Math.min(1000L, elapsed * 1000L / Math.max(1, this.durationTicks));
            if (elapsed >= this.durationTicks) {
                this.state = STATE_DONE;
                this.progress = 1000;
                setChanged();
            }
            return;
        }
        if (this.state == STATE_READY || this.state == STATE_NEEDS_MATERIALS) {
            int newState = hasMaterials() ? STATE_READY : STATE_NEEDS_MATERIALS;
            if (newState != this.state) {
                this.state = newState;
                setChanged();
            }
        }
    }

    public int getState() {
        return this.state;
    }

    public int getTargetIndex() {
        return this.target;
    }

    public Planet getTarget() {
        return Planet.byIndex(this.target);
    }

    public int getProgress() {
        return this.progress;
    }

    public boolean hasMaterials() {
        return this.items.get(SLOT_SHEET).is(ModTags.STURDY_SHEETS)
                && this.items.get(SLOT_AMETHYST).is(Items.AMETHYST_SHARD);
    }

    public void selectTarget(int index) {
        if (index < 0 || index >= Planet.values().length) {
            return;
        }
        this.target = index;
        if (this.state == STATE_DONE) {
            this.state = hasMaterials() ? STATE_READY : STATE_NEEDS_MATERIALS;
            this.progress = 0;
        }
        setChanged();
    }

    /** Starts a calculation. Returns one of the START_ constants. */
    public int startCalculation(Player player) {
        if (this.state != STATE_READY || !hasMaterials()) {
            return START_NO_MATERIALS;
        }
        this.items.get(SLOT_SHEET).shrink(1);
        this.items.get(SLOT_AMETHYST).shrink(1);
        this.state = STATE_CALCULATING;
        this.progress = 0;
        this.startGameTime = this.level == null ? 0L : this.level.getGameTime();
        this.durationTicks = getTarget().durationTicks();
        setChanged();
        return START_OK;
    }

    public Component statusLine() {
        return switch (this.state) {
            case STATE_READY -> Component.translatable("createastronauts.computer.status.ready");
            case STATE_CALCULATING -> Component.translatable("createastronauts.computer.status.calculating",
                    this.progress / 10);
            case STATE_DONE -> Component.translatable("createastronauts.computer.status.done", getTarget().displayName());
            default -> Component.translatable("createastronauts.computer.status.needs_materials");
        };
    }

    // --- Container ---

    @Override
    public int getContainerSize() {
        return this.items.size();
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
        // Old saves can have a third item in the removed microchip slot.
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
        return 3;
    }

    @Override
    public int get(int index) {
        return switch (index) {
            case 0 -> this.state;
            case 1 -> this.target;
            default -> this.progress;
        };
    }

    @Override
    public void set(int index, int value) {
        switch (index) {
            case 0 -> this.state = value;
            case 1 -> this.target = value;
            default -> this.progress = value;
        }
    }

    // --- MenuProvider ---

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.createastronauts.navigation_computer");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new NavigationComputerMenu(id, inventory, this.worldPosition);
    }

    // --- data ---

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("state", this.state);
        tag.putInt("target", this.target);
        tag.putLong("start", this.startGameTime);
        tag.putInt("duration", this.durationTicks);
        tag.putInt("progress", this.progress);
        net.minecraft.world.ContainerHelper.saveAllItems(tag, this.items, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.state = tag.contains("state") ? tag.getInt("state") : STATE_NEEDS_MATERIALS;
        this.target = tag.getInt("target");
        this.startGameTime = tag.getLong("start");
        this.durationTicks = tag.getInt("duration");
        this.progress = tag.getInt("progress");
        net.minecraft.world.ContainerHelper.loadAllItems(tag, this.items, registries);
    }

    /** Called by the block when a player breaks it. */
    public void dropContents() {
        if (this.level != null) {
            Containers.dropContents(this.level, this.worldPosition, this);
            clearContent();
        }
    }
}
