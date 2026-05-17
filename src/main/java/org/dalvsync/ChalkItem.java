package org.dalvsync;

import net.minecraft.block.BlockState;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.fluid.FluidState;
import net.minecraft.fluid.Fluids;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.util.ActionResult;
import net.minecraft.util.DyeColor;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public class ChalkItem extends Item {
    private final ChalkMarkBlock markBlock;
    private final DyeColor color;
    private final boolean glowing;
    private final boolean waxed;

    public ChalkItem(ChalkMarkBlock markBlock, DyeColor color, boolean glowing, boolean waxed, Settings settings) {
        super(settings);
        this.markBlock = markBlock;
        this.color = color;
        this.glowing = glowing;
        this.waxed = waxed;
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        World world = context.getWorld();
        BlockPos clickedPos = context.getBlockPos();
        BlockState clickedState = world.getBlockState(clickedPos);
        BlockPos supportPos = clickedPos;
        Direction side = context.getSide();
        BlockPos markPos = supportPos.offset(side);
        BlockState existingMarkState = null;

        if (clickedState.getBlock() instanceof ChalkMarkBlock) {
            existingMarkState = clickedState;
            markPos = clickedPos;
            side = clickedState.get(ChalkMarkBlock.FACING);
            supportPos = markPos.offset(side.getOpposite());
        }

        BlockState supportState = world.getBlockState(supportPos);

        if (!supportState.isSideSolidFullSquare(world, supportPos, side)) {
            return ActionResult.FAIL;
        }

        BlockState replacedState = world.getBlockState(markPos);
        if (existingMarkState == null && replacedState.getBlock() instanceof ChalkMarkBlock) {
            existingMarkState = replacedState;
        }

        FluidState fluidState = replacedState.getFluidState();
        boolean hasFluid = !fluidState.isEmpty();
        boolean isWater = fluidState.getFluid() == Fluids.WATER || fluidState.getFluid() == Fluids.FLOWING_WATER;
        boolean replacingMark = replacedState.getBlock() instanceof ChalkMarkBlock;

        if (!replacingMark && !replacedState.isReplaceable() && !hasFluid) {
            return ActionResult.FAIL;
        }

        if (hasFluid && !(this.waxed && isWater)) {
            return ActionResult.FAIL;
        }

        ChalkSymbol symbol = this.getSymbolForHit(side, context.getHitPos(), existingMarkState);

        BlockState placementState = this.markBlock.getDefaultState()
            .with(ChalkMarkBlock.FACING, side)
            .with(ChalkMarkBlock.SYMBOL, symbol)
            .with(ChalkMarkBlock.GLOWING, this.glowing)
            .with(ChalkMarkBlock.WAXED, this.waxed)
            .with(ChalkMarkBlock.CUSTOM, false)
            .with(ChalkMarkBlock.WATERLOGGED, this.waxed && isWater);

        if (!this.markBlock.canPlaceAt(placementState, world, markPos)) {
            return ActionResult.FAIL;
        }

        if (!world.isClient) {
            world.setBlockState(markPos, placementState, 3);
            BlockEntity blockEntity = world.getBlockEntity(markPos);
            if (blockEntity instanceof ChalkMarkBlockEntity) {
                ChalkMarkBlockEntity chalkMarkBlockEntity = (ChalkMarkBlockEntity) blockEntity;
                if (context.getPlayer() != null) {
                    chalkMarkBlockEntity.setOwnerUuid(context.getPlayer().getUuid());
                }
                chalkMarkBlockEntity.clearDrawing();
                chalkMarkBlockEntity.sync();
            }

            ItemStack stack = context.getStack();
            if (context.getPlayer() != null && !context.getPlayer().getAbilities().creativeMode) {
                Hand hand = context.getHand();
                stack.damage(1, context.getPlayer(), getEquipmentSlot(hand));
            }

            if (context.getPlayer() instanceof ServerPlayerEntity) {
                ChalkAdvancements.grantMarkPlaced((ServerPlayerEntity) context.getPlayer(), this);
            }

            world.playSound(
                null,
                markPos,
                ChalkPlus.CHALK_DRAW_SOUND,
                SoundCategory.BLOCKS,
                0.75F,
                0.95F + world.random.nextFloat() * 0.1F
            );
        }

        return ActionResult.success(world.isClient);
    }

    public DyeColor getColor() {
        return this.color;
    }

    public int getTintColor() {
        return ChalkColors.getTintColor(this.color);
    }

    public boolean isGlowing() {
        return this.glowing;
    }

    public boolean isWaxed() {
        return this.waxed;
    }

    public ChalkMarkBlock getMarkBlock() {
        return this.markBlock;
    }

    private ChalkSymbol getSymbolForHit(Direction side, Vec3d hitPos, BlockState existingMarkState) {
        double x = fraction(hitPos.x);
        double y = fraction(hitPos.y);
        double z = fraction(hitPos.z);
        int row;
        int column;

        switch (side) {
            case NORTH:
            case SOUTH:
                row = getGridIndex(1.0D - y);
                column = getGridIndex(x);
                break;
            case EAST:
            case WEST:
                row = getGridIndex(1.0D - y);
                column = getGridIndex(z);
                break;
            case DOWN:
            case UP:
            default:
                row = getGridIndex(z);
                column = getGridIndex(x);
                break;
        }

        if (row == 1 && column == 1) {
            return existingMarkState != null ? existingMarkState.get(ChalkMarkBlock.SYMBOL).nextCenter() : ChalkSymbol.DOT;
        }

        switch (row * 3 + column) {
            case 0:
                return ChalkSymbol.ARROW_UP_LEFT;
            case 1:
                return ChalkSymbol.ARROW_UP;
            case 2:
                return ChalkSymbol.ARROW_UP_RIGHT;
            case 3:
                return ChalkSymbol.ARROW_LEFT;
            case 5:
                return ChalkSymbol.ARROW_RIGHT;
            case 6:
                return ChalkSymbol.ARROW_DOWN_LEFT;
            case 7:
                return ChalkSymbol.ARROW_DOWN;
            case 8:
            default:
                return ChalkSymbol.ARROW_DOWN_RIGHT;
        }
    }

    private static double fraction(double value) {
        return value - Math.floor(value);
    }

    private static int getGridIndex(double value) {
        return Math.min(2, (int) (value * 3.0D));
    }

    private static EquipmentSlot getEquipmentSlot(Hand hand) {
        return hand == Hand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
    }
}
