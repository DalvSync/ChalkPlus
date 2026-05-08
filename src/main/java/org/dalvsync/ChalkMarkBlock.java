package org.dalvsync;

import net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.Material;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.Waterloggable;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.BooleanProperty;
import net.minecraft.state.property.DirectionProperty;
import net.minecraft.state.property.EnumProperty;
import net.minecraft.state.property.Properties;
import net.minecraft.util.ActionResult;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.util.shape.VoxelShapes;
import net.minecraft.world.BlockView;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.WorldView;

public class ChalkMarkBlock extends BlockWithEntity implements Waterloggable {
    public static final DirectionProperty FACING = Properties.FACING;
    public static final EnumProperty<ChalkSymbol> SYMBOL = EnumProperty.of("symbol", ChalkSymbol.class);
    public static final BooleanProperty GLOWING = BooleanProperty.of("glowing");
    public static final BooleanProperty WAXED = BooleanProperty.of("waxed");
    public static final BooleanProperty WATERLOGGED = Properties.WATERLOGGED;

    private static final VoxelShape UP_SHAPE = Block.createCuboidShape(0.0D, 0.0D, 0.0D, 16.0D, 1.0D, 16.0D);
    private static final VoxelShape DOWN_SHAPE = Block.createCuboidShape(0.0D, 15.0D, 0.0D, 16.0D, 16.0D, 16.0D);
    private static final VoxelShape NORTH_SHAPE = Block.createCuboidShape(0.0D, 0.0D, 15.0D, 16.0D, 16.0D, 16.0D);
    private static final VoxelShape SOUTH_SHAPE = Block.createCuboidShape(0.0D, 0.0D, 0.0D, 16.0D, 16.0D, 1.0D);
    private static final VoxelShape EAST_SHAPE = Block.createCuboidShape(0.0D, 0.0D, 0.0D, 1.0D, 16.0D, 16.0D);
    private static final VoxelShape WEST_SHAPE = Block.createCuboidShape(15.0D, 0.0D, 0.0D, 16.0D, 16.0D, 16.0D);

    private final DyeColor color;

    public ChalkMarkBlock(DyeColor color) {
        super(FabricBlockSettings.of(Material.DECORATION, color)
            .breakInstantly()
            .noCollision()
            .nonOpaque()
            .dropsNothing()
            .sounds(BlockSoundGroup.WOOL));
        this.color = color;
        this.setDefaultState(this.getStateManager().getDefaultState()
            .with(FACING, Direction.UP)
            .with(SYMBOL, ChalkSymbol.DOT)
            .with(GLOWING, false)
            .with(WAXED, false)
            .with(WATERLOGGED, false));
    }

    @Override
    public VoxelShape getOutlineShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        switch (state.get(FACING)) {
            case DOWN:
                return DOWN_SHAPE;
            case NORTH:
                return NORTH_SHAPE;
            case SOUTH:
                return SOUTH_SHAPE;
            case EAST:
                return EAST_SHAPE;
            case WEST:
                return WEST_SHAPE;
            case UP:
            default:
                return UP_SHAPE;
        }
    }

    @Override
    public BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.MODEL;
    }

    @Override
    public BlockEntity createBlockEntity(BlockView world) {
        return new ChalkMarkBlockEntity();
    }

    @Override
    public ItemStack getPickStack(BlockView world, BlockPos pos, BlockState state) {
        ChalkItem item;
        if (state.get(GLOWING)) {
            item = ChalkPlus.GLOWING_CHALKS.get(this.color);
        } else if (state.get(WAXED)) {
            item = ChalkPlus.WAXED_CHALKS.get(this.color);
        } else {
            item = ChalkPlus.REGULAR_CHALKS.get(this.color);
        }

        return item == null ? new ItemStack(Items.AIR) : new ItemStack(item);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockView world, BlockPos pos, ShapeContext context) {
        return VoxelShapes.empty();
    }

    @Override
    public boolean canPlaceAt(BlockState state, WorldView world, BlockPos pos) {
        Direction facing = state.get(FACING);
        BlockPos supportPos = pos.offset(facing.getOpposite());
        return world.getBlockState(supportPos).isSideSolidFullSquare(world, supportPos, facing);
    }

    @Override
    public BlockState getStateForNeighborUpdate(
        BlockState state,
        Direction direction,
        BlockState neighborState,
        WorldAccess world,
        BlockPos pos,
        BlockPos neighborPos
    ) {
        if (!this.canPlaceAt(state, world, pos)) {
            return Fluids.EMPTY.getDefaultState().getBlockState();
        }

        FluidState fluidState = world.getFluidState(pos);
        if (!state.get(WAXED) && !fluidState.isEmpty()) {
            return fluidState.getBlockState();
        }

        if (state.get(WATERLOGGED)) {
            world.getFluidTickScheduler().schedule(pos, Fluids.WATER, Fluids.WATER.getTickRate(world));
        }

        return super.getStateForNeighborUpdate(state, direction, neighborState, world, pos, neighborPos);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.get(WATERLOGGED) ? Fluids.WATER.getStill(false) : super.getFluidState(state);
    }

    @Override
    public boolean canFillWithFluid(BlockView world, BlockPos pos, BlockState state, Fluid fluid) {
        return state.get(WAXED)
            && !state.get(WATERLOGGED)
            && (fluid == Fluids.WATER || fluid == Fluids.FLOWING_WATER);
    }

    @Override
    public boolean tryFillWithFluid(WorldAccess world, BlockPos pos, BlockState state, FluidState fluidState) {
        if (state.get(WAXED)) {
            if (!state.get(WATERLOGGED) && (fluidState.getFluid() == Fluids.WATER || fluidState.getFluid() == Fluids.FLOWING_WATER)) {
                world.setBlockState(pos, state.with(WATERLOGGED, true), 3);
                world.getFluidTickScheduler().schedule(pos, Fluids.WATER, Fluids.WATER.getTickRate(world));
                return true;
            }

            return false;
        }

        if (!fluidState.isEmpty()) {
            world.setBlockState(pos, fluidState.getBlockState(), 3);
            return true;
        }

        return false;
    }

    @Override
    public Fluid tryDrainFluid(WorldAccess world, BlockPos pos, BlockState state) {
        if (state.get(WAXED) && state.get(WATERLOGGED)) {
            world.setBlockState(pos, state.with(WATERLOGGED, false), 3);
            return Fluids.WATER;
        }

        return Fluids.EMPTY;
    }

    @Override
    public ActionResult onUse(
        BlockState state,
        World world,
        BlockPos pos,
        PlayerEntity player,
        Hand hand,
        BlockHitResult hit
    ) {
        ItemStack heldStack = player.getStackInHand(hand);
        if (!heldStack.isEmpty()) {
            return ActionResult.PASS;
        }

        if (!world.isClient) {
            world.setBlockState(pos, state.with(SYMBOL, state.get(SYMBOL).nextCenter()), 3);
        }

        return ActionResult.success(world.isClient);
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, SYMBOL, GLOWING, WAXED, WATERLOGGED);
    }

    public DyeColor getColor() {
        return this.color;
    }

    public int getTintColor() {
        return ChalkColors.getTintColor(this.color);
    }
}
