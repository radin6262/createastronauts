package com.radin6262.create.astronauts.blockentity;

import com.radin6262.create.astronauts.block.ModBlocks;
import com.radin6262.create.astronauts.block.SableThrusterBlock;
import com.radin6262.create.astronauts.rocket.ModFuels;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;

/**
 * The fuel tank of a thruster. It runs only while it gets a redstone signal.
 * The creative variant burns no fuel.
 */
public class SableThrusterBlockEntity extends BlockEntity implements IFluidHandler {
    public static final int CAPACITY = 2000;
    /** Fuel used on each tick that the thruster runs, in mB. */
    public static final int FUEL_PER_TICK = 1;

    private final FluidTank tank = new FluidTank(CAPACITY) {
        @Override
        public boolean isFluidValid(int slot, FluidStack stack) {
            return ModFuels.isFuel(stack);
        }

        @Override
        protected void onContentsChanged() {
            setChanged();
        }
    };

    public SableThrusterBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SABLE_THRUSTER.get(), pos, state);
    }

    public boolean isCreative() {
        Block block = getBlockState().getBlock();
        // Compare the registered blocks first. This works even when the cached state is stale.
        if (block == ModBlocks.CREATIVE_SABLE_THRUSTER.get()
                || block == ModBlocks.CREATIVE_RCS_THRUSTER.get()) {
            return true;
        }
        if (block instanceof SableThrusterBlock thruster) {
            return thruster.isCreative();
        }
        // A plot block entity can hold a state that is not the one in the world yet.
        if (getLevel() != null) {
            Block worldBlock = getLevel().getBlockState(this.worldPosition).getBlock();
            return worldBlock == ModBlocks.CREATIVE_SABLE_THRUSTER.get()
                    || worldBlock == ModBlocks.CREATIVE_RCS_THRUSTER.get();
        }
        return false;
    }

    /** True for the two RCS blocks. */
    public boolean isRcs() {
        Block block = getBlockState().getBlock();
        if (block == ModBlocks.RCS_THRUSTER.get() || block == ModBlocks.CREATIVE_RCS_THRUSTER.get()) {
            return true;
        }
        return getLevel() != null && (getLevel().getBlockState(this.worldPosition).getBlock() == ModBlocks.RCS_THRUSTER.get()
                || getLevel().getBlockState(this.worldPosition).getBlock() == ModBlocks.CREATIVE_RCS_THRUSTER.get());
    }

    /** True when the block has a redstone signal right now. */
    public boolean isPoweredNow() {
        if (!getBlockState().hasProperty(SableThrusterBlock.POWERED)) {
            return false;
        }
        if (getBlockState().getValue(SableThrusterBlock.POWERED)) {
            return true;
        }
        return getLevel() != null && getLevel().hasNeighborSignal(this.worldPosition);
    }

    /** Uses the fuel for one tick. Returns false when the tank is empty. */
    public boolean consumeFuel() {
        if (isCreative()) {
            return true;
        }
        if (this.tank.getFluidAmount() < FUEL_PER_TICK) {
            return false;
        }
        this.tank.drain(FUEL_PER_TICK, IFluidHandler.FluidAction.EXECUTE);
        return true;
    }

    public FluidTank getTank() {
        return this.tank;
    }

    public int getFuelMb() {
        return this.tank.getFluidAmount();
    }

    public int getCapacity() {
        return this.tank.getCapacity();
    }

    @Override
    public int getTanks() {
        return 1;
    }

    @Override
    public FluidStack getFluidInTank(int tank) {
        return this.tank.getFluidInTank(tank);
    }

    @Override
    public int getTankCapacity(int tank) {
        return this.tank.getTankCapacity(tank);
    }

    @Override
    public boolean isFluidValid(int tank, FluidStack stack) {
        return ModFuels.isFuel(stack);
    }

    @Override
    public int fill(FluidStack resource, FluidAction action) {
        return this.tank.fill(resource, action);
    }

    @Override
    public FluidStack drain(FluidStack resource, FluidAction action) {
        return this.tank.drain(resource, action);
    }

    @Override
    public FluidStack drain(int maxDrain, FluidAction action) {
        return this.tank.drain(maxDrain, action);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        this.tank.writeToNBT(registries, tag);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        this.tank.readFromNBT(registries, tag);
    }
}
