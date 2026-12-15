package com.radin6262.create.astronauts.block;

import com.mojang.serialization.MapCodec;
import com.radin6262.create.astronauts.blockentity.SableThrusterBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/**
 * A rocket thruster that pushes the Sable sub-level it is part of.
 * It runs while it gets a redstone signal and burns fuel. The creative variant
 * needs no fuel.
 */
public class SableThrusterBlock extends BaseEntityBlock {
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    private final boolean creative;

    public SableThrusterBlock(Properties properties) {
        this(properties, false);
    }

    public SableThrusterBlock(Properties properties, boolean creative) {
        super(properties);
        this.creative = creative;
        registerDefaultState(this.stateDefinition.any().setValue(POWERED, false));
    }

    /** True for the creative thruster, which burns no fuel. */
    public boolean isCreative() {
        return this.creative;
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(SableThrusterBlock::new);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWERED);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SableThrusterBlockEntity(pos, state);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock,
            BlockPos neighborPos, boolean movedByPiston) {
        setPowered(level, pos, state, level.hasNeighborSignal(pos));
    }

    @Override
    public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        setPowered(level, pos, state, level.hasNeighborSignal(pos));
    }

    private static void setPowered(Level level, BlockPos pos, BlockState state, boolean powered) {
        if (state.getValue(POWERED) != powered) {
            level.setBlock(pos, state.setValue(POWERED, powered), 2);
        }
    }

    /** Shows the power and fuel state when the player right-clicks with an empty hand. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof SableThrusterBlockEntity thruster) {
            boolean powered = thruster.isPoweredNow();
            Component fuel = thruster.isCreative()
                    ? Component.translatable("createastronauts.thruster.creative")
                    : Component.literal(thruster.getFuelMb() + " / " + thruster.getCapacity() + " mB");
            player.displayClientMessage(Component.translatable("createastronauts.thruster.status",
                    Component.translatable(powered ? "createastronauts.thruster.on"
                            : "createastronauts.thruster.off"),
                    fuel), true);
        }
        return InteractionResult.SUCCESS;
    }

    /** Fills the thruster from a fluid container in the player's hand. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        IFluidHandler handler = stack.getCapability(Capabilities.FluidHandler.ITEM);
        if (handler == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }
        if (level.getBlockEntity(pos) instanceof SableThrusterBlockEntity thruster) {
            if (thruster.isCreative()) {
                return ItemInteractionResult.SUCCESS;
            }
            FluidStack drained = handler.drain(1000, IFluidHandler.FluidAction.SIMULATE);
            if (!drained.isEmpty() && thruster.getTank().fill(drained.copy(), IFluidHandler.FluidAction.EXECUTE) > 0) {
                handler.drain(1000, IFluidHandler.FluidAction.EXECUTE);
                player.displayClientMessage(Component.translatable("createastronauts.fuel.filled",
                        thruster.getFuelMb(), thruster.getCapacity()), true);
                return ItemInteractionResult.SUCCESS;
            }
        }
        return ItemInteractionResult.SUCCESS;
    }
}
