package org.dalvsync;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.Blocks;
import net.minecraft.block.ShapeContext;
import net.minecraft.block.Waterloggable;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.BlockEntityTicker;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.Fluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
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
import net.minecraft.util.math.random.Random;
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
    public static final BooleanProperty CUSTOM = BooleanProperty.of("custom");
    public static final BooleanProperty WATERLOGGED = Properties.WATERLOGGED;

    private static final MapCodec<ChalkMarkBlock> CODEC = DyeColor.CODEC.fieldOf("color").xmap(ChalkMarkBlock::new, ChalkMarkBlock::getColor);
    private static final VoxelShape UP_SHAPE = Block.createCuboidShape(0.0D, 0.0D, 0.0D, 16.0D, 1.0D, 16.0D);
    private static final VoxelShape DOWN_SHAPE = Block.createCuboidShape(0.0D, 15.0D, 0.0D, 16.0D, 16.0D, 16.0D);
    private static final VoxelShape NORTH_SHAPE = Block.createCuboidShape(0.0D, 0.0D, 15.0D, 16.0D, 16.0D, 16.0D);
    private static final VoxelShape SOUTH_SHAPE = Block.createCuboidShape(0.0D, 0.0D, 0.0D, 16.0D, 16.0D, 1.0D);
    private static final VoxelShape EAST_SHAPE = Block.createCuboidShape(0.0D, 0.0D, 0.0D, 1.0D, 16.0D, 16.0D);
    private static final VoxelShape WEST_SHAPE = Block.createCuboidShape(15.0D, 0.0D, 0.0D, 16.0D, 16.0D, 16.0D);
    private static final int RAIN_WASH_CHANCE = 2;

    private final DyeColor color;

    public ChalkMarkBlock(DyeColor color) {
        super(AbstractBlock.Settings.create()
            .mapColor(color)
            .breakInstantly()
            .noCollision()
            .nonOpaque()
            .dropsNothing()
            .ticksRandomly()
            .sounds(BlockSoundGroup.WOOL));
        this.color = color;
        this.setDefaultState(this.getStateManager().getDefaultState()
            .with(FACING, Direction.UP)
            .with(SYMBOL, ChalkSymbol.DOT)
            .with(GLOWING, false)
            .with(WAXED, false)
            .with(CUSTOM, false)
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
        return state.get(CUSTOM) ? BlockRenderType.INVISIBLE : BlockRenderType.MODEL;
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new ChalkMarkBlockEntity(pos, state);
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(World world, BlockState state, BlockEntityType<T> type) {
        return world.isClient ? null : validateTicker(type, ChalkPlus.CHALK_MARK_BLOCK_ENTITY, ChalkMarkBlockEntity::tick);
    }

    @Override
    public ItemStack getPickStack(WorldView world, BlockPos pos, BlockState state) {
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
        if (state.get(CUSTOM) && isWater(fluidState.getFluid())) {
            return this.washCustomDrawing(world, pos, state, fluidState.getBlockState(), true);
        }

        FluidState neighborFluidState = neighborState.getFluidState();
        if (state.get(CUSTOM) && isWater(neighborFluidState.getFluid())) {
            return this.washCustomDrawing(world, pos, state, neighborFluidState.getBlockState(), true);
        }

        if (!state.get(WAXED) && isWater(fluidState.getFluid())) {
            ChalkAdvancements.grantWashedAway(world, pos);
            return fluidState.getBlockState();
        }

        if (!state.get(WAXED) && isWater(neighborFluidState.getFluid())) {
            ChalkAdvancements.grantWashedAway(world, pos);
            return neighborFluidState.getBlockState();
        }

        if (state.get(WATERLOGGED)) {
            world.scheduleFluidTick(pos, Fluids.WATER, Fluids.WATER.getTickRate(world));
        }

        return super.getStateForNeighborUpdate(state, direction, neighborState, world, pos, neighborPos);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.get(WATERLOGGED) ? Fluids.WATER.getStill(false) : super.getFluidState(state);
    }

    @Override
    public boolean canFillWithFluid(PlayerEntity player, BlockView world, BlockPos pos, BlockState state, Fluid fluid) {
        return !state.get(WATERLOGGED) && isWater(fluid);
    }

    @Override
    public boolean tryFillWithFluid(WorldAccess world, BlockPos pos, BlockState state, FluidState fluidState) {
        Fluid fluid = fluidState.getFluid();
        if (!isWater(fluid)) {
            return false;
        }

        if (state.get(CUSTOM)) {
            BlockState washedState = this.washCustomDrawing(world, pos, state, fluidState.getBlockState(), true);
            if (washedState.getBlock() instanceof ChalkMarkBlock) {
                world.setBlockState(pos, washedState, 3);
                world.scheduleFluidTick(pos, fluid, fluid.getTickRate(world));
            } else {
                world.setBlockState(pos, fluidState.getBlockState(), 3);
                world.scheduleFluidTick(pos, fluid, fluid.getTickRate(world));
            }

            return true;
        }

        if (state.get(WAXED)) {
            if (!state.get(WATERLOGGED)) {
                world.setBlockState(pos, state.with(WATERLOGGED, true), 3);
                world.scheduleFluidTick(pos, Fluids.WATER, Fluids.WATER.getTickRate(world));
                return true;
            }

            return false;
        }

        ChalkAdvancements.grantWashedAway(world, pos);
        world.setBlockState(pos, fluidState.getBlockState(), 3);
        world.scheduleFluidTick(pos, fluid, fluid.getTickRate(world));
        return true;
    }

    @Override
    public ItemStack tryDrainFluid(PlayerEntity player, WorldAccess world, BlockPos pos, BlockState state) {
        if (state.get(WAXED) && state.get(WATERLOGGED)) {
            world.setBlockState(pos, state.with(WATERLOGGED, false), 3);
            return new ItemStack(Items.WATER_BUCKET);
        }

        return ItemStack.EMPTY;
    }

    @Override
    public void randomTick(BlockState state, ServerWorld world, BlockPos pos, Random random) {
        this.tryWashByEnvironment(world, pos, state, random);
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
        if (!player.getMainHandStack().isEmpty()) {
            return ActionResult.PASS;
        }

        if (!world.isClient) {
            world.setBlockState(pos, state.with(SYMBOL, state.get(SYMBOL).nextCenter()), 3);
        }

        return ActionResult.success(world.isClient);
    }

    @Override
    protected void appendProperties(StateManager.Builder<Block, BlockState> builder) {
        builder.add(FACING, SYMBOL, GLOWING, WAXED, CUSTOM, WATERLOGGED);
    }

    public DyeColor getColor() {
        return this.color;
    }

    public int getTintColor() {
        return ChalkColors.getTintColor(this.color);
    }

    private static boolean isWater(Fluid fluid) {
        return fluid == Fluids.WATER || fluid == Fluids.FLOWING_WATER;
    }

    boolean tryWashByEnvironment(ServerWorld world, BlockPos pos, BlockState state, Random random) {
        if (this.tryWashByWater(world, pos, state)) {
            return true;
        }

        return this.tryWashByRain(world, pos, state, random);
    }

    boolean tryWashCustomDrawingByRain(ServerWorld world, BlockPos pos, BlockState state, Random random) {
        return state.get(CUSTOM) && this.tryWashByRain(world, pos, state, random);
    }

    private boolean tryWashByWater(ServerWorld world, BlockPos pos, BlockState state) {
        FluidState markFluidState = world.getFluidState(pos);
        FluidState washingFluidState = this.getWashingFluidState(world, pos, state);
        if (!isWater(washingFluidState.getFluid())) {
            return false;
        }

        if (state.get(CUSTOM)) {
            BlockState emptyState = isWater(markFluidState.getFluid())
                ? markFluidState.getBlockState()
                : Blocks.AIR.getDefaultState();
            return this.applyCustomWash(world, pos, state, emptyState, state.get(WATERLOGGED) || isWater(markFluidState.getFluid()));
        }

        if (state.get(WAXED)) {
            return false;
        }

        ChalkAdvancements.grantWashedAway(world, pos);
        if (isWater(markFluidState.getFluid())) {
            world.setBlockState(pos, markFluidState.getBlockState(), 3);
        } else {
            world.removeBlock(pos, false);
        }

        return true;
    }

    private boolean tryWashByRain(ServerWorld world, BlockPos pos, BlockState state, Random random) {
        if (!this.hasRainOnMark(world, pos, state) || random.nextInt(RAIN_WASH_CHANCE) != 0) {
            return false;
        }

        if (state.get(CUSTOM)) {
            return this.applyCustomWash(world, pos, state, Blocks.AIR.getDefaultState(), state.get(WATERLOGGED));
        }

        if (state.get(WAXED)) {
            return false;
        }

        ChalkAdvancements.grantWashedAway(world, pos);
        world.removeBlock(pos, false);
        return true;
    }

    private boolean applyCustomWash(ServerWorld world, BlockPos pos, BlockState state, BlockState emptyState, boolean waterlogged) {
        BlockState washedState = this.washCustomDrawing(world, pos, state, emptyState, waterlogged);
        if (washedState.getBlock() instanceof ChalkMarkBlock) {
            if (washedState != state) {
                world.setBlockState(pos, washedState, 3);
            }
        } else {
            if (emptyState.isAir()) {
                world.removeBlock(pos, false);
            } else {
                world.setBlockState(pos, emptyState, 3);
            }
        }

        return true;
    }

    private FluidState getWashingFluidState(World world, BlockPos pos, BlockState state) {
        FluidState fluidState = world.getFluidState(pos);
        if (isWater(fluidState.getFluid())) {
            return fluidState;
        }

        Direction facing = state.get(FACING);
        fluidState = world.getFluidState(pos.offset(facing));
        if (isWater(fluidState.getFluid())) {
            return fluidState;
        }

        for (Direction direction : Direction.values()) {
            fluidState = world.getFluidState(pos.offset(direction));
            if (isWater(fluidState.getFluid())) {
                return fluidState;
            }
        }

        return Fluids.EMPTY.getDefaultState();
    }

    private boolean hasRainOnMark(World world, BlockPos pos, BlockState state) {
        Direction facing = state.get(FACING);
        return world.hasRain(pos) || world.hasRain(pos.offset(facing));
    }

    private BlockState washCustomDrawing(WorldAccess world, BlockPos pos, BlockState state, BlockState emptyState, boolean waterlogged) {
        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (!(blockEntity instanceof ChalkMarkBlockEntity)) {
            ChalkAdvancements.grantWashedAway(world, pos);
            return emptyState;
        }

        ChalkMarkBlockEntity chalkMarkBlockEntity = (ChalkMarkBlockEntity) blockEntity;
        boolean changed = chalkMarkBlockEntity.removeNonWaxedPixels();
        if (changed) {
            ChalkAdvancements.grantWashedAway(world, pos);
        }

        if (!chalkMarkBlockEntity.hasDrawing()) {
            return emptyState;
        }

        BlockState updatedState = state
            .with(GLOWING, chalkMarkBlockEntity.hasGlowingDrawing())
            .with(WAXED, chalkMarkBlockEntity.hasWaxedDrawing())
            .with(WATERLOGGED, waterlogged && chalkMarkBlockEntity.hasWaxedDrawing());
        if (changed) {
            chalkMarkBlockEntity.sync();
        }
        return updatedState;
    }
}
